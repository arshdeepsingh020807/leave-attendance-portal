package com.leavedesk.search;

import java.util.Locale;

/** Builds LIKE patterns that treat user input as literal text, so '%' and '_' in a search do not act as wildcards. */
public final class LikePattern {

    /** Pass to SQL as {@code ESCAPE '\'} and to JPA criteria as {@code like(expression, pattern, ESCAPE)}. */
    public static final char ESCAPE = '\\';

    private LikePattern() {
    }

    /** A lower-case "contains" pattern for comparing against {@code lower(column)}. */
    public static String contains(String text) {
        String escaped = text.trim().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }
}
