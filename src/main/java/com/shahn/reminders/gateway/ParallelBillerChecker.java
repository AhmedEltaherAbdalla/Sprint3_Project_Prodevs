package com.shahn.reminders.gateway;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.shahn.reminders.domain.BillOutcome;

/**
 * Checks in parallel (using Java 21 virtual threads) whether DueSoon and Overdue bills
 * are still open at the biller before reminders are sent.
 */
public final class ParallelBillerChecker {

    public record Result(List<BillOutcome> outcomes, Duration elapsed) {
    }

    private ParallelBillerChecker() {
    }

    /**
     * Checks every DueSoon and Overdue bill against {@code gateway} concurrently while
     * preserving the input order. Any bill that is no longer open becomes {@code Paid}
     * with channel {@code "BRANCH"} on {@code runDate}.
     */
    public static Result checkOpenBills(List<BillOutcome> outcomes, BillerGateway gateway, LocalDate runDate) {
        Objects.requireNonNull(outcomes, "outcomes");
        Objects.requireNonNull(gateway, "gateway");
        Objects.requireNonNull(runDate, "runDate");

        long startNanos = System.nanoTime();
        List<Future<Boolean>> futures = new ArrayList<>(outcomes.size());

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (BillOutcome outcome : outcomes) {
                if (needsBillerCheck(outcome)) {
                    String billId = outcome.bill().billId();
                    futures.add(executor.submit(() -> gateway.isStillOpen(billId)));
                } else {
                    futures.add(null);
                }
            }

            List<BillOutcome> updated = new ArrayList<>(outcomes.size());
            for (int i = 0; i < outcomes.size(); i++) {
                BillOutcome outcome = outcomes.get(i);
                Future<Boolean> future = futures.get(i);
                if (future == null) {
                    updated.add(outcome);
                } else {
                    boolean stillOpen = await(future);
                    updated.add(stillOpen ? outcome : new BillOutcome.Paid(outcome.bill(), runDate, "BRANCH"));
                }
            }

            Duration elapsed = Duration.ofNanos(System.nanoTime() - startNanos);
            return new Result(List.copyOf(updated), elapsed);
        }
    }

    private static boolean needsBillerCheck(BillOutcome outcome) {
        return switch (outcome) {
            case BillOutcome.DueSoon d -> true;
            case BillOutcome.Overdue o -> true;
            case BillOutcome.Paid p -> false;
            case BillOutcome.PaidLate pl -> false;
            case BillOutcome.Skipped s -> false;
            case BillOutcome.NotDue nd -> false;
        };
    }

    private static boolean await(Future<Boolean> future) {
        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while checking biller status", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("Biller check failed", e.getCause());
        }
    }
}
