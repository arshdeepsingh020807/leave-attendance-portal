/** Test data shaped exactly like the leave API's response records. Used only by tests. */
import { http, HttpResponse } from 'msw';
import { server } from '@/test/server';
import type { Balance, LeaveDetail, LeaveItem, LeaveType, Quote } from './api';

const type = (id: number, code: string, name: string, color: string, extra: Partial<LeaveType> = {}): LeaveType => ({
  id,
  code,
  name,
  description: null,
  paid: true,
  requiresBalance: true,
  allowHalfDay: true,
  maxBackdateDays: 0,
  maxConsecutiveDays: null,
  compOff: false,
  color,
  active: true,
  sortOrder: id,
  version: 0,
  ...extra,
});

export const leaveTypes: LeaveType[] = [
  type(1, 'CL', 'Casual leave', '#2563eb', { maxConsecutiveDays: 3 }),
  type(3, 'EL', 'Earned leave', '#7c3aed', { allowHalfDay: false }),
  type(5, 'UL', 'Unpaid leave', '#475569', { paid: false, requiresBalance: false }),
];

const summary = (t: LeaveType) => ({ id: t.id, code: t.code, name: t.name, color: t.color, paid: t.paid, requiresBalance: t.requiresBalance });

export const balances: Balance[] = [
  { balanceId: 101, leaveType: summary(leaveTypes[0] as LeaveType), year: 2026, allocated: 11, carried: 0, adjusted: 0, used: 4, pending: 1, available: 6 },
  { balanceId: 103, leaveType: summary(leaveTypes[1] as LeaveType), year: 2026, allocated: 13.75, carried: 6, adjusted: 1, used: 8, pending: 3, available: 9.75 },
  { balanceId: 105, leaveType: summary(leaveTypes[2] as LeaveType), year: 2026, allocated: 0, carried: 0, adjusted: 0, used: 2, pending: 0, available: null },
];

export const quote: Quote = {
  days: 3,
  workingDates: ['2026-12-21', '2026-12-22', '2026-12-24'],
  excludedDates: [
    { date: '2026-12-25', reason: 'HOLIDAY', name: 'Christmas' },
    { date: '2026-12-26', reason: 'WEEKEND', name: null },
  ],
  available: 9.75,
  projected: 6.75,
  valid: true,
  problems: [],
};

const ref = (t: LeaveType) => ({ id: t.id, code: t.code, name: t.name, color: t.color });
export const priya = { id: 11, name: 'Priya Sharma', employeeCode: 'EMP-0011', department: 'Finance' };
export const ravi = { id: 14, name: 'Ravi Kumar', employeeCode: 'EMP-0014', department: 'Finance' };

export function leaveItem(overrides: Partial<LeaveItem> = {}): LeaveItem {
  return {
    id: 41,
    employee: priya,
    leaveType: ref(leaveTypes[1] as LeaveType),
    startDate: '2027-01-11',
    endDate: '2027-01-13',
    session: 'FULL_DAY',
    days: 3,
    status: 'PENDING_MANAGER',
    submittedAt: new Date(Date.now() - 3_600_000).toISOString(),
    ...overrides,
  };
}

export function leaveDetail(overrides: Partial<LeaveDetail> = {}): LeaveDetail {
  const base = leaveItem(overrides);
  return {
    ...base,
    reason: 'Family wedding in Jaipur.',
    originalEndDate: base.endDate,
    decidedAt: null,
    version: 2,
    timeline: [
      { action: 'SUBMIT', actingRole: 'EMPLOYEE', actor: { id: base.employee.id, name: base.employee.name }, fromStatus: null, toStatus: 'PENDING_MANAGER', remarks: null, at: base.submittedAt },
    ],
    balance: { balanceId: 103, year: 2027, allocated: 15, carried: 4, adjusted: 0, used: 0, pending: 3, available: 16 },
    allowedActions: [],
    ...overrides,
  };
}

export const page = <T>(items: T[], extra: { page?: number; totalItems?: number; totalPages?: number } = {}) => ({
  items,
  page: extra.page ?? 0,
  size: 20,
  totalItems: extra.totalItems ?? items.length,
  totalPages: extra.totalPages ?? (items.length ? 1 : 0),
});

/** Leave types and the signed-in user's balances, which most leave pages load. */
export function serveLeaveBasics() {
  server.use(
    http.get('/api/leave-types', () => HttpResponse.json(leaveTypes)),
    http.get('/api/leave-balances/me', () => HttpResponse.json(balances)),
  );
}
