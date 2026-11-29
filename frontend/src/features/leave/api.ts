import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api, type PageResponse } from '@/lib/api';
import { queryKeys } from '@/lib/query';

/** Mirrors com.leavedesk.leave.request.domain.LeaveStatus. */
export type LeaveStatus = 'PENDING_MANAGER' | 'PENDING_HR' | 'APPROVED' | 'REJECTED_BY_MANAGER' | 'REJECTED_BY_HR' | 'CANCELLED';
export type LeaveSession = 'FULL_DAY' | 'FIRST_HALF' | 'SECOND_HALF';
export type ActingRole = 'EMPLOYEE' | 'MANAGER' | 'HR' | 'ADMIN_AS_HR' | 'SYSTEM';
export type AllowedAction = 'APPROVE' | 'REJECT' | 'CANCEL' | 'CURTAIL';
export type Accrual = 'ANNUAL' | 'MONTHLY' | 'NONE';

export const LEAVE_STATUSES: readonly LeaveStatus[] = [
  'PENDING_MANAGER',
  'PENDING_HR',
  'APPROVED',
  'REJECTED_BY_MANAGER',
  'REJECTED_BY_HR',
  'CANCELLED',
];

export interface EmployeeRef {
  id: number;
  name: string;
  employeeCode: string;
  department: string;
}

export interface TypeRef {
  id: number;
  code: string;
  name: string;
  color: string;
}

export interface LeaveItem {
  id: number;
  employee: EmployeeRef;
  leaveType: TypeRef;
  startDate: string;
  endDate: string;
  session: LeaveSession;
  days: number;
  status: LeaveStatus;
  submittedAt: string;
}

export interface TimelineEntry {
  action: string;
  actingRole: ActingRole;
  actor: { id: number; name: string } | null;
  fromStatus: LeaveStatus | null;
  toStatus: LeaveStatus;
  remarks: string | null;
  at: string;
}

interface BalanceFigures {
  balanceId: number;
  year: number;
  allocated: number;
  carried: number;
  adjusted: number;
  used: number;
  pending: number;
  /** Null for leave types that need no balance (unpaid leave). */
  available: number | null;
}

export interface LeaveDetail extends LeaveItem {
  reason: string;
  originalEndDate: string;
  decidedAt: string | null;
  version: number;
  timeline: TimelineEntry[];
  balance: BalanceFigures | null;
  allowedActions: AllowedAction[];
}

export interface QuoteProblem {
  code: string;
  message: string;
}

export interface Quote {
  days: number;
  workingDates: string[];
  excludedDates: { date: string; reason: 'WEEKEND' | 'HOLIDAY'; name: string | null }[];
  available: number | null;
  projected: number | null;
  valid: boolean;
  problems: QuoteProblem[];
}

export interface QuoteBody {
  leaveTypeId: number;
  startDate: string;
  endDate: string;
  session: LeaveSession;
}

export interface LeaveType {
  id: number;
  code: string;
  name: string;
  description: string | null;
  paid: boolean;
  requiresBalance: boolean;
  allowHalfDay: boolean;
  maxBackdateDays: number;
  maxConsecutiveDays: number | null;
  compOff: boolean;
  color: string;
  active: boolean;
  sortOrder: number;
  version: number;
}

export interface Balance extends BalanceFigures {
  leaveType: { id: number; code: string; name: string; color: string; paid: boolean; requiresBalance: boolean };
}

export type LedgerEntryType =
  | 'ALLOCATION'
  | 'ACCRUAL'
  | 'CARRY_FORWARD'
  | 'RESERVE'
  | 'RELEASE'
  | 'DEDUCT'
  | 'REVERSAL'
  | 'ADJUSTMENT'
  | 'COMP_OFF_CREDIT'
  | 'EXPIRY';

export interface LedgerEntry {
  id: number;
  entryType: LedgerEntryType;
  amount: number;
  requestId: number | null;
  actor: { id: number; name: string } | null;
  note: string | null;
  createdAt: string;
}

export interface LeaveListParams {
  scope: 'mine' | 'team' | 'all';
  page: number;
  size: number;
  sort?: string;
  status?: LeaveStatus;
  leaveTypeId?: number;
  from?: string;
  to?: string;
}

export function useLeaveTypes(includeInactive = false) {
  return useQuery({
    queryKey: queryKeys.leave.types(includeInactive),
    queryFn: () => api.get<LeaveType[]>('/api/leave-types', { includeInactive: includeInactive || undefined }),
    staleTime: 5 * 60_000,
  });
}

/** Balances of every active leave type; `employeeId` of the signed-in user reads /me. */
export function useBalances(employeeId: number, year: number, self: boolean) {
  return useQuery({
    queryKey: queryKeys.leave.balances(employeeId, year),
    queryFn: () =>
      self
        ? api.get<Balance[]>('/api/leave-balances/me', { year })
        : api.get<Balance[]>('/api/leave-balances', { employeeId, year }),
  });
}

export function useLedger(balanceId: number | null) {
  return useQuery({
    queryKey: queryKeys.leave.ledger(balanceId ?? 0),
    queryFn: () => api.get<LedgerEntry[]>(`/api/leave-balances/${balanceId ?? 0}/ledger`),
    enabled: balanceId !== null,
  });
}

export function useLeaveRequests(params: LeaveListParams) {
  return useQuery({
    queryKey: queryKeys.leave.requests(params),
    queryFn: ({ signal }) => api.get<PageResponse<LeaveItem>>('/api/leave-requests', { ...params }, signal),
    placeholderData: keepPreviousData,
  });
}

export function useLeaveRequest(id: number) {
  return useQuery({
    queryKey: queryKeys.leave.request(id),
    queryFn: () => api.get<LeaveDetail>(`/api/leave-requests/${id}`),
  });
}

export function useQuote(body: QuoteBody | null) {
  return useQuery({
    queryKey: queryKeys.leave.quote(body ?? {}),
    queryFn: () => api.post<Quote>('/api/leave-requests/quote', body),
    enabled: body !== null,
    placeholderData: keepPreviousData,
    staleTime: 0,
  });
}

/** Leave changes ripple into balances, queues and calendars, so every leave-related cache is refreshed. */
export function useInvalidateLeave() {
  const queryClient = useQueryClient();
  return () =>
    Promise.all([
      queryClient.invalidateQueries({ queryKey: queryKeys.leave.all }),
      queryClient.invalidateQueries({ queryKey: queryKeys.calendar.all }),
    ]);
}

export type LeaveActionBody =
  | { action: 'approve' | 'cancel'; remarks?: string }
  | { action: 'reject'; remarks: string }
  | { action: 'curtail'; remarks: string; newEndDate: string };

/** Runs a workflow action with the version the user saw; the response is the request as it now stands. */
export function useLeaveAction(id: number) {
  const queryClient = useQueryClient();
  const invalidate = useInvalidateLeave();
  return useMutation({
    mutationFn: ({ action, ...body }: LeaveActionBody & { version: number }) =>
      api.post<LeaveDetail>(`/api/leave-requests/${id}/${action}`, body),
    onSuccess: async (detail) => {
      queryClient.setQueryData(queryKeys.leave.request(id), detail);
      await invalidate();
    },
  });
}
