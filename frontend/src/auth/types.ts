export type Role = 'EMPLOYEE' | 'MANAGER' | 'HR' | 'ADMIN';

/** Mirrors com.leavedesk.common.security.Permission. */
export type Permission =
  | 'SELF_SERVICE'
  | 'TEAM_VIEW'
  | 'LEAVE_APPROVE_MANAGER'
  | 'REPORT_TEAM'
  | 'EMPLOYEE_VIEW_ALL'
  | 'EMPLOYEE_MANAGE'
  | 'LEAVE_VIEW_ALL'
  | 'LEAVE_APPROVE_HR'
  | 'ATTENDANCE_MANAGE'
  | 'POLICY_MANAGE'
  | 'BALANCE_ADJUST'
  | 'HOLIDAY_MANAGE'
  | 'REPORT_ORG'
  | 'AUDIT_VIEW'
  | 'AUDIT_VIEW_ALL'
  | 'USER_MANAGE'
  | 'ROLE_ASSIGN'
  | 'DEPARTMENT_MANAGE'
  | 'SETTINGS_MANAGE';

/** A single permission, or a list of which the user needs any one. */
export type PermissionRequirement = Permission | readonly Permission[];

export interface MeResponse {
  userId: number;
  employeeId: number;
  email: string;
  displayName: string;
  designation: string;
  department: string;
  roles: Role[];
  permissions: Permission[];
  mustChangePassword: boolean;
  /** The organisation's IANA time zone, such as Asia/Kolkata. */
  timezone: string;
  /** The server's current time with the organisation's UTC offset. */
  serverTime: string;
}

export interface AuthConfig {
  organizationName: string;
  passwordResetByEmail: boolean;
}

const ROLE_LABELS: Record<Role, string> = {
  ADMIN: 'Administrator',
  HR: 'HR',
  MANAGER: 'Manager',
  EMPLOYEE: 'Employee',
};

/** The most senior role, shown in the profile menu. */
export function primaryRoleLabel(roles: readonly Role[]): string {
  const role = (Object.keys(ROLE_LABELS) as Role[]).find((candidate) => roles.includes(candidate));
  return role ? ROLE_LABELS[role] : ROLE_LABELS.EMPLOYEE;
}

export function hasPermission(user: Pick<MeResponse, 'permissions'> | null, required?: PermissionRequirement): boolean {
  if (!required) return true;
  if (!user) return false;
  const list: readonly Permission[] = typeof required === 'string' ? [required] : required;
  return list.some((permission) => user.permissions.includes(permission));
}
