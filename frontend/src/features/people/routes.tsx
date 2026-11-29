import { requirePermission } from '@/app/guards';
import type { Feature } from '@/app/types';
import { peopleNav, peopleShortcuts } from './nav';

const editors = async () => await import('./EmployeeEditorPages');
const departments = async () => await import('./DepartmentsPage');

export const peopleFeature: Feature = {
  id: 'people',
  routes: [
    {
      path: 'employees',
      handle: { crumb: 'Directory' },
      children: [
        { index: true, lazy: async () => ({ Component: (await import('./DirectoryPage')).DirectoryPage }) },
        requirePermission('EMPLOYEE_MANAGE', [
          { path: 'new', handle: { crumb: 'Add employee' }, lazy: async () => ({ Component: (await editors()).NewEmployeePage }) },
        ]),
        {
          path: ':employeeId',
          handle: { crumb: 'Employee' },
          children: [
            { index: true, lazy: async () => ({ Component: (await import('./EmployeeProfilePage')).EmployeeProfilePage }) },
            requirePermission('EMPLOYEE_MANAGE', [
              { path: 'edit', handle: { crumb: 'Edit' }, lazy: async () => ({ Component: (await editors()).EditEmployeePage }) },
            ]),
          ],
        },
      ],
    },
    {
      path: 'departments',
      handle: { crumb: 'Departments' },
      children: [
        { index: true, lazy: async () => ({ Component: (await departments()).DepartmentsPage }) },
        { path: ':departmentId', handle: { crumb: 'Department' }, lazy: async () => ({ Component: (await departments()).DepartmentDetailPage }) },
      ],
    },
  ],
  nav: peopleNav,
  shortcuts: peopleShortcuts,
};
