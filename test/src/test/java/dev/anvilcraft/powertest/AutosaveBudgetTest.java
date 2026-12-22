package dev.anvilcraft.powertest;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AutosaveBudgetTest {
    @Test
    void onlyBorrowUnusedTimeFromOneNormalTick() {
        assertEquals(0, AutosaveBudget.available(-1));
        assertEquals(0, AutosaveBudget.available(1_000_000));
        assertEquals(0, AutosaveBudget.available(50_000_001));
        assertEquals(44_000_000, AutosaveBudget.available(50_000_000));
        assertEquals(37_000_000, AutosaveBudget.available(38_000_000));
        for (long remaining = 1_000_000; remaining <= 50_000_000; remaining += 100_000) {
            long lead = AutosaveBudget.available(remaining);
            assertTrue(lead >= 0 && lead <= 44_000_000 && remaining - lead >= 1_000_000);
        }
    }
}
