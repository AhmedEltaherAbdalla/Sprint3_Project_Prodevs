package com.shahn.reminders.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReportWriterTest {

    @TempDir
    Path folder;

    @Test
    void savesTheReportAsPrinted() throws IOException {
        var report = new NightReport(LocalDate.of(2026, 12, 20), 26, List.of("one", "two"),
                7, 3, 4, 3, 3, 4, 7, 12500, Duration.ofMillis(210));

        Path file = folder.resolve("night-report.txt");

        ReportWriter.write(report, file);

        assertEquals(report.print().lines().toList(), Files.readAllLines(file));
    }
}
