package com.leavedesk.report;

import com.leavedesk.report.NativeSql.Clause;

/**
 * Whose data a report may contain (REQ-RPT-12): everyone, the viewer and their direct reports, or only the viewer.
 */
public record ReportScope(Kind kind, long viewerId) {

    public enum Kind {
        ORGANISATION("Whole organisation"),
        TEAM("Me and my direct reports"),
        SELF("Me");

        private final String label;

        Kind(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** The scope as a condition on the employee table under {@code alias}. */
    public Clause clause(String alias) {
        return switch (kind) {
            case ORGANISATION -> Clause.TRUE;
            case TEAM -> Clause.of("(" + alias + ".id = :viewerId OR " + alias + ".manager_id = :viewerId)",
                    "viewerId", viewerId);
            case SELF -> Clause.of(alias + ".id = :viewerId", "viewerId", viewerId);
        };
    }
}
