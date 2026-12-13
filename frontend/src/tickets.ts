import { ApiError, errorMessage, type TicketSeverity, type TicketType } from './api';

export const NO_ACCESS = 'You do not have access to this page';

const TYPE_NAMES: Record<TicketType, string> = {
  REPAIR: 'Repair',
  BATTERY_SWAP: 'Battery swap',
};
const SEVERITY_NAMES: Record<TicketSeverity, string> = {
  CRITICAL: 'Critical',
  NORMAL: 'Normal',
};

/** Ticket types and severities, in the order they are offered (the most urgent severity first). */
export const TICKET_TYPES: TicketType[] = ['REPAIR', 'BATTERY_SWAP'];
export const SEVERITIES: TicketSeverity[] = ['CRITICAL', 'NORMAL'];

export function ticketTypeName(type: string): string {
  return TYPE_NAMES[type as TicketType] ?? type;
}

export function severityName(severity: string): string {
  return SEVERITY_NAMES[severity as TicketSeverity] ?? severity;
}

/**
 * The message for a failed ticket action. The backend writes `detail` for the user on 400, 403
 * (e.g. a ticket of another technician), 404 (unknown e-bike, ticket or account) and 409; a 403
 * without it means the role is missing.
 */
export function ticketError(e: unknown, generic: string): string {
  if (e instanceof ApiError && [403, 404].includes(e.status)) {
    return e.problem?.detail ?? (e.status === 403 ? NO_ACCESS : generic);
  }
  return errorMessage(e, generic);
}
