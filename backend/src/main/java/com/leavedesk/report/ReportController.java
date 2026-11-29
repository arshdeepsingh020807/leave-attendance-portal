package com.leavedesk.report;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.web.PageResponse;
import com.leavedesk.report.ReportResult.ColumnType;
import com.leavedesk.report.ReportResult.Filter;
import com.leavedesk.report.ReportResult.Organisation;

/**
 * Reports as a paginated JSON preview or as CSV and PDF downloads, all rendered from the same {@link ReportResult}
 * (REQ-RPT-13). Scope rules live in {@link ReportAccess}.
 */
@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private static final int DEFAULT_SIZE = 50;
    private static final int MAX_SIZE = 200;
    private static final MediaType CSV = new MediaType("text", "csv", StandardCharsets.UTF_8);

    private final ReportService reports;
    private final ReportAccess access;
    private final PdfRenderer pdf;

    public ReportController(ReportService reports, ReportAccess access, PdfRenderer pdf) {
        this.reports = reports;
        this.access = access;
        this.pdf = pdf;
    }

    public record ReportInfo(String key, String title, List<String> filters) {
    }

    public record ColumnView(String key, String label, ColumnType type) {
    }

    public record MetricView(String label, Object value) {
    }

    public record ReportView(String type, String title, LocalDate from, LocalDate to, Organisation organisation,
            OffsetDateTime generatedAt, String generatedBy, List<Filter> filters, List<MetricView> summary,
            List<ColumnView> columns, PageResponse<Map<String, Object>> rows) {
    }

    /** The reports the caller may run, with the filters each accepts. */
    @GetMapping
    public List<ReportInfo> available(@AuthenticationPrincipal AuthenticatedUser user) {
        return Arrays.stream(ReportType.values()).filter(type -> allowed(user, type))
                .map(type -> new ReportInfo(type.key(), type.title(),
                        type.filters().stream().map(Enum::name).toList()))
                .toList();
    }

    @GetMapping("/{type}")
    public ResponseEntity<?> report(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable String type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) YearMonth month, @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Long employeeId, @RequestParam(required = false) Long departmentId,
            @RequestParam(required = false) Long leaveTypeId, @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "json") String format, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + DEFAULT_SIZE) int size) {
        if (!List.of("json", "csv", "pdf").contains(format)) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Choose json, csv or pdf as the format.");
        }
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED,
                    "Page must be 0 or more and size between 1 and " + MAX_SIZE + ".");
        }
        ReportResult result = reports.generate(user, ReportType.fromKey(type), new ReportService.Criteria(from, to,
                month, year, employeeId, departmentId, leaveTypeId, status));
        return switch (format) {
            case "csv" -> download(result, "csv", CSV, CsvWriter.write(result.columns(), result.rows()));
            case "pdf" -> download(result, "pdf", MediaType.APPLICATION_PDF, pdf.render(result));
            default -> ResponseEntity.ok(view(result, page, size));
        };
    }

    private boolean allowed(AuthenticatedUser user, ReportType type) {
        try {
            access.scope(user, type);
            return true;
        } catch (ApiException ex) {
            return false;
        }
    }

    private static ReportView view(ReportResult result, int page, int size) {
        int total = result.rows().size();
        int start = (int) Math.min((long) page * size, total);
        List<Map<String, Object>> items = result.rows().subList(start, Math.min(start + size, total)).stream()
                .map(row -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    IntStream.range(0, row.size()).forEach(i -> item.put(result.columns().get(i).key(),
                            Cells.json(row.get(i))));
                    return item;
                }).toList();
        return new ReportView(result.type().key(), result.title(), result.from(), result.to(),
                result.organisation(), result.generatedAt(), result.generatedBy(), result.filters(),
                result.summary().stream().map(metric -> new MetricView(metric.label(), Cells.json(metric.value())))
                        .toList(),
                result.columns().stream().map(column -> new ColumnView(column.key(), column.label(), column.type()))
                        .toList(),
                new PageResponse<>(items, page, size, total, (total + size - 1) / size));
    }

    private static ResponseEntity<byte[]> download(ReportResult result, String extension, MediaType type,
            byte[] body) {
        return ResponseEntity.ok()
                .contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename(result, extension)).build().toString())
                .body(body);
    }

    /**
     * {@code leavedesk-monthly-attendance-2026-11.csv} for a calendar month, {@code …-2026.pdf} for a year and
     * {@code …-2026-11-02_2026-11-13.csv} for any other range.
     */
    static String filename(ReportResult result, String extension) {
        LocalDate from = result.from();
        LocalDate to = result.to();
        String period;
        if (result.type().accepts(ReportType.Filter.YEAR)) {
            period = String.valueOf(from.getYear());
        } else if (from.getDayOfMonth() == 1 && to.equals(YearMonth.from(from).atEndOfMonth())) {
            period = YearMonth.from(from).toString();
        } else {
            period = from + "_" + to;
        }
        return "leavedesk-" + result.type().key() + "-" + period + "." + extension;
    }
}
