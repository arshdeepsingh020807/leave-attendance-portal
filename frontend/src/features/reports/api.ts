import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { api, type PageResponse } from '@/lib/api';
import { queryKeys } from '@/lib/query';

/** Mirrors com.leavedesk.report.ReportController and ReportType. */

export type ReportFilter = 'PERIOD' | 'YEAR' | 'EMPLOYEE' | 'DEPARTMENT' | 'LEAVE_TYPE' | 'STATUS';

export interface ReportInfo {
  key: string;
  title: string;
  filters: ReportFilter[];
}

export type ColumnType = 'TEXT' | 'NUMBER' | 'DATE' | 'TIME' | 'DATETIME';
export type Cell = string | number | null;

export interface ReportData {
  type: string;
  title: string;
  from: string;
  to: string;
  organisation: { name: string; address: string | null };
  generatedAt: string;
  generatedBy: string;
  filters: { label: string; value: string }[];
  summary: { label: string; value: Cell }[];
  columns: { key: string; label: string; type: ColumnType }[];
  rows: PageResponse<Record<string, Cell>>;
}

/** Report request parameters exactly as sent to the API (and kept in the page URL). */
export type ReportParams = Record<string, string | number>;

export function useReports() {
  return useQuery({
    queryKey: queryKeys.reports.available,
    queryFn: ({ signal }) => api.get<ReportInfo[]>('/api/reports', undefined, signal),
    staleTime: 5 * 60_000,
  });
}

export function useReportPreview(type: string, params: ReportParams, enabled: boolean) {
  return useQuery({
    queryKey: queryKeys.reports.preview(type, params),
    queryFn: ({ signal }) => api.get<ReportData>(`/api/reports/${type}`, params, signal),
    enabled,
    placeholderData: keepPreviousData,
  });
}

interface Lookups {
  departments: { id: number; code: string; name: string }[];
}

export function useDepartments(enabled: boolean) {
  return useQuery({
    queryKey: queryKeys.reports.lookups,
    queryFn: ({ signal }) => api.get<Lookups>('/api/lookups', undefined, signal),
    select: (data) => data.departments,
    enabled,
    staleTime: 5 * 60_000,
  });
}

export function useLeaveTypes(enabled: boolean) {
  return useQuery({
    queryKey: queryKeys.reports.leaveTypes,
    queryFn: ({ signal }) => api.get<{ id: number; name: string; color: string }[]>('/api/leave-types', undefined, signal),
    enabled,
    staleTime: 5 * 60_000,
  });
}

export interface EmployeeOption {
  id: number;
  name: string;
  employeeCode: string;
  designation: string;
  department: { id: number; name: string } | null;
}

export function useEmployeeSearch(params: ReportParams, enabled: boolean) {
  return useQuery({
    queryKey: queryKeys.reports.employees(params),
    queryFn: ({ signal }) => api.get<PageResponse<EmployeeOption>>('/api/employees', params, signal),
    enabled,
    placeholderData: keepPreviousData,
  });
}
