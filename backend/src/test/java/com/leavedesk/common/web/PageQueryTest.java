package com.leavedesk.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import com.leavedesk.common.error.ApiException;

class PageQueryTest {

    private static final Map<String, String> ALLOWED = Map.of("name", "lastName", "joined", "joiningDate");
    private static final Sort FALLBACK = Sort.by("id");

    @Test
    void defaultsAndCapsPageSize() {
        Pageable defaults = new PageQuery(null, null, null).toPageable(ALLOWED, FALLBACK);
        assertThat(defaults.getPageNumber()).isZero();
        assertThat(defaults.getPageSize()).isEqualTo(20);
        assertThat(defaults.getSort()).isEqualTo(FALLBACK);
        assertThat(new PageQuery(2, 5000, null).toPageable(ALLOWED, FALLBACK).getPageSize())
                .isEqualTo(PageQuery.MAX_SIZE);
    }

    @Test
    void mapsWhitelistedSortKeysToProperties() {
        Pageable pageable = new PageQuery(0, 10, "joined,desc").toPageable(ALLOWED, FALLBACK);
        assertThat(pageable.getSort()).isEqualTo(Sort.by(Sort.Order.desc("joiningDate")));
        assertThat(new PageQuery(0, 10, "name").toPageable(ALLOWED, FALLBACK).getSort())
                .isEqualTo(Sort.by(Sort.Order.asc("lastName")));
    }

    @Test
    void rejectsUnknownSortKeysDirectionsAndNegativePages() {
        assertThatThrownBy(() -> new PageQuery(0, 10, "passwordHash").toPageable(ALLOWED, FALLBACK))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> new PageQuery(0, 10, "name;drop table x").toPageable(ALLOWED, FALLBACK))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> new PageQuery(0, 10, "name,sideways").toPageable(ALLOWED, FALLBACK))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> new PageQuery(-1, 10, null).toPageable(ALLOWED, FALLBACK))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> new PageQuery(0, 0, null).toPageable(ALLOWED, FALLBACK))
                .isInstanceOf(ApiException.class);
    }
}
