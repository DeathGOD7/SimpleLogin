package com.premiumauth.simplelogin.velocity.listener;

import com.premiumauth.simplelogin.velocity.SimpleLoginVelocity;
import com.premiumauth.simplelogin.velocity.auth.VelocityAuthManager;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;

/**
 * Cleans the authentication state when a player disconnects from the proxy.
 */
public class LimboListener {

    private final SimpleLoginVelocity plugin;
    private final VelocityAuthManager authManager;

    public LimboListener(SimpleLoginVelocity plugin, VelocityAuthManager authManager) {
        this.plugin = plugin;
        this.authManager = authManager;
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        authManager.remove(event.getPlayer().getUniqueId());
        plugin.clearPremiumStatus(event.getPlayer().getUsername());
    }
}
