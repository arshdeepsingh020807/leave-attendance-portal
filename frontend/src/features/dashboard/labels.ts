import type { Status } from '@/components/ui/Badge';

/** Readable labels for the codes the API returns. Unknown codes fall back to a sentence-cased version. */

function humanise(code: string): string {
  const text = code.replaceAll('_', ' ').toLowerCase();
  return text.charAt(0).toUpperCase() + text.slice(1);
}

export const LEAVE_STATUSES = [
  'PENDING_MANAGER',
  'PENDING_HR',
  'APPROVED',
  'REJECTED_BY_MANAGER',
  'REJECTED_BY_HR',
  'CANCELLED',
] as const;

const leaveStatuses: Record<string, { status: Status; label: string }> = {
  PENDING_MANAGER: { status: 'PENDING', label: 'Awaiting manager' },
  PENDING_HR: { status: 'PENDING', label: 'Awaiting HR' },
  APPROVED: { status: 'APPROVED', label: 'Approved' },
  REJECTED_BY_MANAGER: { status: 'REJECTED', label: 'Rejected by manager' },
  REJECTED_BY_HR: { status: 'REJECTED', label: 'Rejected by HR' },
  CANCELLED: { status: 'CANCELLED', label: 'Cancelled' },
};

/** Badge status and label for a leave request status code. */
export function leaveStatus(code: string): { status: Status; label: string } {
  return leaveStatuses[code] ?? { status: 'PENDING', label: humanise(code) };
}

export function isPending(code: string): boolean {
  return code === 'PENDING_MANAGER' || code === 'PENDING_HR';
}

const sessions: Record<string, string> = { FIRST_HALF: 'First half', SECOND_HALF: 'Second half' };

/** "First half" for a half-day session; nothing for a full day. */
export function sessionLabel(session: string | null): string | undefined {
  return session ? sessions[session] : undefined;
}

const actions: Record<string, string> = {
  SUBMIT: 'Submitted',
  APPROVE: 'Approved',
  REJECT: 'Rejected',
  CANCEL: 'Cancelled',
  CURTAIL: 'Shortened',
  REQUOTE: 'Recalculated',
};

export const approvalAction = (code: string) => actions[code] ?? humanise(code);

const auditActions: Record<string, string> = {
  ROLES_CHANGED: 'Roles changed',
  USER_ACTIVATED: 'Account activated',
  USER_DEACTIVATED: 'Account deactivated',
  RESET_LINK_ISSUED: 'Password reset link issued',
  BOOTSTRAP_ADMIN_CREATED: 'First administrator created',
  DEMO_ADMIN_CREATED: 'Demo administrator created',
  DEPARTMENT_CREATED: 'Department created',
  DEPARTMENT_UPDATED: 'Department updated',
  DEPARTMENT_ACTIVATED: 'Department reactivated',
  DEPARTMENT_DEACTIVATED: 'Department deactivated',
  HOLIDAY_CREATED: 'Holiday added',
  HOLIDAY_UPDATED: 'Holiday updated',
  HOLIDAY_DELETED: 'Holiday removed',
  SCHEDULE_CREATED: 'Work schedule created',
  SCHEDULE_UPDATED: 'Work schedule updated',
  SETTINGS_UPDATED: 'Organisation settings updated',
};

export const auditAction = (code: string) => auditActions[code] ?? humanise(code);

const holidayTypes: Record<string, string> = { PUBLIC: 'Public holiday', ORGANIZATIONAL: 'Company holiday' };

export const holidayType = (code: string) => holidayTypes[code] ?? humanise(code);
