package com.premiumauth.simplelogin.models;

import com.premiumauth.simplelogin.testutil.TestCheckLogger;
import org.junit.jupiter.api.Test;

import java.util.UUID;

class AccountSessionValidationTest {

    @Test
    void premiumSessionIsValidOnlyWhenPremiumUuidMatchesAndSessionIsActive() {
        System.out.println("Running: premiumSessionIsValidOnlyWhenPremiumUuidMatchesAndSessionIsActive");
        UUID premiumUuid = UUID.randomUUID();
        UUID crackedUuid = UUID.randomUUID();
        Account account = new Account(
                1,
                "Player",
                premiumUuid,
                UUID.randomUUID(),
                true,
                true,
                false,
                0L,
                0L,
                "hash",
                "1.2.3.4",
                "token",
                System.currentTimeMillis() + 60_000L
        );

        TestCheckLogger.checkTrue("premium session is premium", account.hasValidPremiumSession(premiumUuid));
        TestCheckLogger.checkTrue("premium session is valid overall", account.hasValidSession(premiumUuid, "8.8.8.8"));
        TestCheckLogger.checkFalse("premium session rejects cracked uuid", account.hasValidSession(crackedUuid, "8.8.8.8"));
        TestCheckLogger.checkFalse("premium session wrong uuid", account.hasValidPremiumSession(UUID.randomUUID()));
    }

    @Test
    void crackedSessionRequiresOfflineUuidMatchIpMatchAndActiveSession() {
        System.out.println("Running: crackedSessionRequiresOfflineUuidMatchIpMatchAndActiveSession");
        UUID offlineUuid = UUID.randomUUID();
        Account account = new Account(
                1,
                "Player",
                null,
                offlineUuid,
                false,
                false,
                false,
                0L,
                0L,
                "hash",
                "5.6.7.8",
                "token",
                System.currentTimeMillis() + 60_000L
        );

        TestCheckLogger.checkTrue("cracked session is cracked", account.hasValidCrackedSession(offlineUuid, "5.6.7.8"));
        TestCheckLogger.checkTrue("cracked session is valid overall", account.hasValidSession(offlineUuid, "5.6.7.8"));
        TestCheckLogger.checkFalse("cracked session wrong ip", account.hasValidCrackedSession(offlineUuid, "1.1.1.1"));
        TestCheckLogger.checkFalse("cracked session wrong uuid", account.hasValidCrackedSession(UUID.randomUUID(), "5.6.7.8"));
    }

    @Test
    void expiredSessionIsInvalidForBothModes() {
        System.out.println("Running: expiredSessionIsInvalidForBothModes");
        UUID premiumUuid = UUID.randomUUID();
        UUID offlineUuid = UUID.randomUUID();
        Account premium = new Account(
                1,
                "Player",
                premiumUuid,
                offlineUuid,
                true,
                true,
                false,
                0L,
                0L,
                "hash",
                "1.2.3.4",
                "token",
                System.currentTimeMillis() - 1_000L
        );
        Account cracked = new Account(
                2,
                "Player2",
                null,
                offlineUuid,
                false,
                false,
                false,
                0L,
                0L,
                "hash",
                "5.6.7.8",
                "token",
                System.currentTimeMillis() - 1_000L
        );

        TestCheckLogger.checkFalse("expired premium session", premium.hasValidPremiumSession(premiumUuid));
        TestCheckLogger.checkFalse("expired cracked session", cracked.hasValidCrackedSession(offlineUuid, "5.6.7.8"));
    }
}

