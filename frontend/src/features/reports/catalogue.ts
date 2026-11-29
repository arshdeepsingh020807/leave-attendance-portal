import {
  AlarmClock,
  Building2,
  CalendarCheck,
  CalendarRange,
  ClipboardList,
  FileText,
  Hourglass,
  UserRound,
  UserX,
  Wallet,
  type LucideIcon,
} from 'lucide-react';

export type ReportGroup = 'Attendance' | 'Leave';

interface CatalogueEntry {
  group: ReportGroup;
  icon: LucideIcon;
  description: string;
}

/** What each report answers, by API key. Reports the server adds later still appear, under "Attendance". */
const catalogue: Record<string, CatalogueEntry> = {
  'monthly-attendance': {
    group: 'Attendance',
    icon: CalendarCheck,
    description: 'Working days, presence, absence, leave, late arrivals and hours for each person over a period.',
  },
  'employee-attendance': {
    group: 'Attendance',
    icon: UserRound,
    description: 'Day-by-day check-in and check-out times, status and hours for one person.',
  },
  'department-summary': {
    group: 'Attendance',
    icon: Building2,
    description: 'Headcount, attendance rate, leave and late arrivals compared across departments.',
  },
  absenteeism: {
    group: 'Attendance',
    icon: UserX,
    description: 'People ranked by absence rate, to spot patterns early and follow up.',
  },
  'late-arrivals': {
    group: 'Attendance',
    icon: AlarmClock,
    description: 'Every check-in after the shift start and grace period, with minutes late.',
  },
  'working-hours': {
    group: 'Attendance',
    icon: Hourglass,
    description: 'Days worked, total and average hours, and days below a full day for each person.',
  },
  'leave-utilisation': {
    group: 'Leave',
    icon: CalendarRange,
    description: 'Approved and pending leave days by person and leave type over a period.',
  },
  'leave-balances': {
    group: 'Leave',
    icon: Wallet,
    description: 'Allocated, carried forward, adjusted, used, pending and available days for a year.',
  },
  'approval-history': {
    group: 'Leave',
    icon: ClipboardList,
    description: 'Every submission, approval, rejection and cancellation with who acted and when.',
  },
};

export function describeReport(key: string): CatalogueEntry {
  return catalogue[key] ?? { group: 'Attendance', icon: FileText, description: 'Run this report to preview and export it.' };
}

const filterNames: Record<string, string> = {
  PERIOD: 'Period',
  YEAR: 'Year',
  EMPLOYEE: 'Employee',
  DEPARTMENT: 'Department',
  LEAVE_TYPE: 'Leave type',
  STATUS: 'Status',
};

export const filterName = (filter: string) => filterNames[filter] ?? filter;
