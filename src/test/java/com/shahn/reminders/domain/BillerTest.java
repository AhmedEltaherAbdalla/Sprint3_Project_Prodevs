package com.shahn.reminders.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BillerTest {
    @Test void fromCodeTrimsAndIgnoresCase() {
        assertEquals(Biller.ELECTRICITY, Biller.fromCode(" electricity ").orElseThrow());
    }

    @Test void fromCodeReturnsEmptyForUnknownCode() {
        assertTrue(Biller.fromCode("ELECTRICTY").isEmpty());
    }

    @Test void fromCodeReturnsEmptyForNullOrBlank() {
        assertTrue(Biller.fromCode(null).isEmpty());
        assertTrue(Biller.fromCode("  ").isEmpty());
    }

    @Test void billerCarriesConfiguredRules() {
        assertAll(
                () -> assertEquals("Electricity", Biller.ELECTRICITY.displayName()),
                () -> assertEquals(3, Biller.ELECTRICITY.graceDays()),
                () -> assertEquals(3_000L, Biller.ELECTRICITY.lateFeePiastres()),
                () -> assertEquals(1_500L, Biller.WATER.lateFeePiastres()),
                () -> assertEquals(2_000L, Biller.GAS.lateFeePiastres()),
                () -> assertEquals(2_500L, Biller.INTERNET.lateFeePiastres()),
                () -> assertEquals(1_000L, Biller.MOBILE.lateFeePiastres())
        );
    }
}
