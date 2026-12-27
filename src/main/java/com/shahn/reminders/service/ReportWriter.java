package com.shahn.reminders.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Saves the night report to a text file, such as night-report.txt. */
public final class ReportWriter {

    private ReportWriter() {
    }

    public static void write(NightReport report, Path file) throws IOException {
        Files.writeString(file, report.print() + System.lineSeparator());
    }
}
