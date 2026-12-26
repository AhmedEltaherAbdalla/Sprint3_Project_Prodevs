package com.shahn.reminders.domain;

import java.util.Optional;

/** The billers Shahn collects for. Money is stored in piastres. */
public enum Biller {
    ELECTRICITY("Electricity", 3, 3_000L),
    WATER("Water", 5, 1_500L),
    GAS("Gas", 3, 2_000L),
    INTERNET("Internet", 0, 2_500L),
    MOBILE("Mobile", 0, 1_000L);

    private final String displayName;
    private final int graceDays;
    private final long lateFeePiastres;

    Biller(String displayName, int graceDays, long lateFeePiastres) {
        this.displayName = displayName;
        this.graceDays = graceDays;
        this.lateFeePiastres = lateFeePiastres;
    }

    public String displayName() {
        return displayName;
    }

    public int graceDays() {
        return graceDays;
    }

    public long lateFeePiastres() {
        return lateFeePiastres;
    }

    /** Trims whitespace and ignores case. Unknown or null codes return Optional.empty(). */
    public static Optional<Biller> fromCode(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        String normalized = code.trim();
        for (Biller biller : values()) {
            if (biller.name().equalsIgnoreCase(normalized)) {
                return Optional.of(biller);
            }
        }
        return Optional.empty();
    }
}
