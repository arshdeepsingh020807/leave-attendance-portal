import { keepPreviousData, useQuery } from '@tanstack/react-query';
import type { Role } from '@/auth/types';
import { api, type PageResponse } from '@/lib/api';
import { queryKeys } from '@/lib/query';

export interface NamedRef {
  id: number;
  name: string;
}

type EmployeeStatus = 'ACTIVE' | 'INACTIVE';
export type EmploymentType = 'FULL_TIME' | 'PART_TIME' | 'CONTRACT' | 'INTERN';
export type DirectoryStatus = EmployeeStatus | 'ALL';

export const EMPLOYMENT_TYPES: { value: EmploymentType; label: string }[] = [
  { value: 'FULL_TIME', label: 'Full time' },
  { value: 'PART_TIME', label: 'Part time' },
  { value: 'CONTRACT', label: 'Contract' },
  { value: 'INTERN', label: 'Intern' },
];

export const employmentLabel = (type: EmploymentType) =>
  EMPLOYMENT_TYPES.find((option) => option.value === type)?.label ?? type;

export interface DirectoryEntry {
  id: number;
  employeeCode: string;
  name: string;
  email: string;
  designation: string;
  department: NamedRef;
  manager: NamedRef | null;
  status: EmployeeStatus;
  joiningDate: string;
}

interface EmployeeDetails {
  phone: string | null;
  dateOfBirth: string | null;
  address: string | null;
  emergencyContactName: string | null;
  emergencyContactPhone: string | null;
  exitDate: string | null;
  leavePolicy: NamedRef;
  workSchedule: NamedRef;
  roles: Role[];
}

export interface EmployeeView {
  id: number;
  employeeCode: string;
  firstName: string;
  lastName: string;
  name: string;
  email: string;
  designation: string;
  department: NamedRef;
  manager: NamedRef | null;
  joiningDate: string;
  employmentType: EmploymentType;
  status: EmployeeStatus;
  /** True when the viewer may see only the public directory card; `details` is then null. */
  restricted: boolean;
  details: EmployeeDetails | null;
  version: number;
}

export interface CreatedEmployee {
  employee: EmployeeView;
  setupUrl: string;
  setupExpiresAt: string;
}

export interface Lookups {
  departments: { id: number; name: string; code: string }[];
  managers: NamedRef[];
  leavePolicies: NamedRef[];
  workSchedules: NamedRef[];
}

export interface Department {
  id: number;
  code: string;
  name: string;
  description: string | null;
  head: NamedRef | null;
  active: boolean;
  headcount: number;
  version: number;
}

export interface DirectoryParams {
  q?: string;
  departmentId?: number;
  managerId?: number;
  status?: DirectoryStatus;
  page: number;
  size: number;
  sort?: string;
  [key: string]: string | number | undefined;
}

export function useDirectory(params: DirectoryParams, enabled = true) {
  return useQuery({
    queryKey: queryKeys.employees.list(params),
    queryFn: ({ signal }) => api.get<PageResponse<DirectoryEntry>>('/api/employees', params, signal),
    placeholderData: keepPreviousData,
    enabled,
  });
}

export function useEmployee(id: number) {
  return useQuery({
    queryKey: queryKeys.employees.detail(id),
    queryFn: ({ signal }) => api.get<EmployeeView>(`/api/employees/${id}`, undefined, signal),
  });
}

export function useLookups() {
  return useQuery({
    queryKey: queryKeys.lookups,
    queryFn: ({ signal }) => api.get<Lookups>('/api/lookups', undefined, signal),
    staleTime: 5 * 60_000,
  });
}

export function useDepartments() {
  return useQuery({
    queryKey: queryKeys.departments,
    queryFn: ({ signal }) => api.get<Department[]>('/api/departments', undefined, signal),
  });
}
