package com.premiumauth.simplelogin.velocity;

import com.google.inject.Inject;
import com.premiumauth.simplelogin.velocity.auth.VelocityAuthManager;
import com.premiumauth.simplelogin.velocity.commands.AdminCommand;
import com.premiumauth.simplelogin.velocity.commands.ChangePasswordCommand;
import com.premiumauth.simplelogin.velocity.commands.LoginCommand;
import com.premiumauth.simplelogin.velocity.commands.LogoutCommand;
import com.premiumauth.simplelogin.velocity.commands.PremiumCommand;
import com.premiumauth.simplelogin.velocity.commands.RegisterCommand;
import com.premiumauth.simplelogin.velocity.config.VelocityConfigManager;
import com.premiumauth.simplelogin.velocity.config.VelocityMessageManager;
import com.premiumauth.simplelogin.velocity.database.VelocityDatabaseManager;
import com.premiumauth.simplelogin.velocity.limbo.AuthLimboManager;
import com.premiumauth.simplelogin.velocity.listener.LimboListener;
import com.premiumauth.simplelogin.velocity.listener.PreLoginListener;
import com.premiumauth.simplelogin.velocity.security.ConnectionRateLimiter;
import com.premiumauth.simplelogin.velocity.security.VelocityLoginRateLimiter;
import com.premiumauth.simplelogin.velocity.services.VelocityMojangService;
import com.velocitypowered.api.command.CommandManager;
import com.velocitypowered.api.command.CommandMeta;
import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.Dependency;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier;
import org.bukkit.command.Command;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Plugin(
        id = "simplelogin",
        name = "simplelogin-Velocity",
        version = "1.0.0-SNAPSHOT",
        description = "Proxy hibrido para forzar online-mode por jugador premium con limbo auth integrado",
        authors = {"ripale"},
        dependencies = {
                @Dependency(id = "limboapi", optional = true)
        }
)
public class SimpleLoginVelocity {

    public static final MinecraftChannelIdentifier ADMIN_CHANNEL = MinecraftChannelIdentifier.create("simplelogin", "admin");

    private final ProxyServer proxy;
    private final Logger logger;
    private final Path dataDirectory;
    private final Map<String, Boolean> premiumStatusCache = new ConcurrentHashMap<>();

    private VelocityConfigManager configManager;
    private VelocityMessageManager messageManager;
    private VelocityDatabaseManager databaseManager;
    private VelocityAuthManager authManager;
    private AuthLimboManager authLimboManager;
    private VelocityMojangService mojangService;
    private VelocityLoginRateLimiter loginRateLimiter;
    private ConnectionRateLimiter connectionRateLimiter;
    private ExecutorService dbExecutor;

    @Inject
    public SimpleLoginVelocity(ProxyServer proxy, Logger logger, @DataDirectory Path dataDirectory) {
        this.proxy = proxy;
        this.logger = logger;
        this.dataDirectory = dataDirectory;
    }

    @Subscribe
    public void onProxyInitialization(ProxyInitializeEvent event) {
        try {
            this.configManager = new VelocityConfigManager(this);
            this.messageManager = new VelocityMessageManager(this);
            this.databaseManager = new VelocityDatabaseManager(this, configManager);
            this.dbExecutor = Executors.newFixedThreadPool(
                    configManager.getDatabasePoolSize(),
                    r -> { Thread t = new Thread(r, "simplelogin-DB"); t.setDaemon(true); return t; }
            );
            this.databaseManager.setExecutor(dbExecutor);
            this.databaseManager.initializeSchema().join();
            this.authManager = new VelocityAuthManager();
            this.loginRateLimiter = new VelocityLoginRateLimiter();
            this.connectionRateLimiter = new ConnectionRateLimiter();
            this.mojangService = new VelocityMojangService(this);
            proxy.getChannelRegistrar().register(ADMIN_CHANNEL);
            proxy.getEventManager().register(this, new com.premiumauth.simplelogin.velocity.listener.AdminPluginMessageListener(this));

            proxy.getEventManager().register(this, new PreLoginListener(this, mojangService));
            validateConfiguredServers();

            if (configManager.isLimboEnabled()) {
                boolean limboApiPresent = proxy.getPluginManager().getPlugin("limboapi").isPresent();

                if (limboApiPresent) {
                    this.authLimboManager = new AuthLimboManager(this, authManager);
                    proxy.getEventManager().register(this, this.authLimboManager);
                    logger.info("LimboAPI enabled.");
                } else {
                    logger.error("LimboAPI is not installed in Velocity. Native limbo mode cannot be activated.");
                    logger.error("Download LimboAPI from: https://github.com/Elytrium/LimboAPI/releases");
                }

                proxy.getEventManager().register(this, new LimboListener(this, authManager));
                // /login and /register are registered as Brigadier commands in AuthLimboManager (with tab completion)
            } else {
                logger.info("Limbo authentication mode disabled.");
            }

            // Registrar comandos globales del proxy independientemente del Limbo

            CommandManager cm = proxy.getCommandManager();

            cm.register(cm.metaBuilder("premium")
                            .plugin(this)
                            .build()
                    , new PremiumCommand(this));
            logger.debug("[Command] Registrado: /premium");

            cm.register(cm.metaBuilder("changepassword")
                            .aliases("changepass", "cp")
                            .plugin(this)
                            .build()
                    , new ChangePasswordCommand(this));
            logger.debug("[Command] Registrado: /changepassword");

            cm.register(cm.metaBuilder("logout")
                            .plugin(this)
                            .build()
                    , new LogoutCommand(this));
            logger.debug("[Command] Registrado: /logout");

            cm.register(cm.metaBuilder("simplelogin")
                            .aliases("sl")
                            .plugin(this)
                            .build()
                    , new AdminCommand(this));
            logger.debug("[Command] Registrado: /simplelogin (alias: /sl)");

            proxy.getScheduler().buildTask(this, () -> {
                loginRateLimiter.cleanup(configManager.getLoginCooldownSeconds());
                connectionRateLimiter.cleanup(configManager.getConnectionWindowSeconds());
            }).repeat(5, java.util.concurrent.TimeUnit.MINUTES).schedule();

            logger.info("SimpleLogin-Velocity enabled successfully.");
        } catch (Exception e) {
            logger.error("Critical error when enabling SimpleLogin-Velocity", e);
        }
    }

    @Subscribe
    public void onProxyShutdown(ProxyShutdownEvent event) {
        logger.info("Closing SimpleLogin-Velocity resources...");
        if (this.databaseManager != null) {
            this.databaseManager.shutdown();
        }
        if (this.dbExecutor != null && !this.dbExecutor.isShutdown()) {
            this.dbExecutor.shutdown();
        }
        logger.info("SimpleLogin-Velocity disabled successfully.");
    }

    public void setPremiumStatus(String username, boolean premium) {
        premiumStatusCache.put(username.toLowerCase(), premium);
    }

    public Boolean getPremiumStatus(String username) {
        return premiumStatusCache.get(username.toLowerCase());
    }

    public void clearPremiumStatus(String username) {
        premiumStatusCache.remove(username.toLowerCase());
    }

    private void validateConfiguredServers() {
        String mainServer = configManager.getMainSpawnServer();
        if (proxy.getServer(mainServer).isEmpty()) {
            logger.error("Main server '{}' does not exist in velocity.toml. Configure servers.main or spawn.main_server correctly.", mainServer);
        }

        String authServer = configManager.getAuthSpawnServer();
        if (proxy.getServer(authServer).isEmpty()) {
            logger.warn("Auth server '{}' does not exist in velocity.toml. It is only necessary if you disable LimboAPI.", authServer);
        }
    }

    /**
     * Verifies whether a CommandSource has administrator privileges.
     * It is based ONLY on the 'simplelogin.admin' permission.
     * Console and users with OP/permission can use admin commands.
     *
     * Verifica si un CommandSource tiene privilegios de administrador.
     * Se basa ÚNICAMENTE en el permiso 'simplelogin.admin'.
     * Consola y usuarios con OP/permiso pueden usar los comandos admin.
     */
    public boolean isAdmin(CommandSource source) {
        return source.hasPermission("simplelogin.admin");
    }

    public ProxyServer getProxy() { return proxy; }
    public Logger getLogger() { return logger; }
    public Path getDataDirectory() { return dataDirectory; }
    public VelocityDatabaseManager getDatabaseManager() { return databaseManager; }
    public VelocityConfigManager getConfigManager() { return configManager; }
    public VelocityMessageManager getMessageManager() { return messageManager; }
    public VelocityAuthManager getAuthManager() { return authManager; }
    public AuthLimboManager getAuthLimboManager() { return authLimboManager; }
    public VelocityLoginRateLimiter getLoginRateLimiter() { return loginRateLimiter; }
    public ConnectionRateLimiter getConnectionRateLimiter() { return connectionRateLimiter; }
}
