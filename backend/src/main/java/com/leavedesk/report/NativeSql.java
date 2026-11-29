package com.leavedesk.report;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.hibernate.query.NativeQuery;
import org.springframework.stereotype.Component;

import jakarta.persistence.EntityManager;

/**
 * Read-only SQL over tables that have no entity in this module (leave, notifications, audit). Queries run through the
 * JPA session, so Hibernate statistics count them, and every column is given an explicit Java type.
 */
@Component
public class NativeSql {

    private final EntityManager entityManager;

    public NativeSql(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    public record Col(String name, Class<?> type) {
    }

    public static Col col(String name, Class<?> type) {
        return new Col(name, type);
    }

    /** A SQL condition with its named parameters, combined with {@link #and}. */
    public record Clause(String sql, Map<String, Object> params) {

        public static final Clause TRUE = new Clause("TRUE", Map.of());

        public static Clause of(String sql, String name, Object value) {
            return new Clause(sql, Map.of(name, value));
        }

        public Clause and(Clause other) {
            Map<String, Object> merged = new LinkedHashMap<>(params);
            merged.putAll(other.params);
            return new Clause(sql + " AND " + other.sql, merged);
        }

        public Clause and(String condition, String name, Object value) {
            return and(of(condition, name, value));
        }
    }

    /** Rows as arrays in column order; a single column still yields one-element arrays. */
    @SuppressWarnings("unchecked") // Native queries are untyped; the scalars fix each column's Java type.
    public List<Object[]> rows(String sql, Map<String, ?> params, Col... columns) {
        NativeQuery<Object> query = entityManager.createNativeQuery(sql).unwrap(NativeQuery.class);
        params.forEach(query::setParameter);
        for (Col column : columns) {
            query.addScalar(column.name(), column.type());
        }
        return query.getResultList().stream()
                .map(row -> row instanceof Object[] array ? array : new Object[] {row}).toList();
    }

    public long count(String sql, Map<String, ?> params) {
        return (Long) rows(sql, params, col("n", Long.class)).getFirst()[0];
    }
}
