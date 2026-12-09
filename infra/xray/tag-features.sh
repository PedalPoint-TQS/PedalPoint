#!/usr/bin/env bash
# Adds the Xray Test key tag (@TEST_PDP-<n>) to each scenario of backend/src/test/resources/features, so that the
# Cucumber results imported by CI (cucumber.json) are linked to the Tests that the feature import created.
# Run it after a new scenario was imported into Xray for the first time (first push to main), then commit the result.
#
# Usage: infra/xray/tag-features.sh [--dry-run] [--filter <Jira filter id> | --keys "PDP-1;PDP-2"] [--export <file>]
#   --dry-run   prints what would change and writes nothing
#   --filter    exports the Tests of a saved Jira filter (for example: project = PDP AND issuetype = Test)
#   --keys      exports these issues (Tests, or stories: then their Tests); default: the @PDP-<n> story tags
#               found in the feature files
#   --export    uses a file already exported from Xray (.feature or .zip) instead of downloading it
# Needs in the environment (unless --export is used): XRAY_CLIENT_ID, XRAY_CLIENT_SECRET. Also: curl, python3.
#
# Scenarios are matched by name and story key (@PDP-<n>, or @REQ_PDP-<n> in the Xray export), because Xray names
# the exported files after the stories, not after our files. Existing tags are never removed and steps never change;
# a scenario that already has a different @TEST_ key is left as it is and reported.
set -euo pipefail

cd "$(dirname "$0")/../.."
FEATURES_DIR="${FEATURES_DIR:-backend/src/test/resources/features}"
XRAY_URL="https://xray.cloud.getxray.app/api/v2"

dry_run=0 filter="" keys="" export_file=""
while [[ $# -gt 0 ]]; do
  case "$1" in
    --dry-run) dry_run=1 ;;
    --filter) filter="${2:?--filter needs a filter id}"; shift ;;
    --keys) keys="${2:?--keys needs a list of keys}"; shift ;;
    --export) export_file="${2:?--export needs a file}"; shift ;;
    -h | --help) sed -n '2,16p' "$0"; exit 0 ;;
    *) echo "Unknown option: $1 (see --help)" >&2; exit 2 ;;
  esac
  shift
done

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

if [[ -z "$export_file" ]]; then
  : "${XRAY_CLIENT_ID:?set XRAY_CLIENT_ID (Xray -> API Keys)}"
  : "${XRAY_CLIENT_SECRET:?set XRAY_CLIENT_SECRET}"
  # credentials go through stdin, so they are not on the command line
  token=$(python3 -c 'import json, os; print(json.dumps({"client_id": os.environ["XRAY_CLIENT_ID"],
          "client_secret": os.environ["XRAY_CLIENT_SECRET"]}))' \
    | curl -sS --fail-with-body -H 'Content-Type: application/json' --data @- "$XRAY_URL/authenticate" \
    | python3 -c 'import json, sys; print(json.load(sys.stdin))')

  if [[ -n "$filter" ]]; then
    query=(--data-urlencode "filter=$filter")
  else
    if [[ -z "$keys" ]]; then
      keys=$(grep -hoE '(^|[[:space:]])@PDP-[0-9]+' "$FEATURES_DIR"/*.feature | tr -d ' \t@' | sort -u | paste -sd ';' -)
    fi
    query=(--data-urlencode "keys=$keys")
  fi
  export_file="$work/export"
  status=$(curl -sS -G -o "$export_file" -w '%{http_code}' -H "Authorization: Bearer $token" "${query[@]}" \
    "$XRAY_URL/export/cucumber")
  if [[ "$status" != 2* ]]; then
    echo "Xray export failed (HTTP $status):" >&2; cat "$export_file" >&2; echo >&2; exit 1
  fi
fi

python3 - "$FEATURES_DIR" "$export_file" "$dry_run" <<'PY'
import re
import sys
import zipfile
from pathlib import Path

features_dir, export_path, dry_run = Path(sys.argv[1]), Path(sys.argv[2]), sys.argv[3] == "1"

SCENARIO = re.compile(r"^(\s*)(Scenario Outline|Scenario Template|Scenario|Example):\s*(.*?)\s*$")
FEATURE = re.compile(r"^\s*Feature:")
TEST_TAG = re.compile(r"^@TEST_([A-Z][A-Z0-9]*-\d+)$")
STORY_TAG = re.compile(r"^@(?:REQ_)?([A-Z][A-Z0-9]*-\d+)$")


def scenarios(lines):
    """Yields (line index, indent, name, scenario tag line indexes, scenario tags, feature tags)."""
    pending, pending_lines, feature_tags = [], [], []
    for i, line in enumerate(lines):
        text = line.strip()
        if text.startswith("@"):
            pending += text.split()
            pending_lines.append(i)
            continue
        if text.startswith("#") and pending:
            continue  # a comment between tags and their scenario
        if FEATURE.match(line):
            feature_tags = pending
        elif m := SCENARIO.match(line):
            yield i, m.group(1), m.group(3), pending_lines, pending, feature_tags
        pending, pending_lines = [], []


def stories(tags):
    return {m.group(1) for t in tags if not TEST_TAG.match(t) and (m := STORY_TAG.match(t))}


def test_keys(tags):
    return [m.group(1) for t in tags if (m := TEST_TAG.match(t))]


# --- Tests exported from Xray: name -> list of (Test key, story keys) ---
if zipfile.is_zipfile(export_path):
    with zipfile.ZipFile(export_path) as z:
        texts = [z.read(n).decode("utf-8") for n in z.namelist() if n.endswith(".feature")]
else:
    texts = [export_path.read_text(encoding="utf-8")]
exported = {}
for text in texts:
    for _, _, name, _, tags, feature_tags in scenarios(text.splitlines()):
        for key in test_keys(tags):
            exported.setdefault(name, []).append((key, stories(tags) | stories(feature_tags)))
print(f"Xray export: {sum(len(v) for v in exported.values())} Tests")

# --- our feature files ---
tagged, already, missing = [], [], []
edits = {}  # path -> list of (line index, key, indent, tag line index or None)
used = {}  # Test key -> places, to refuse a key matched twice
for path in sorted(features_dir.glob("*.feature")):
    lines = path.read_text(encoding="utf-8").splitlines(keepends=True)
    for i, indent, name, tag_lines, tags, feature_tags in scenarios(lines):
        where = f"{path.name}:{i + 1}  {name}"
        current = test_keys(tags)
        candidates = exported.get(name, [])
        ours = stories(tags) | stories(feature_tags)
        same_story = [c for c in candidates if c[1] & ours]
        if same_story:
            candidates = same_story
        elif any(c[1] for c in candidates):
            candidates = []  # Tests with this name exist, but for other stories
        keys = sorted({key for key, _ in candidates})
        if len(keys) != 1:
            reason = "no Test with this name and story in Xray" if not keys else f"ambiguous: {', '.join(keys)}"
            if current:
                already.append(f"{where} -> {', '.join(current)} (kept; {reason})")
            else:
                missing.append(f"{where} ({reason})")
            continue
        key = keys[0]
        used.setdefault(key, []).append(where)
        if key in current:
            already.append(f"{where} -> {key}")
        elif current:
            missing.append(f"{where} (has {', '.join(current)} but Xray says {key}: left unchanged)")
        else:
            edits.setdefault(path, []).append((i, key, indent, tag_lines[-1] if tag_lines else None, where))

# a Test key must belong to one scenario only
for key, places in used.items():
    if len(places) > 1:
        for path in list(edits):
            kept = [e for e in edits[path] if e[1] != key]
            for e in edits[path]:
                if e[1] == key:
                    missing.append(f"{e[4]} ({key} matches {len(places)} scenarios: left unchanged)")
            edits[path] = kept

for path, file_edits in edits.items():
    lines = path.read_text(encoding="utf-8").splitlines(keepends=True)
    newline = "\r\n" if lines and lines[0].endswith("\r\n") else "\n"
    for i, key, indent, tag_line, where in sorted(file_edits, reverse=True):
        if tag_line is not None:
            body = lines[tag_line].rstrip("\r\n")
            lines[tag_line] = f"{body.rstrip()} @TEST_{key}{newline}"
        else:
            lines.insert(i, f"{indent}@TEST_{key}{newline}")
        tagged.append(f"{where} -> {key}")
    if not dry_run:
        path.write_text("".join(lines), encoding="utf-8")

action = "would get" if dry_run else "got"
for title, items in ((f"Scenarios that {action} a Test key", tagged), ("Already tagged", already),
                     ("Without a Test key", missing)):
    print(f"\n{title}: {len(items)}")
    for item in sorted(items, key=lambda s: (s.split(":")[0], int(s.split(":")[1].split()[0]))):
        print(f"  {item}")
PY
