package com.premiumauth.simplelogin.listeners;

import com.premiumauth.simplelogin.SimpleLoginPlugin;
import com.premiumauth.simplelogin.auth.PlayerSession;
import com.premiumauth.simplelogin.auth.SessionManager;
import com.premiumauth.simplelogin.database.DatabaseManager;
import com.premiumauth.simplelogin.models.Account;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.player.*;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.entity.Projectile;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;

import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Listener de autenticacion para Paper.
 *
 * <p>Responsabilidades:</p>
 * <ul>
 *   <li>Crear cuenta en BD si es primera vez.</li>
 *   <li>Auto-login para jugadores premium (Velocity ya valido la sesion).</li>
 *   <li>Congelar a jugadores cracked hasta que usen /login o /register.</li>
 * </ul>
 */
public class AuthListener implements Listener {

    private static final Set<String> ALLOWED_COMMANDS = Set.of(
            "/login", "/log", "/l",
            "/register", "/reg", "/r"
    );

    private final SimpleLoginPlugin plugin;
    private final SessionManager sessionManager;
    private final DatabaseManager databaseManager;

    public AuthListener(SimpleLoginPlugin plugin, SessionManager sessionManager) {
        this.plugin = plugin;
        this.sessionManager = sessionManager;
        this.databaseManager = plugin.getDatabaseManager();
    }

    /* ================================================================
       PRE-LOGIN: Crear cuenta si no existe
       ================================================================ */

    @EventHandler(priority = EventPriority.HIGH)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        String username = event.getName();
        UUID incomingUuid = event.getUniqueId();

        Optional<Account> optAccount;
        try {
            optAccount = databaseManager.getAccount(username).join();
        } catch (Exception e) {
            plugin.getLogger().severe("Database error while validating pre-login for " + username);
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER,
                    plugin.getMessageManager().getMessage("general.error"));
            return;
        }

        if (optAccount.isEmpty()) {
            try {
                databaseManager.createAccount(username, incomingUuid).join();
                plugin.getLogger().info("Created new account for: " + username);
            } catch (Exception e) {
                plugin.getLogger().severe("Error creating account for " + username);
                event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER,
                        plugin.getMessageManager().getMessage("general.error"));
            }
        }

        // No creamos sesion aqui; lo hacemos en PlayerJoinEvent cuando ya tenemos
        // la certeza del estado premium desde la BD.
    }

    /* ================================================================
       JOIN: Auto-login premium o congelar cracked
       ================================================================ */

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        String username = player.getName();

        databaseManager.getAccount(username).thenAccept(optAccount -> plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (optAccount.isEmpty()) {
                player.kick(plugin.getMessageManager().getMessage("general.error"));
                return;
            }

            Account account = optAccount.get();
            account.setLastJoin(System.currentTimeMillis());

            persistLastJoin(account, username);
            handleJoinSession(player, account);
        }));
    }

    private void handleJoinSession(Player player, Account account) {
        UUID uuid = player.getUniqueId();
        String currentIp = getCurrentIp(player);
        PlayerSession session = sessionManager.getSession(uuid);

        if (session != null) {
            applyJoinSession(player, account, session);
            return;
        }

        if (account.hasValidSession(uuid, currentIp)) {
            PlayerSession restored = sessionManager.createAuthenticatedSession(
                    player.getName(),
                    uuid,
                    account.hasValidPremiumSession(uuid)
            );
            applyJoinSession(player, account, restored);
            return;
        }

        if (account.isVerificationPending()) {
            plugin.getLogger().info("Pending premium verification for " + player.getName() + ", waiting for the proxy handshake to finish.");
            waitForVerification(player, 10L, 5);
            return;
        }

        promptForAuthentication(player);
    }

    private void applyJoinSession(Player player, Account account, PlayerSession session) {
        if (isValidSession(session, account, player)) {
            if (session.isPremiumAuthenticated()) {
                player.sendMessage(plugin.getMessageManager().getMessage("premium.auto_login"));
                teleportToSpawn(player, "main");
            } else if (session.isLocallyAuthenticated()) {
                player.sendMessage(plugin.getMessageManager().getMessage("auth.session_restored"));
                teleportToSpawn(player, "main");
            }
            return;
        }

        promptForAuthentication(player);
    }

    private void waitForVerification(Player player, long delayTicks, int attemptsRemaining) {
        if (attemptsRemaining <= 0 || !player.isOnline()) {
            promptForAuthentication(player);
            return;
        }

        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }

            databaseManager.getAccount(player.getName()).thenAccept(optAccount -> plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) {
                    return;
                }

                if (optAccount.isEmpty()) {
                    promptForAuthentication(player);
                    return;
                }

                Account currentAccount = optAccount.get();
                UUID uuid = player.getUniqueId();
                String currentIp = getCurrentIp(player);
                PlayerSession session = sessionManager.getSession(uuid);

                if (session != null) {
                    applyJoinSession(player, currentAccount, session);
                    return;
                }

                if (currentAccount.hasValidSession(uuid, currentIp)) {
                    PlayerSession restored = sessionManager.createAuthenticatedSession(
                            player.getName(),
                            uuid,
                            currentAccount.hasValidPremiumSession(uuid)
                    );
                    applyJoinSession(player, currentAccount, restored);
                    return;
                }

                if (currentAccount.isVerificationPending()) {
                    waitForVerification(player, delayTicks, attemptsRemaining - 1);
                    return;
                }

                promptForAuthentication(player);
            }));
        }, delayTicks);
    }

    private void promptForAuthentication(Player player) {
        player.sendMessage(plugin.getMessageManager().getMessage("auth.must_login"));
        teleportToSpawn(player, "auth");
        applyAuthEffects(player);
        sessionManager.createSession(player.getName(), player.getUniqueId(), false);
    }

    private void persistLastJoin(Account account, String username) {
        databaseManager.updateAccount(account).exceptionally(ex -> {
            plugin.getLogger().warning("Unable to save last join for " + username);
            return null;
        });
    }

    private boolean isValidSession(PlayerSession session, Account account, Player player) {
        String currentIp = getCurrentIp(player);
        boolean sessionUuidMatches = player.getUniqueId().equals(session.getUniqueId());

        if (!sessionUuidMatches) return false;

        return session.isPremiumAuthenticated()
                ? account.hasValidPremiumSession(player.getUniqueId())
                : account.hasValidCrackedSession(player.getUniqueId(), currentIp);
    }


    private void teleportToSpawn(Player player, String type) {
        Location spawn = plugin.getConfigManager().getSpawn(type);
        if (spawn != null) {
            player.teleportAsync(spawn);
        }
    }

    private String getCurrentIp(Player player) {
        return player.getAddress() != null ? player.getAddress().getAddress().getHostAddress() : "";
    }



    private void applyAuthEffects(Player player) {
        player.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, Integer.MAX_VALUE, 1, false, false, false));
        player.setFreezeTicks(player.getMaxFreezeTicks());
        Title title = Title.title(
                Component.text("SimpleLogin").color(NamedTextColor.GOLD),
                plugin.getMessageManager().getMessage("auth.auth_required_subtitle"),
                Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(10), Duration.ofMillis(300))
        );
        player.showTitle(title);
    }

    /* ================================================================
       QUIT: Limpieza de sesion
       ================================================================ */

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        sessionManager.removeSession(player.getUniqueId());
    }

    /* ================================================================
       BLOQUEO DE ACCIONES PARA NO-AUTENTICADOS (CRACKED SIN LOGIN)
       ================================================================ */

    private boolean isNotAuthenticated(Player player) {
        return !sessionManager.isAuthenticated(player.getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        if (isNotAuthenticated(event.getPlayer())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(plugin.getMessageManager().getMessage("auth.must_login"));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onMove(PlayerMoveEvent event) {
        if (isNotAuthenticated(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (sessionManager.isAuthenticated(player.getUniqueId())) return;

        String cmd = event.getMessage().split(" ")[0].toLowerCase(Locale.ROOT);
        if (!ALLOWED_COMMANDS.contains(cmd)) {
            event.setCancelled(true);
            player.sendMessage(plugin.getMessageManager().getMessage("auth.must_login"));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        if (isNotAuthenticated(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBreak(BlockBreakEvent event) {
        if (isNotAuthenticated(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlace(BlockPlaceEvent event) {
        if (isNotAuthenticated(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent event) {
        if (isNotAuthenticated(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPickup(EntityPickupItemEvent event) {
        Entity entity = event.getEntity();
        if (entity instanceof Player player && isNotAuthenticated(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onItemConsume(PlayerItemConsumeEvent event) {
        if (isNotAuthenticated(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player player && isNotAuthenticated(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (isNotAuthenticated(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    /**
     * Prevent ANY damage to unauthenticated players (attacks, projectiles, environment).
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onEntityDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player && isNotAuthenticated(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player player && isNotAuthenticated(player)) {
            event.setCancelled(true);
            return;
        }

        // If the damager is a projectile, check its shooter (could be a player)
        if (event.getDamager() instanceof Projectile proj) {
            ProjectileSource shooter = proj.getShooter();
            if (shooter instanceof Player s && isNotAuthenticated(s)) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onHunger(FoodLevelChangeEvent event) {
        if (event.getEntity() instanceof Player player && isNotAuthenticated(player)) {
            event.setCancelled(true);
        }
    }
}
