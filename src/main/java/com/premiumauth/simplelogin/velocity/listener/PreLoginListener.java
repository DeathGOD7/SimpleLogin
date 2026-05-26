package com.premiumauth.simplelogin.velocity.listener;

import com.premiumauth.simplelogin.velocity.SimpleLoginVelocity;
import com.premiumauth.simplelogin.velocity.services.VelocityMojangService;
import com.velocitypowered.api.event.EventTask;
import com.velocitypowered.api.event.PostOrder;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.PreLoginEvent;

import java.util.concurrent.TimeUnit;

/**
 * Velocity listener that AUTOMATICALLY decides whether a connection is online or offline.
 *
 * Logic:
 * 1. If the player ALREADY exists in the database with a defined state -> respect that state (consistent UUID).
 * 2. If it is NEW -> automatically consult the Mojang API.
 *    - If Mojang responds with a profile -> it is PREMIUM -> forceOnlineMode.
 *    - If Mojang does not respond -> it is CRACKED -> forceOfflineMode.
 * 3. Save the result to the database for future connections.
 *
 * This logic guarantees:
 * - Stable UUIDs (never change after initial detection).
 * - Automatic detection without manual /premium command.
 * - Compatibility with LuckPerms (consistent UUID).
 *
 * Lógica:
 * 1. Si el jugador YA existe en la BD con estado definido -> respetar ese estado (UUID consistente).
 * 2. Si es NUEVO -> consultar Mojang API automáticamente.
 *    - Si Mojang responde con perfil -> es PREMIUM -> forceOnlineMode.
 *    - Si Mojang no responde -> es CRACKED -> forceOfflineMode.
 * 3. Guardar el resultado en BD para futuras conexiones.
 *
 * Esta lógica garantiza:
 * - UUIDs estables (nunca cambian después de la primera detección).
 * - Detección automática sin /premium manual.
 * - Compatibilidad con LuckPerms (UUID consistente).
 */
public class PreLoginListener {

    private final SimpleLoginVelocity plugin;
    private final VelocityMojangService mojangService;

    public PreLoginListener(SimpleLoginVelocity plugin, VelocityMojangService mojangService) {
        this.plugin = plugin;
        this.mojangService = mojangService;
    }

    @Subscribe(priority = Short.MAX_VALUE)
    public EventTask onPreLogin(PreLoginEvent event) {
        return EventTask.async(() -> {
            String username = event.getUsername();
            String currentIp = event.getConnection().getRemoteAddress().getAddress().getHostAddress();
             plugin.getLogger().debug("[simplelogin] PreLogin: validating identity of '{}' from IP '{}'...", username, currentIp);

            if (plugin.getConnectionRateLimiter().recordAndIsBlocked(
                    currentIp,
                    username,
                    plugin.getConfigManager().getMaxConnectionsPerIp(),
                    plugin.getConfigManager().getConnectionWindowSeconds(),
                    plugin.getConfigManager().getConnectionCooldownSeconds(),
                    plugin.getConfigManager().getMaxNameAttempts())) {
                 event.setResult(PreLoginEvent.PreLoginComponentResult.denied(
                        net.kyori.adventure.text.Component.text("Too many connections. Wait and try again.")
                                .color(net.kyori.adventure.text.format.NamedTextColor.RED)
                ));
                 return;
             }

            try {
                 // Step 1: Query database to see if it already has a defined state
                 var accountOpt = plugin.getDatabaseManager().getAccountData(username)
                        .orTimeout(5, TimeUnit.SECONDS).join();

                if (accountOpt.isPresent()) {
                    var account = accountOpt.get();
                    boolean isPremium = account.isPremium();

                     plugin.getLogger().debug("[simplelogin] '{}' already exists in database. State: {}",
                            username, isPremium ? "PREMIUM" : "CRACKED");

                     // IP-Binding: if the account does not have a registered IP, update now
                     if (!account.hasRegisteredIp()) {
                        plugin.getDatabaseManager().updateRegisteredIp(username, currentIp)
                                .orTimeout(5, TimeUnit.SECONDS).join();
                        plugin.getLogger().debug("[IP-Binding] Account '{}' has no previous IP. IP registered: {}", username, currentIp);
                    }

                    plugin.setPremiumStatus(username, isPremium);

                    if (isPremium) {
                        event.setResult(PreLoginEvent.PreLoginComponentResult.forceOnlineMode());
                    } else {
                        event.setResult(PreLoginEvent.PreLoginComponentResult.forceOfflineMode());
                    }
                    return;
                }

                 // Step 2: NEW player -> automatically consult Mojang API
                 plugin.getLogger().debug("[simplelogin] '{}' is new. Querying Mojang API...", username);

                boolean isPremium = mojangService.isPremium(username)
                        .orTimeout(8, TimeUnit.SECONDS).join();

                 if (isPremium) {
                    plugin.getLogger().debug("[simplelogin] '{}' detected as PREMIUM by Mojang API.", username);

                    // First INSERT the row in database (without password, since it is premium)
                    plugin.getDatabaseManager().registerAccount(username, null, "")
                            .orTimeout(5, TimeUnit.SECONDS).join();

                    // Then mark as premium
                    plugin.getDatabaseManager().setPremiumEnabled(username, true)
                            .orTimeout(5, TimeUnit.SECONDS).join();

                    // IP-Binding: register IP of first login
                    plugin.getDatabaseManager().updateRegisteredIp(username, currentIp)
                            .orTimeout(5, TimeUnit.SECONDS).join();
                    plugin.getLogger().debug("[IP-Binding] New premium player '{}'. IP registered: {}", username, currentIp);

                    plugin.setPremiumStatus(username, true);
                    event.setResult(PreLoginEvent.PreLoginComponentResult.forceOnlineMode());
                } else {
                    plugin.getLogger().debug("[simplelogin] '{}' detected as CRACKED by Mojang API.", username);

                    // Save in database as non-premium (with empty password until registration)
                    plugin.getDatabaseManager().registerAccount(
                                    username, null, ""
                            ).orTimeout(5, TimeUnit.SECONDS).join();

                    // IP-Binding: register IP of first login
                    plugin.getDatabaseManager().updateRegisteredIp(username, currentIp)
                            .orTimeout(5, TimeUnit.SECONDS).join();
                    plugin.getLogger().debug("[IP-Binding] New cracked player '{}'. IP registered: {}", username, currentIp);

                    plugin.setPremiumStatus(username, false);
                    event.setResult(PreLoginEvent.PreLoginComponentResult.forceOfflineMode());
                }

             } catch (Exception e) {
                plugin.getLogger().error("[simplelogin] Error detecting state of '{}'. Connection denied for security.", username, e);
                event.setResult(PreLoginEvent.PreLoginComponentResult.denied(
                        net.kyori.adventure.text.Component.text("Authentication error. Try again later.")
                                .color(net.kyori.adventure.text.format.NamedTextColor.RED)
                ));
            }
        });
    }
}
