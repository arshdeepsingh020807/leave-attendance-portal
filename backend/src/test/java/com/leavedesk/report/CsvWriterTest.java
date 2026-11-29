package com.leavedesk.report;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("REQ-RPT-10")
class CsvWriterTest {

    private static final List<ReportResult.Column> COLUMNS = List.of(ReportResult.text("name", "Name, full"),
            ReportResult.number("days", "Days"));

    @Test
    void writesBomHeaderAndCrlfRows() {
        byte[] csv = CsvWriter.write(COLUMNS, List.of(Arrays.asList("Zoë", new BigDecimal("1.50")),
                Arrays.asList(null, 3)));

        assertThat(Arrays.copyOf(csv, 3)).containsExactly(0xEF, 0xBB, 0xBF);
        assertThat(new String(csv, 3, csv.length - 3, StandardCharsets.UTF_8))
                .isEqualTo("\"Name, full\",Days\r\nZoë,1.50\r\n,3\r\n");
    }

    @Test
    void anEmptyTableIsJustTheHeader() {
        assertThat(new String(CsvWriter.write(COLUMNS, List.of()), StandardCharsets.UTF_8))
                .isEqualTo("﻿\"Name, full\",Days\r\n");
    }

    @Test
    void quotesAndGuardsText() {
        assertThat(CsvWriter.field("plain")).isEqualTo("plain");
        assertThat(CsvWriter.field("")).isEmpty();
        assertThat(CsvWriter.field("a,b")).isEqualTo("\"a,b\"");
        assertThat(CsvWriter.field("say \"hi\"")).isEqualTo("\"say \"\"hi\"\"\"");
        assertThat(CsvWriter.field("\"")).isEqualTo("\"\"\"\"");
        assertThat(CsvWriter.field("=SUM(A1)")).isEqualTo("'=SUM(A1)");
        assertThat(CsvWriter.field("+1")).isEqualTo("'+1");
        assertThat(CsvWriter.field("-1")).isEqualTo("'-1");
        assertThat(CsvWriter.field("@cmd")).isEqualTo("'@cmd");
        assertThat(CsvWriter.field("=1,2")).isEqualTo("\"'=1,2\"");
        assertThat(CsvWriter.field("a=b")).isEqualTo("a=b");
        assertThat(CsvWriter.field("x-")).isEqualTo("x-");
        assertThat(CsvWriter.field(",lead")).isEqualTo("\",lead\"");
        assertThat(CsvWriter.field("\nlead")).isEqualTo("\"\nlead\"");
    }

    @Test
    void guardsControlCharactersAndQuotesLineBreaks() {
        assertThat(CsvWriter.field("\tTab")).isEqualTo("'\tTab");
        assertThat(CsvWriter.field("\rReturn")).isEqualTo("\"'\rReturn\"");
        assertThat(CsvWriter.field("one\ntwo")).isEqualTo("\"one\ntwo\"");
        assertThat(CsvWriter.field("one\rtwo")).isEqualTo("\"one\rtwo\"");
        assertThat(CsvWriter.field("mid\ttab")).isEqualTo("mid\ttab");
    }

    @Test
    void numbersAreNeverGuardedButOtherCellsAre() {
        assertThat(CsvWriter.cell(new BigDecimal("-1.00"))).isEqualTo("-1.00");
        assertThat(CsvWriter.cell(-3)).isEqualTo("-3");
        assertThat(CsvWriter.cell(7L)).isEqualTo("7");
        assertThat(CsvWriter.cell("-3")).isEqualTo("'-3");
        assertThat(CsvWriter.cell(null)).isEmpty();
        assertThat(CsvWriter.cell(LocalDate.of(2026, 11, 2))).isEqualTo("2026-11-02");
        assertThat(CsvWriter.cell(LocalTime.of(9, 5))).isEqualTo("09:05");
        assertThat(CsvWriter.cell(LocalDateTime.of(2026, 11, 2, 0, 15, 59))).isEqualTo("2026-11-02 00:15");
    }
}
