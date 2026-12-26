package com.shahn.reminders.gateway;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.shahn.reminders.domain.Bill;
import com.shahn.reminders.domain.BillOutcome;
import com.shahn.reminders.domain.Biller;

class ParallelBillerCheckerTest {

    private static final LocalDate RUN_DATE = LocalDate.of(2026, 12, 20);

    private static Bill bill(String id) {
        return new Bill(id, "C-01", Biller.ELECTRICITY, 10000, RUN_DATE);
    }

    @Test
    void nineSlowChecksRunInParallelUnderOneSecond() {
        List<BillOutcome> inputs = new ArrayList<>();
        for (int i = 1; i <= 9; i++) {
            inputs.add(new BillOutcome.DueSoon(bill("B-" + i), 1, RUN_DATE.plusDays(1)));
        }

        AtomicInteger calls = new AtomicInteger();
        BillerGateway slowGateway = billId -> {
            calls.incrementAndGet();
            sleepMillis(200);
            return true;
        };

        var result = ParallelBillerChecker.checkOpenBills(inputs, slowGateway, RUN_DATE);

        assertEquals(9, calls.get());
        assertEquals(9, result.outcomes().size());
        assertTrue(result.elapsed().toMillis() < 1000,
                "Expected parallel checks < 1000 ms, took " + result.elapsed().toMillis() + " ms");
    }

    @Test
    void resultsKeepOriginalBillOrderEvenWhenEarlierCallsAreSlower() {
        List<BillOutcome> inputs = List.of(
                new BillOutcome.DueSoon(bill("B-1"), 0, RUN_DATE),
                new BillOutcome.Overdue(bill("B-2"), 2, 3000),
                new BillOutcome.Overdue(bill("B-3"), 5, 3000),
                new BillOutcome.DueSoon(bill("B-4"), 1, RUN_DATE.plusDays(1))
        );

        Map<String, Integer> delays = Map.of("B-1", 160, "B-2", 10, "B-3", 80, "B-4", 0);
        Map<String, Boolean> openStatus = Map.of("B-1", true, "B-2", false, "B-3", true, "B-4", false);

        BillerGateway variableGateway = billId -> {
            sleepMillis(delays.get(billId));
            return openStatus.get(billId);
        };

        var result = ParallelBillerChecker.checkOpenBills(inputs, variableGateway, RUN_DATE);

        List<String> outputIds = result.outcomes().stream()
                .map(o -> o.bill().billId())
                .toList();
        assertEquals(List.of("B-1", "B-2", "B-3", "B-4"), outputIds);

        assertInstanceOf(BillOutcome.DueSoon.class, result.outcomes().get(0));
        assertInstanceOf(BillOutcome.Paid.class, result.outcomes().get(1));
        assertInstanceOf(BillOutcome.Overdue.class, result.outcomes().get(2));
        assertInstanceOf(BillOutcome.Paid.class, result.outcomes().get(3));
    }

    @Test
    void closedBillsBecomePaidWithChannelBranchAndDate() {
        Bill dueSoonBill = bill("B-1014");
        Bill overdueBill = bill("B-1015");
        List<BillOutcome> inputs = List.of(
                new BillOutcome.DueSoon(dueSoonBill, 1, RUN_DATE.plusDays(1)),
                new BillOutcome.Overdue(overdueBill, 4, 3000)
        );

        var result = ParallelBillerChecker.checkOpenBills(inputs, billId -> false, RUN_DATE);

        for (BillOutcome outcome : result.outcomes()) {
            var paid = assertInstanceOf(BillOutcome.Paid.class, outcome);
            assertEquals("BRANCH", paid.channel());
            assertEquals(RUN_DATE, paid.paidOn());
        }
    }

    @Test
    void nonReminderOutcomesAreNotCheckedAtGateway() {
        List<BillOutcome> inputs = List.of(
                new BillOutcome.Paid(bill("B-1"), RUN_DATE.minusDays(1), "APP"),
                new BillOutcome.PaidLate(bill("B-2"), RUN_DATE, 3000),
                new BillOutcome.Skipped(bill("B-3"), "opted out"),
                new BillOutcome.NotDue(bill("B-4"))
        );

        AtomicInteger calls = new AtomicInteger();
        var result = ParallelBillerChecker.checkOpenBills(inputs, billId -> {
            calls.incrementAndGet();
            return true;
        }, RUN_DATE);

        assertEquals(0, calls.get());
        assertEquals(inputs, result.outcomes());
    }

    private static void sleepMillis(long millis) {
        if (millis <= 0) {
            return;
        }
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
