package com.leavedesk.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import org.springframework.mock.web.MockHttpServletResponse;

import com.leavedesk.support.TestData.Person;

import tools.jackson.databind.JsonNode;

/** CSV and PDF exports rendered from the same result as the JSON preview (REQ-RPT-10, 11, 13). */
class ReportExportIT extends NovemberFixture {

    private static final String[] TYPES = {"monthly-attendance", "employee-attendance", "department-summary",
            "leave-utilisation", "leave-balances", "absenteeism", "late-arrivals", "working-hours",
            "approval-history"};

    private MockHttpServletResponse download(Person viewer, String type, String format, String... params)
            throws Exception {
        String[] all = Arrays.copyOf(params, params.length + 2);
        all[params.length] = "format";
        all[params.length + 1] = format;
        return mvc.perform(request(type, all).with(as(viewer))).andExpect(status().isOk()).andReturn().getResponse();
    }

    private static String[] period(String type) {
        return type.equals("leave-balances") ? new String[] {"year", "2026"} : new String[] {"from", FROM, "to", TO};
    }

    @Test
    @Tag("REQ-RPT-13")
    @Tag("REQ-RPT-10")
    void everyCsvExportEqualsItsJsonPreview() throws Exception {
        for (String type : TYPES) {
            JsonNode json = report(hr, type, concat(period(type), "size", "200"));
            List<List<String>> csv = Csv.parse(download(hr, type, "csv", period(type)).getContentAsByteArray());

            List<String> labels = new ArrayList<>();
            json.get("columns").forEach(column -> labels.add(column.get("label").asString()));
            assertThat(csv.getFirst()).as(type).isEqualTo(labels);
            assertThat(csv.subList(1, csv.size())).as(type).isEqualTo(rows(json));
            assertThat(csv).as(type).hasSize(json.get("rows").get("totalItems").asInt() + 1);
        }
    }

    @Test
    @Tag("REQ-RPT-10")
    void csvIsExcelFriendlyRfc4180() throws Exception {
        MockHttpServletResponse response = download(hr, "monthly-attendance", "csv", "month", "2026-11");
        byte[] bytes = response.getContentAsByteArray();
        String text = new String(bytes, StandardCharsets.UTF_8);

        assertThat(Arrays.copyOf(bytes, 3)).containsExactly(0xEF, 0xBB, 0xBF);
        assertThat(response.getContentType()).isEqualTo("text/csv;charset=UTF-8");
        assertThat(response.getHeader("Content-Disposition"))
                .isEqualTo("attachment; filename=\"leavedesk-monthly-attendance-2026-11.csv\"");
        assertThat(text).startsWith("﻿Employee code,Employee,Department,Working days,").endsWith("\r\n");
        assertThat(text.replace("\r\n", "")).doesNotContain("\n");
        assertThat(text).contains(",Zoë Ñúñez,Engineering,");
    }

    @Test
    @Tag("REQ-RPT-10")
    void csvQuotesSpecialCharactersAndNeutralisesFormulas() throws Exception {
        rename(admin, "=HYPERLINK(\"x\")", "Admin");
        rename(hr, "+Hema", "Rao, \"HR\"");
        rename(dev, "-Dev", "Rao");
        rename(carla, "@Carla", "Mendes");
        jdbc.sql("UPDATE leave_approval SET remarks = ? WHERE remarks = 'Enjoy the break'").param("\tEnjoy").update();
        jdbc.sql("UPDATE leave_approval SET remarks = ? WHERE remarks LIKE 'Team offsite%'")
                .param("\rLine one\nline two").update();

        String people = new String(download(hr, "working-hours", "csv", period("working-hours"))
                .getContentAsByteArray(), StandardCharsets.UTF_8);
        String approvals = new String(download(hr, "approval-history", "csv", period("approval-history"))
                .getContentAsByteArray(), StandardCharsets.UTF_8);

        assertThat(people).contains(",\"'=HYPERLINK(\"\"x\"\") Admin\",People,0,0.00,0.00,0\r\n")
                .contains(",\"'+Hema Rao, \"\"HR\"\"\",People,")
                .contains(",'-Dev Rao,Engineering,2,18.00,9.00,0\r\n")
                .contains(",'@Carla Mendes,Sales,");
        assertThat(approvals).contains(",'\tEnjoy\r\n").contains(",\"'\rLine one\nline two\"\r\n");
        assertThat(Csv.parse(approvals.getBytes(StandardCharsets.UTF_8))).hasSize(7);
    }

    @Test
    @Tag("REQ-RPT-10")
    void negativeNumbersStayNumbers() throws Exception {
        String balances = new String(download(hr, "leave-balances", "csv", "year", "2026").getContentAsByteArray(),
                StandardCharsets.UTF_8);

        assertThat(balances).contains(",Earned leave,13.75,5.00,-1.00,4.00,0.00,13.75\r\n")
                .contains(",Unpaid leave,0.00,0.00,0.00,2.00,0.00,\r\n");
    }

    @Test
    @Tag("REQ-RPT-11")
    void pdfCarriesHeaderFiltersSummaryAndPageNumbers() throws Exception {
        jdbc.sql("UPDATE org_setting SET name = 'Ünited Mills Pvt Ltd', address = '12 MG Road, Bengaluru'").update();
        MockHttpServletResponse response = download(hr, "monthly-attendance", "pdf", "from", FROM, "to", TO,
                "departmentId", String.valueOf(engineering.getId()));
        PdfReader pdf = new PdfReader(response.getContentAsByteArray());
        String page = flat(new PdfTextExtractor(pdf).getTextFromPage(1));

        assertThat(response.getContentType()).isEqualTo("application/pdf");
        assertThat(response.getHeader("Content-Disposition"))
                .isEqualTo("attachment; filename=\"leavedesk-monthly-attendance-2026-11-02_2026-11-13.pdf\"");
        assertThat(pdf.getNumberOfPages()).isEqualTo(1);
        assertThat(page).contains("Ünited Mills Pvt Ltd", "12 MG Road, Bengaluru", "Monthly attendance report",
                "Period: 2 Nov 2026 – 13 Nov 2026", "Department: Engineering", "Employees: Whole organisation",
                "Generated 28 Nov 2026, 10:00 (+05:30) by " + hr.principal().displayName(), "Present days",
                "Missing check-outs", "Zoë Ñúñez", "Arjun Mehta", "Page 1 of 1");
        assertThat(page).doesNotContain("Carla Mendes");
    }

    @Test
    @Tag("REQ-RPT-11")
    @Tag("REQ-RPT-13")
    void longPdfsRepeatTheHeaderAndKeepEveryRow() throws Exception {
        String[] year = {"from", "2026-01-01", "to", "2026-12-31", "employeeId", String.valueOf(zoe.employeeId())};
        JsonNode json = report(hr, "employee-attendance", year);
        PdfReader pdf = new PdfReader(download(hr, "employee-attendance", "pdf", year).getContentAsByteArray());
        PdfTextExtractor text = new PdfTextExtractor(pdf);
        int pages = pdf.getNumberOfPages();

        int rows = 0;
        assertThat(pages).isGreaterThan(1);
        for (int i = 1; i <= pages; i++) {
            String page = text.getTextFromPage(i);
            assertThat(flat(page)).contains("Date", "Check-in", "Early departure", "Page " + i + " of " + pages);
            // Only the Date column prints ISO dates; the header and filters use "1 Jan 2026".
            Matcher dates = Pattern.compile("\\b\\d{4}-\\d{2}-\\d{2}\\b").matcher(page);
            while (dates.find()) {
                rows++;
            }
        }
        assertThat(rows).isEqualTo(json.get("rows").get("totalItems").asInt()).isEqualTo(365);
    }

    @Test
    @Tag("REQ-RPT-11")
    void anEmptyPdfSaysSoOnOnePage() throws Exception {
        PdfReader pdf = new PdfReader(download(hr, "late-arrivals", "pdf", "from", FROM, "to", TO, "departmentId",
                String.valueOf(people.getId())).getContentAsByteArray());
        String page = flat(new PdfTextExtractor(pdf).getTextFromPage(1));

        assertThat(pdf.getNumberOfPages()).isEqualTo(1);
        assertThat(page).contains("Late arrivals report", "No records match the selected filters.", "Page 1 of 1")
                .doesNotContain("Minutes after start");
    }

    @Test
    @Tag("REQ-RPT-11")
    void yearlyReportsAreNamedByYear() throws Exception {
        assertThat(download(hr, "leave-balances", "pdf", "year", "2026").getHeader("Content-Disposition"))
                .isEqualTo("attachment; filename=\"leavedesk-leave-balances-2026.pdf\"");
    }

    /** Text extraction breaks wrapped labels and the page total onto separate lines. */
    private static String flat(String text) {
        return text.replaceAll("\\s+", " ");
    }

    private void rename(Person person, String first, String last) {
        jdbc.sql("UPDATE employee SET first_name = ?, last_name = ? WHERE id = ?")
                .params(first, last, person.employeeId()).update();
    }

    private static String[] concat(String[] first, String... rest) {
        String[] all = Arrays.copyOf(first, first.length + rest.length);
        System.arraycopy(rest, 0, all, first.length, rest.length);
        return all;
    }
}
