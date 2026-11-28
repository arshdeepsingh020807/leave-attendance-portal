package com.leavedesk.search;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.leavedesk.common.web.PageResponse;

/**
 * A paginated SQL query with optional filters. Sort properties are written into the ORDER BY clause as SQL
 * expressions, so they must come from a server-side whitelist passed to {@code PageQuery.toPageable}.
 */
public final class PagedSql {

    private final String select;
    private final String from;
    private final String uniqueKey;
    private final List<String> conditions = new ArrayList<>();
    private final Map<String, Object> params = new HashMap<>();

    /**
     * @param select the column list, starting with SELECT
     * @param from the FROM clause with its joins
     * @param uniqueKey a unique column sorted on last, so rows with equal sort values keep a stable page order
     */
    public PagedSql(String select, String from, String uniqueKey) {
        this.select = select;
        this.from = from;
        this.uniqueKey = uniqueKey;
    }

    public PagedSql where(String condition) {
        conditions.add(condition);
        return this;
    }

    public PagedSql where(String condition, String param, Object value) {
        params.put(param, value);
        return where(condition);
    }

    public <T> PageResponse<T> fetch(JdbcClient jdbc, Pageable pageable, RowMapper<T> mapper) {
        String filter = conditions.isEmpty() ? "" : " WHERE " + String.join(" AND ", conditions);
        long total = jdbc.sql("SELECT count(*) " + from + filter).params(params).query(Long.class).single();
        Map<String, Object> pageParams = new HashMap<>(params);
        pageParams.put("pageLimit", pageable.getPageSize());
        pageParams.put("pageOffset", pageable.getOffset());
        List<T> items = jdbc.sql(select + " " + from + filter + orderBy(pageable.getSort())
                        + " LIMIT :pageLimit OFFSET :pageOffset")
                .params(pageParams).query(mapper).list();
        int totalPages = (int) ((total + pageable.getPageSize() - 1) / pageable.getPageSize());
        return new PageResponse<>(items, pageable.getPageNumber(), pageable.getPageSize(), total, totalPages);
    }

    private String orderBy(Sort sort) {
        return sort.and(Sort.by(Sort.Order.desc(uniqueKey))).stream()
                .map(order -> order.getProperty() + (order.isAscending() ? " ASC" : " DESC"))
                .collect(Collectors.joining(", ", " ORDER BY ", ""));
    }
}
