/** Links into the leave pages, so other features never hard-code these URLs. */
export const leavePaths = {
  mine: '/leave',
  apply: '/leave/apply',
  balances: '/leave/balances',
  compOff: '/leave/comp-off',
  compOffReview: '/leave/comp-off/review',
  request: (id: number) => `/leave/requests/${id}`,
};
