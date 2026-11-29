package com.leavedesk.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import tools.jackson.databind.JsonNode;

@Tag("REQ-RPT-13")
class ReportValidationIT extends NovemberFixture {

    @Test
    void thePeriodDefaultsToTheCurrentMonth() throws Exception {
        JsonNode report = report(hr, "working-hours");

        assertThat(report.get("from").asString()).isEqualTo("2026-11-01");
        assertThat(report.get("to").asString()).isEqualTo("2026-11-30");
        assertThat(report.get("filters").get(0).get("value").asString()).isEqualTo("1 Nov 2026 – 30 Nov 2026");
    }

    @Test
    void rangesAreLimitedTo366Days() throws Exception {
        mvc.perform(request("working-hours", "from", "2026-01-01", "to", "2027-01-01").with(as(hr)))
                .andExpect(status().isOk());
        mvc.perform(request("working-hours", "from", "2026-01-01", "to", "2027-01-02").with(as(hr)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INVALID_DATE_RANGE"));
        mvc.perform(request("working-hours", "from", "2026-11-13", "to", "2026-11-12").with(as(hr)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INVALID_DATE_RANGE"));
        mvc.perform(request("working-hours", "from", "2026-11-13", "to", "2026-11-13").with(as(hr)))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            working-hours | from=2026-11-01 | Choose both a start date and an end date.
            working-hours | to=2026-11-01 | Choose both a start date and an end date.
            working-hours | month=2026-11&from=2026-11-01 | Choose either a month or a start and end date.
            working-hours | year=2026 | The year filter does not apply to this report.
            leave-balances | month=2026-11 | The dates filter does not apply to this report.
            leave-balances | year=1999 | Choose a year between 2000 and 2100.
            monthly-attendance | status=APPROVED | The status filter does not apply to this report.
            monthly-attendance | leaveTypeId=1 | The leave type filter does not apply to this report.
            department-summary | employeeId=1 | The employee filter does not apply to this report.
            employee-attendance | departmentId=1 | The department filter does not apply to this report.
            approval-history | status=DONE | Choose a valid leave status.
            working-hours | format=xlsx | Choose json, csv or pdf as the format.
            working-hours | size=201 | Page must be 0 or more and size between 1 and 200.
            working-hours | page=-1 | Page must be 0 or more and size between 1 and 200.
            working-hours | size=0 | Page must be 0 or more and size between 1 and 200.
            """)
    void invalidFiltersAreRejectedWithAMessage(String type, String query, String message) throws Exception {
        mvc.perform(request(type, pairs(query)).with(as(hr)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.detail").value(message));
    }

    @Test
    void malformedParametersAreRejected() throws Exception {
        mvc.perform(request("working-hours", "from", "13-11-2026", "to", "2026-11-14").with(as(hr)))
                .andExpect(status().isBadRequest());
        mvc.perform(request("working-hours", "month", "November").with(as(hr))).andExpect(status().isBadRequest());
    }

    @Test
    void thePreviewIsPaginated() throws Exception {
        JsonNode first = report(hr, "employee-attendance", "from", FROM, "to", TO, "employeeId",
                String.valueOf(zoe.employeeId()), "size", "5");
        JsonNode last = report(hr, "employee-attendance", "from", FROM, "to", TO, "employeeId",
                String.valueOf(zoe.employeeId()), "size", "5", "page", "2");
        JsonNode beyond = report(hr, "employee-attendance", "from", FROM, "to", TO, "employeeId",
                String.valueOf(zoe.employeeId()), "size", "5", "page", "9");

        assertThat(first.get("rows").get("items").size()).isEqualTo(5);
        assertThat(first.get("rows").get("totalItems").asInt()).isEqualTo(12);
        assertThat(first.get("rows").get("totalPages").asInt()).isEqualTo(3);
        assertThat(column(last, "date")).containsExactly("2026-11-12", "2026-11-13");
        assertThat(beyond.get("rows").get("items").size()).isZero();
        assertThat(first.get("summary").size()).isEqualTo(11);
    }

    private static String[] pairs(String query) {
        return query.replace('=', '&').split("&");
    }
}
