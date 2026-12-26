package com.shahn.reminders.domain;

import java.time.LocalDate;

/** The mutually exclusive outcomes of processing a bill. */
public sealed interface BillOutcome permits BillOutcome.Paid, BillOutcome.PaidLate,
        BillOutcome.Skipped, BillOutcome.Overdue, BillOutcome.DueSoon, BillOutcome.NotDue {

    Bill bill();

    record Paid(Bill bill, LocalDate paidOn, String channel) implements BillOutcome {
    }

    record PaidLate(Bill bill, LocalDate paidOn, long lateFeePiastres) implements BillOutcome {
    }

    record Skipped(Bill bill, String reason) implements BillOutcome {
    }

    record Overdue(Bill bill, long daysLate, long lateFeePiastres) implements BillOutcome {
    }

    record DueSoon(Bill bill, long daysLeft, LocalDate feeDate) implements BillOutcome {
    }

    record NotDue(Bill bill) implements BillOutcome {
    }
}
