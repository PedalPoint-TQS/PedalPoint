/** The PedalPoint bike mark, a line drawing in the colour of the text around it; decorative only. */
export function BikeMark() {
  return (
    <svg
      className="bike-mark"
      viewBox="0 0 32 20"
      width="32"
      height="20"
      aria-hidden="true"
      focusable="false"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      strokeLinecap="round"
      strokeLinejoin="round"
    >
      <circle cx="6.5" cy="13" r="5.5" />
      <circle cx="25.5" cy="13" r="5.5" />
      <path d="M6.5 13 12 5h11l2.5 8M12 5l4.5 8h9M16.5 13 12 5M10 2h4M21 5l1-3h3" />
    </svg>
  );
}
