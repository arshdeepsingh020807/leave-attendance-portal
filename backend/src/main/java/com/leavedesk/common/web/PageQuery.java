package com.leavedesk.common.web;

import java.util.Map;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;

/**
 * Page, size and sort parameters as sent by the client. Sorting is limited to a per-endpoint whitelist that maps
 * public field names to entity properties, so clients cannot sort on (or probe) arbitrary columns.
 */
public record PageQuery(Integer page, Integer size, String sort) {

    public static final int MAX_SIZE = 100;
    private static final int DEFAULT_SIZE = 20;

    /**
     * @param allowed public sort key → entity property path
     * @param fallback sort used when the client sends none
     */
    public Pageable toPageable(Map<String, String> allowed, Sort fallback) {
        int pageNumber = page == null ? 0 : page;
        int pageSize = size == null ? DEFAULT_SIZE : Math.min(size, MAX_SIZE);
        if (pageNumber < 0 || pageSize < 1) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Page must be 0 or more and size must be 1 or more.");
        }
        return PageRequest.of(pageNumber, pageSize, parseSort(allowed, fallback));
    }

    private Sort parseSort(Map<String, String> allowed, Sort fallback) {
        if (sort == null || sort.isBlank()) {
            return fallback;
        }
        String[] parts = sort.split(",", 2);
        String property = allowed.get(parts[0].trim());
        if (property == null) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Sorting by '" + parts[0].trim() + "' is not supported.");
        }
        String direction = parts.length > 1 ? parts[1].trim().toLowerCase() : "asc";
        return switch (direction) {
            case "asc" -> Sort.by(Sort.Order.asc(property));
            case "desc" -> Sort.by(Sort.Order.desc(property));
            default -> throw new ApiException(ErrorCode.VALIDATION_FAILED, "Sort direction must be asc or desc.");
        };
    }
}
