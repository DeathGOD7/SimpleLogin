package com.premiumauth.simplelogin.listeners;

import com.premiumauth.simplelogin.SimpleLoginPlugin;
import com.premiumauth.simplelogin.database.DatabaseManager;
import com.premiumauth.simplelogin.models.Account;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.util.Optional;
import java.util.UUID;

/**
 * Listener that completes the Premium Verification Handshake.
 * <p>Step 3 of the handshake:</p>
 * <ul>
 *   <li>Velocity already forced online-mode (Step 2) if is_verification_pending=1.</li>
 *   <li>If the player enters with the real premium UUID forwarded by Velocity,
 *       it confirms is_premium=1, premium_enabled=1 and clears pending.</li>
 *   <li>If it enters with offline UUID, the verification fails and pending is cleared.</li>
 * </ul>
 *
 * Listener que completa el Handshake de Verificación Premium.
 * <p>Paso 3 del handshake:</p>
 * <ul>
 *   <li>Velocity ya forzó online-mode (Paso 2) si is_verification_pending=1.</li>
 *   <li>Si el jugador entra con el UUID premium real forwardado por Velocity,
 *       se confirma is_premium=1, premium_enabled=1 y se limpia pending.</li>
 *   <li>Si entra con UUID offline, la prueba falla y se limpia pending.</li>
 * </ul>
 */
public class PremiumVerificationListener implements Listener {

    private final SimpleLoginPlugin plugin;
    private final DatabaseManager databaseManager;

    public PremiumVerificationListener(SimpleLoginPlugin plugin) {
        this.plugin = plugin;
        this.databaseManager = plugin.getDatabaseManager();
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        String username = player.getName();

         plugin.getLogger().info("[simplelogin-Paper] Evaluating PlayerJoinEvent for: " + username);

        databaseManager.getAccount(username).thenAccept(optAccount -> {
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (optAccount.isEmpty()) {
                    plugin.getLogger().info("[simplelogin-Paper] No account in database for: " + username);
                    return;
                }

                Account account = optAccount.get();

                boolean isPremium = account.isPremium();
                boolean isVerificationPending = account.isVerificationPending();
                boolean isPremiumEnabled = account.isPremiumEnabled();
				UUID premiumUUID = account.getPremiumUuid();

                 if (isVerificationPending) {
                    plugin.getLogger().info("[simplelogin-Paper] Pending verification detected for " + username + "!");

                    if (premiumUUID == null) {
                        plugin.getLogger().warning("[simplelogin-Paper] Inconsistent state (Premium UUID null) for: " + username);
                        isPremium = false;
                        isPremiumEnabled = false;
                    } else {
                        if (player.getUniqueId().equals(premiumUUID)) {
                            isPremiumEnabled = true;
                            // Verification Success - PREMIUM
                            plugin.getLogger().info("[simplelogin-Paper] UUID matches (" + player.getUniqueId() + "). Completing premium verification for: " + username);
                        } else {
                            isPremiumEnabled = false;
                            // Verification Fail - CRACKED
                            plugin.getLogger().info("[simplelogin-Paper] UUID does not match for " + username + " (Online: " + player.getUniqueId() + ", Database: " + account.getPremiumUuid() + "). Clearing pending.");
                        }
                    }

                    isVerificationPending = false;

                    account.setVerificationPending(isVerificationPending);
                    account.setPremium(isPremium);
                    account.setPremiumEnabled(isPremiumEnabled);

                    databaseManager.updateAccount(account);
                }

                if (isPremium && player.getUniqueId().equals(premiumUUID)) {
                    account.setPremiumEnabled(true);

                    databaseManager.updateAccount(account).thenRun(() ->
                            plugin.getServer().getScheduler().runTask(plugin, () -> {
                                    plugin.getSessionManager().createSession(username, player.getUniqueId(), true);
                                    player.sendMessage(plugin.getMessageManager().getMessage("premium.auto_login"));
                            })
                    ).exceptionally(ex -> {
                        plugin.getLogger().severe("Error confirming premium verification for " + username + ": " + ex.getMessage());
                        return null;
                    });
                } else {
                    account.setPremiumEnabled(false);
                    databaseManager.updateAccount(account).thenRun(() ->
                            plugin.getServer().getScheduler().runTask(plugin, () -> {
                                    plugin.getSessionManager().createSession(username, player.getUniqueId(), false);
                                    player.sendMessage(plugin.getMessageManager().getMessage("premium.failed"));
                                    player.sendMessage(plugin.getMessageManager().getMessage("auth.must_login"));
                            })
                    ).exceptionally(ex -> {
                        plugin.getLogger().severe("Error clearing pending verification for " + username + ": " + ex.getMessage());
                        return null;
                    });
                }
            });
        }).exceptionally(ex -> {
            plugin.getLogger().severe("[simplelogin-Paper] Error retrieving account data for " + username + ": " + ex.getMessage());
            return null;
        });
    }
}
