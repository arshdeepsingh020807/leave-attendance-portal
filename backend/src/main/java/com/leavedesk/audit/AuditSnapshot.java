package com.leavedesk.audit;

import java.util.LinkedHashMap;
import java.util.Map;

/** Builds the before/after maps stored in the audit trail. Unlike {@code Map.of}, values may be null. */
public final class AuditSnapshot {

    private AuditSnapshot() {
    }

    /** @param keysAndValues alternating keys (strings) and values, in display order */
    public static Map<String, Object> of(Object... keysAndValues) {
        if (keysAndValues.length % 2 != 0) {
            throw new IllegalArgumentException("Keys and values must come in pairs");
        }
        Map<String, Object> snapshot = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            snapshot.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        return snapshot;
    }
}
