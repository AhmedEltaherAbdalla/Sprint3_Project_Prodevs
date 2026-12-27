package com.shahn.reminders.service;

import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import com.shahn.reminders.App;
import com.shahn.reminders.gateway.FakeBillerGateway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.shahn.reminders.domain.Bill;
import com.shahn.reminders.domain.BillOutcome;
import com.shahn.reminders.domain.Biller;
import com.shahn.reminders.domain.Customer;
import com.shahn.reminders.domain.Payment;
import com.shahn.reminders.notify.Notifier;
import com.shahn.reminders.repo.InMemoryRepository;
import com.shahn.reminders.repo.Repository;
import java.nio.file.Files;
import org.junit.jupiter.api.io.TempDir;
import com.shahn.reminders.io.BatchLoader;
import static org.junit.jupiter.api.Assertions.*;

/*
 * TODO Part 3: at least 10 tests, each with a fixed Clock (Clock.fixed(...)) and a Notifier lambda that records
 * the messages in a list instead of printing them. README.md, "Tests", lists the cases every team must cover.
 */
class ReminderServiceTest {
    private static final ZoneId CAIRO = ZoneId.of("Africa/Cairo");
    private static final LocalDate TONIGHT = LocalDate.of(2026, 12, 20);

    private final Clock clock = Clock.fixed(TONIGHT.atStartOfDay(CAIRO).toInstant(), CAIRO);
    private final List<String> sent = new ArrayList<>();
    private final Notifier notifier = (phone, text) -> sent.add(text);

    private final Repository<Customer, String> customers = new InMemoryRepository<>(Customer::customerId);
    private final Repository<Payment, String> payments = new InMemoryRepository<>(Payment::billId);
    private ReminderService service;

    @BeforeEach
    void setUp() {
        customers.save(new Customer("C-01", "Active", "01000000101", false));
        customers.save(new Customer("C-04", "Opted out", "01000000104", true));
        customers.save(new Customer("C-05", "No phone", "", false));
        service = new ReminderService(customers, payments, clock, notifier, billId -> true);
    }

    private static Bill bill(String customerId, Biller biller, LocalDate dueDate) {
        return new Bill("B-1", customerId, biller, 41500, dueDate);
    }

    private void pay(LocalDate paidOn) {
        payments.save(new Payment("B-1", paidOn, 41500, "APP"));
    }

    private static LocalDate dec(int day) {
        return LocalDate.of(2026, 12, day);
    }

    @Test
    void paidBeforeTheFeeDateIsPaid() {
        pay(dec(14));

        var outcome = service.decide(bill("C-01", Biller.WATER, dec(10)));

        assertInstanceOf(BillOutcome.Paid.class, outcome);
    }

    @Test
    void paidAfterTheFeeDateIsPaidLateWithTheFee() {
        pay(dec(16));

        var outcome = service.decide(bill("C-01", Biller.ELECTRICITY, dec(11)));

        var late = assertInstanceOf(BillOutcome.PaidLate.class, outcome);
        assertEquals(3000, late.lateFeePiastres());
    }

    @Test
    void unknownOptedOutOrPhonelessCustomerIsSkipped() {
        for (String customerId : List.of("C-99", "C-04", "C-05")) {
            var outcome = service.decide(bill(customerId, Biller.ELECTRICITY, dec(12)));

            assertInstanceOf(BillOutcome.Skipped.class, outcome, customerId);
        }
    }

    @Test
    void unpaidAfterTheFeeDateIsOverdue() {
        var outcome = service.decide(bill("C-01", Biller.ELECTRICITY, dec(15)));

        var overdue = assertInstanceOf(BillOutcome.Overdue.class, outcome);
        assertEquals(5, overdue.daysLate());
        assertEquals(3000, overdue.lateFeePiastres());
    }

    @Test
    void feeDateTomorrowIsDueSoon() {
        var outcome = service.decide(bill("C-01", Biller.INTERNET, dec(21)));

        var soon = assertInstanceOf(BillOutcome.DueSoon.class, outcome);
        assertEquals(1, soon.daysLeft());
    }

    @Test
    void feeDateFarAwayIsNotDue() {
        var outcome = service.decide(bill("C-01", Biller.WATER, dec(28)));

        assertInstanceOf(BillOutcome.NotDue.class, outcome);
    }

    @Test
    void paymentIsCheckedBeforeOptOut() {
        pay(dec(19));

        var outcome = service.decide(bill("C-04", Biller.INTERNET, dec(19)));

        assertInstanceOf(BillOutcome.Paid.class, outcome);
    }

    @Test
    void paidExactlyOnTheFeeDateIsPaid() {
        pay(dec(18));

        var outcome = service.decide(bill("C-01", Biller.ELECTRICITY, dec(15)));

        assertInstanceOf(BillOutcome.Paid.class, outcome);
    }

    @Test
    void feeDateTonightIsDueSoonWithZeroDays() {
        var outcome = service.decide(bill("C-01", Biller.INTERNET, dec(20)));

        var soon = assertInstanceOf(BillOutcome.DueSoon.class, outcome);
        assertEquals(0, soon.daysLeft());
    }

    @Test
    void threeDaysLeftIsDueSoonButFourIsNotDue() {
        var three = service.decide(bill("C-01", Biller.INTERNET, dec(23)));
        var four = service.decide(bill("C-01", Biller.INTERNET, dec(24)));

        assertInstanceOf(BillOutcome.DueSoon.class, three);
        assertInstanceOf(BillOutcome.NotDue.class, four);
    }

    @Test
    void overdueMessageIsExact() {
        var outcome = service.decide(new Bill("B-1001", "C-01", Biller.ELECTRICITY, 41500, dec(15)));

        notifier.send("01000000101", service.message(outcome));

        assertEquals(List.of("""
                Shahn: your Electricity bill B-1001 of 415.00 EGP is 5 days late.
                A late fee of 30.00 EGP applies. Pay in the Shahn app today."""), sent);
    }

    @Test
    void dueTodayMessageIsExact() {
        var outcome = service.decide(new Bill("B-1009", "C-01", Biller.INTERNET, 30000, dec(20)));

        notifier.send("01000000101", service.message(outcome));

        assertEquals(List.of("""
                Shahn: your Internet bill B-1009 of 300.00 EGP is due today.
                Pay by 2026-12-20 to avoid a 25.00 EGP late fee."""), sent);
    }

    @Test
    void brokenLinesAreRejectedAndTheBatchGoesOn() throws Exception {
        NightReport report = App.run(Path.of("data"), clock, notifier, billId -> true);

        assertEquals(List.of(
                "bills.csv line 14: unknown biller \"ELECTRICTY\"",
                "bills.csv line 23: amount must be more than 0"), report.rejectedLines());
        
        assertEquals(26, report.linesRead());
    }

    @Test
    void fullNightReportForTheRealData() throws Exception {
        var gateway = new FakeBillerGateway(Path.of("data", "biller_open.csv"));

        NightReport report = App.run(Path.of("data"), clock, notifier, gateway);

        String firstFourLines = String.join("\n", report.print().lines().limit(4).toList());
        assertEquals("""
                Shahn night report · 2026-12-20
                Lines read: 26 · Rejected lines: 2
                Paid 7 · Paid late 3 · Due soon 4 · Overdue 3 · Skipped 3 · Not due 4
                Reminders sent: 7 · Late fees: 125.00 EGP""", firstFourLines);
        
        assertEquals(9, gateway.calls());
        assertEquals(7, sent.size());
        assertTrue(report.billerCheckTime().toMillis() < 1000);
    }
     @Test
    void loaderContinuesAfterInvalidRows(@TempDir Path data) throws Exception {
        Files.writeString(data.resolve("customers.csv"), "id,name,phone,optedOut\nC1,A,010,false\n");
        Files.writeString(data.resolve("payments.csv"), "billId,paidOn,amountPiastres,channel\n");
        Files.writeString(data.resolve("bills.csv"), """
                billId,customerId,biller,amountPiastres,dueDate
                B1,C1,ELECTRICTY,100,2026-12-20
                B2,C1,WATER,0,2026-12-20
                B3,C1, electricity ,100,2026-12-20
                """);
        var loaded = BatchLoader.load(data);
        assertEquals(3, loaded.linesRead());
        assertEquals(List.of("bills.csv line 2: unknown biller \"ELECTRICTY\"",
                "bills.csv line 3: amount must be more than 0"), loaded.rejectedLines());
        assertEquals(1, loaded.bills().size());
        assertEquals(Biller.ELECTRICITY, loaded.bills().getFirst().biller());
    }
    @Test
    void closedReminderBecomesPaidWithoutSending() {
        var customers = new InMemoryRepository<Customer, String>(Customer::customerId);
        customers.save(new Customer("C", "Customer", "010", false));
        var payments = new InMemoryRepository<Payment, String>(Payment::billId);
        List<String> sent = new ArrayList<>();
        var service = new ReminderService(customers, payments, clock,
                (phone, text) -> sent.add(text), id -> false);
        var bill = new Bill("B", "C", Biller.INTERNET, 100, TONIGHT);
        var report = service.run(List.of(bill), 1, List.of());
        assertEquals(1, report.paid());
        assertEquals(0, report.dueSoon());
        assertEquals(0, report.remindersSent());
        assertTrue(sent.isEmpty());
    }

    @Test
    void skippedReasonsAreSpecific() {
        var customers = new InMemoryRepository<Customer, String>(Customer::customerId);
        customers.save(new Customer("out", "Out", "010", true));
        customers.save(new Customer("none", "None", "", false));
        var payments = new InMemoryRepository<Payment, String>(Payment::billId);
        var service = new ReminderService(customers, payments, clock, (p, t) -> {}, id -> true);
        for (var entry : List.of(java.util.Map.entry("missing", "unknown customer"),
                java.util.Map.entry("out", "customer opted out"), java.util.Map.entry("none", "no phone"))) {
            var bill = new Bill("B", entry.getKey(), Biller.MOBILE, 100, TONIGHT);
            var skipped = assertInstanceOf(BillOutcome.Skipped.class, service.decide(bill));
            assertEquals(entry.getValue(), skipped.reason());
        }
    }
}

