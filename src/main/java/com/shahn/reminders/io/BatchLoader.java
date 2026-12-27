package com.shahn.reminders.io;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import com.shahn.reminders.domain.*;
import com.shahn.reminders.repo.*;

/** Loads the batch inputs; malformed bill rows are reported without stopping the batch. */
public final class BatchLoader {
    private BatchLoader() {}

    public record Loaded(Repository<Customer, String> customers,
                         Repository<Payment, String> payments,
                         List<Bill> bills, int linesRead, List<String> rejectedLines) {}

    public static Loaded load(Path data) throws IOException {
        Repository<Customer, String> customers = new InMemoryRepository<>(Customer::customerId);
        Repository<Payment, String> payments = new InMemoryRepository<>(Payment::billId);
        for (var row : CsvFiles.read(data.resolve("customers.csv"))) {
            customers.save(new Customer(row.get(0), row.get(1), row.get(2), Boolean.parseBoolean(row.get(3))));
        }
        for (var row : CsvFiles.read(data.resolve("payments.csv"))) {
            payments.save(new Payment(row.get(0), LocalDate.parse(row.get(1)),
                    Long.parseLong(row.get(2)), row.get(3)));
        }
        var rows = CsvFiles.read(data.resolve("bills.csv"));
        List<Bill> bills = new ArrayList<>();
        List<String> rejected = new ArrayList<>();
        for (var row : rows) {
            try {
                Biller biller = Biller.fromCode(row.get(2)).orElseThrow(() ->
                        new IllegalArgumentException("unknown biller \"" + row.get(2) + "\""));
                long amount = Long.parseLong(row.get(3));
                if (amount <= 0) throw new IllegalArgumentException("amount must be more than 0");
                bills.add(new Bill(row.get(0), row.get(1), biller, amount, LocalDate.parse(row.get(4))));
            } catch (RuntimeException e) {
                rejected.add("bills.csv line " + row.lineNumber() + ": " + e.getMessage());
            }
        }
        return new Loaded(customers, payments, List.copyOf(bills), rows.size(), List.copyOf(rejected));
    }
}
