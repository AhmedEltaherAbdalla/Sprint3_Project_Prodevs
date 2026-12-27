package com.shahn.reminders.service;

import java.time.Clock;
import java.time.LocalDate;

import com.shahn.reminders.domain.Bill;
import com.shahn.reminders.domain.BillOutcome;
import com.shahn.reminders.domain.Customer;
import com.shahn.reminders.domain.Payment;
import com.shahn.reminders.gateway.BillerGateway;
import com.shahn.reminders.notify.Notifier;
import com.shahn.reminders.repo.Repository;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** The nightly batch. TODO Part 2: decide every bill, send the reminders and build the NightReport. */
public class ReminderService {

    private final Repository<Customer, String> customers;
    private final Repository<Payment, String> payments;   // keyed by billId
    private final Clock clock;
    private final Notifier notifier;
    private final BillerGateway gateway;

    public ReminderService(Repository<Customer, String> customers, Repository<Payment, String> payments,
                           Clock clock, Notifier notifier, BillerGateway gateway) {
        this.customers = customers;
        this.payments = payments;
        this.clock = clock;
        this.notifier = notifier;
        this.gateway = gateway;
    }

    /** Tonight's date, from the clock. Never call LocalDate.now() without the clock. */
    public LocalDate runDate() {
        return LocalDate.now(clock);
    }

    /** TODO Part 2: the rules in README.md, "Deciding a bill", in that order. */
    public BillOutcome decide(Bill bill) {
        LocalDate feeDate = bill.dueDate().plusDays(bill.biller().graceDays());
        var payment = payments.findById(bill.billId());
        if (payment.isPresent()) {
            Payment p = payment.get();
            if (!p.paidOn().isAfter(feeDate)) {
                return new BillOutcome.Paid(bill, p.paidOn(), p.channel());
            }
            return new BillOutcome.PaidLate(bill, p.paidOn(), bill.biller().lateFeePiastres());
        }
        var customer = customers.findById(bill.customerId());
        if (customer.isEmpty()) return new BillOutcome.Skipped(bill, "unknown customer");
        if (customer.get().optedOut()) return new BillOutcome.Skipped(bill, "customer opted out");
        if (!customer.get().hasPhone()) return new BillOutcome.Skipped(bill, "no phone");
        LocalDate tonight = runDate();
        if (tonight.isAfter(feeDate)) {
            return new BillOutcome.Overdue(bill, ChronoUnit.DAYS.between(bill.dueDate(), tonight),
                    bill.biller().lateFeePiastres());
        }
        long daysLeft = ChronoUnit.DAYS.between(tonight, feeDate);
        if (daysLeft <= 3) return new BillOutcome.DueSoon(bill, daysLeft, feeDate);
        return new BillOutcome.NotDue(bill);
    }

    /** TODO Part 2: the text for an outcome that needs a reminder (README.md, "Messages"): a switch with patterns, and text blocks. */
    public String message(BillOutcome outcome) {
        return switch (outcome) {
            case BillOutcome.Overdue(var bill, var daysLate, var fee) -> """
                    Shahn: your %s bill %s of %s EGP is %d days late.
                    A late fee of %s EGP applies. Pay in the Shahn app today.""".formatted(
                    bill.biller().displayName(), bill.billId(), NightReport.egp(bill.amountPiastres()),
                    daysLate, NightReport.egp(fee));
            case BillOutcome.DueSoon(var bill, var daysLeft, var feeDate) -> """
                    Shahn: your %s bill %s of %s EGP is due %s.
                    Pay by %s to avoid a %s EGP late fee.""".formatted(
                    bill.biller().displayName(), bill.billId(), NightReport.egp(bill.amountPiastres()),
                    daysLeft == 0 ? "today" : daysLeft == 1 ? "in 1 day" : "in " + daysLeft + " days",
                    feeDate, NightReport.egp(bill.biller().lateFeePiastres()));
            case BillOutcome.Paid p -> "";
            case BillOutcome.PaidLate p -> "";
            case BillOutcome.Skipped p -> "";
            case BillOutcome.NotDue p -> "";
        };
    }

    /**
     * Process bills in input order. Only reminder candidates need a biller check.
     * Checks run concurrently; notification and report aggregation stay on the caller thread.
     */
    public NightReport run(List<Bill> bills, int linesRead, List<String> rejectedLines) {
        List<BillOutcome> outcomes = bills.stream().map(this::decide).toList();
        List<BillOutcome> resolved = new ArrayList<>(outcomes);
        long start = System.nanoTime();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Boolean>> checks = new ArrayList<>();
            List<Integer> indexes = new ArrayList<>();
            for (int i = 0; i < outcomes.size(); i++) {
                BillOutcome outcome = outcomes.get(i);
                if (outcome instanceof BillOutcome.DueSoon || outcome instanceof BillOutcome.Overdue) {
                    indexes.add(i);
                    checks.add(executor.submit(() -> gateway.isStillOpen(outcome.bill().billId())));
                }
            }
            for (int i = 0; i < checks.size(); i++) {
                if (!checks.get(i).get()) {
                    int index = indexes.get(i);
                    resolved.set(index, new BillOutcome.Paid(outcomes.get(index).bill(), runDate(), "BRANCH"));
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Biller checks interrupted", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("Biller check failed", e.getCause());
        }
        Duration elapsed = Duration.ofNanos(System.nanoTime() - start);
        int paid = 0, paidLate = 0, dueSoon = 0, overdue = 0, skipped = 0, notDue = 0, sent = 0;
        long fees = 0;
        for (BillOutcome outcome : resolved) {
            switch (outcome) {
                case BillOutcome.Paid p -> paid++;
                case BillOutcome.PaidLate p -> { paidLate++; fees += p.lateFeePiastres(); }
                case BillOutcome.Skipped p -> skipped++;
                case BillOutcome.NotDue p -> notDue++;
                case BillOutcome.DueSoon p -> {
                    dueSoon++;
                    notifier.send(customers.findById(p.bill().customerId()).orElseThrow().phone(), message(p));
                    sent++;
                }
                case BillOutcome.Overdue p -> {
                    overdue++;
                    fees += p.lateFeePiastres();
                    notifier.send(customers.findById(p.bill().customerId()).orElseThrow().phone(), message(p));
                    sent++;
                }
            }
        }
        return new NightReport(runDate(), linesRead, List.copyOf(rejectedLines), paid, paidLate,
                dueSoon, overdue, skipped, notDue, sent, fees, elapsed);
    }
}
