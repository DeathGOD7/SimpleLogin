package com.premiumauth.simplelogin.velocity.database;

import com.premiumauth.simplelogin.testutil.TestCheckLogger;
import org.junit.jupiter.api.Test;

import java.util.UUID;

class AccountDataSessionValidationTest {

    @Test
    void premiumSessionIsValidOnlyWhenPremiumUuidMatchesAndSessionIsActive() {
        System.out.println("Running: velocity.premiumSessionIsValidOnlyWhenPremiumUuidMatchesAndSessionIsActive");
        UUID premiumUuid = UUID.randomUUID();
        UUID crackedUuid = UUID.randomUUID();
        AccountData account = new AccountData(
                1,
                "Player",
                premiumUuid,
                UUID.randomUUID(),
                true,
                true,
                false,
                "hash",
                "1.2.3.4",
                "1.2.3.4",
                System.currentTimeMillis() + 60_000L
        );

        TestCheckLogger.checkTrue("velocity premium session is premium", account.hasValidPremiumSession(premiumUuid));
        TestCheckLogger.checkTrue("velocity premium session is valid overall", account.hasValidSession(premiumUuid, "8.8.8.8"));
        TestCheckLogger.checkFalse("velocity premium session rejects cracked uuid", account.hasValidSession(crackedUuid, "8.8.8.8"));
        TestCheckLogger.checkFalse("velocity premium session wrong uuid", account.hasValidPremiumSession(UUID.randomUUID()));
    }

    @Test
    void crackedSessionRequiresOfflineUuidMatchIpMatchAndActiveSession() {
        System.out.println("Running: velocity.crackedSessionRequiresOfflineUuidMatchIpMatchAndActiveSession");
        UUID offlineUuid = UUID.randomUUID();
        AccountData account = new AccountData(
                1,
                "Player",
                null,
                offlineUuid,
                false,
                false,
                false,
                "hash",
                "5.6.7.8",
                "5.6.7.8",
                System.currentTimeMillis() + 60_000L
        );

        TestCheckLogger.checkTrue("velocity cracked session is cracked", account.hasValidCrackedSession(offlineUuid, "5.6.7.8"));
        TestCheckLogger.checkTrue("velocity cracked session is valid overall", account.hasValidSession(offlineUuid, "5.6.7.8"));
        TestCheckLogger.checkFalse("velocity cracked session wrong ip", account.hasValidCrackedSession(offlineUuid, "1.1.1.1"));
        TestCheckLogger.checkFalse("velocity cracked session wrong uuid", account.hasValidCrackedSession(UUID.randomUUID(), "5.6.7.8"));
    }

    @Test
    void expiredSessionIsInvalidForBothModes() {
        System.out.println("Running: velocity.expiredSessionIsInvalidForBothModes");
        UUID premiumUuid = UUID.randomUUID();
        UUID offlineUuid = UUID.randomUUID();
        AccountData premium = new AccountData(
                1,
                "Player",
                premiumUuid,
                offlineUuid,
                true,
                true,
                false,
                "hash",
                "1.2.3.4",
                "1.2.3.4",
                System.currentTimeMillis() - 1_000L
        );
        AccountData cracked = new AccountData(
                2,
                "Player2",
                null,
                offlineUuid,
                false,
                false,
                false,
                "hash",
                "5.6.7.8",
                "5.6.7.8",
                System.currentTimeMillis() - 1_000L
        );

        TestCheckLogger.checkFalse("velocity expired premium session", premium.hasValidPremiumSession(premiumUuid));
        TestCheckLogger.checkFalse("velocity expired cracked session", cracked.hasValidCrackedSession(offlineUuid, "5.6.7.8"));
    }
}

