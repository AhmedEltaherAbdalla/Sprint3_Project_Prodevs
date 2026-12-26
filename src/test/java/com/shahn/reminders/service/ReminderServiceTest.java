package com.shahn.reminders.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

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
    
}
