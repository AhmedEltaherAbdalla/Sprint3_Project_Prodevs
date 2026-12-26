package com.shahn.reminders.domain;

import org.junit.jupiter.api.Test;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class BillTest {
    private static Bill validBill() {
        return new Bill("B-1", "C-1", Biller.ELECTRICITY, 10_000L, LocalDate.of(2026, 12, 20));
    }

    @Test void acceptsValidBill() {
        assertEquals("B-1", validBill().billId());
    }

    @Test void rejectsNegativeAmount() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> new Bill("B-1", "C-1", Biller.GAS, -5_000L, LocalDate.now()));
        assertTrue(ex.getMessage().contains("amountPiastres"));
    }

    @Test void rejectsZeroAmount() {
        assertThrows(IllegalArgumentException.class,
                () -> new Bill("B-1", "C-1", Biller.GAS, 0L, LocalDate.now()));
    }

    @Test void rejectsMissingRequiredValues() {
        LocalDate date = LocalDate.of(2026, 12, 20);
        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> new Bill(" ", "C-1", Biller.GAS, 1, date)),
                () -> assertThrows(IllegalArgumentException.class, () -> new Bill("B-1", " ", Biller.GAS, 1, date)),
                () -> assertThrows(IllegalArgumentException.class, () -> new Bill("B-1", "C-1", null, 1, date)),
                () -> assertThrows(IllegalArgumentException.class, () -> new Bill("B-1", "C-1", Biller.GAS, 1, null))
        );
    }
}
