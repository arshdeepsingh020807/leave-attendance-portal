package com.leavedesk.leave.balance.domain;

/** How a policy rule grants its annual quota. */
public enum Accrual {
    /** The whole quota on the first day of the year, pro-rated by joining month in the joining year. */
    ANNUAL,
    /** One twelfth of the quota at the start of every month. */
    MONTHLY,
    /** Nothing is granted automatically (unpaid leave, comp-off). */
    NONE
}
