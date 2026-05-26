package com.premiumauth.simplelogin.testutil;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public final class TestCheckLogger {

    private TestCheckLogger() {
    }

    public static void checkTrue(String label, boolean condition) {
        log(label, condition, true);
        assertTrue(condition, label);
    }

    public static void checkFalse(String label, boolean condition) {
        log(label, condition, false);
        assertFalse(condition, label);
    }

    private static void log(String label, boolean condition, boolean expectedTrue) {
        boolean passed = condition == expectedTrue;
        System.out.println("[CHECK] " + label + " -> " + (passed ? "passed" : "failed")
                + " (value=" + condition + ", expected=" + expectedTrue + ")");
    }
}

