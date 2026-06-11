package com.premiumauth.simplelogin.velocity.commands;

import com.premiumauth.simplelogin.velocity.SimpleLoginVelocity;
import com.velocitypowered.api.command.RawCommand;
import com.velocitypowered.api.proxy.Player;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import java.util.List;
import java.util.concurrent.TimeUnit;

public class PremiumCommand implements RawCommand {

    private final SimpleLoginVelocity plugin;
    private static final List<String> CONFIRM_SUGGESTION = List.of("confirm");

    public PremiumCommand(SimpleLoginVelocity plugin) {
        this.plugin = plugin;
    }

    @Override
    public void execute(Invocation invocation) {
        if (!(invocation.source() instanceof Player player)) {
            invocation.source().sendMessage(Component.text("Only players can use this command.", NamedTextColor.RED));
            return;
        }

        if (!player.hasPermission("simplelogin.premium")) {
            player.sendMessage(plugin.getMessageManager().getMessage("command.no_permission"));
            return;
        }

        String[] args = invocation.arguments().isEmpty() ? new String[0] : invocation.arguments().split(" ");

        if (args.length == 0) {
            player.sendMessage(Component.text("")
                    .append(Component.text("⚠ ", NamedTextColor.YELLOW))
                    .append(Component.text("Only enable this if your account is a real premium account. ", NamedTextColor.RED))
                    .append(Component.text("Use /premium confirm to confirm.", NamedTextColor.GOLD)));
            return;
        }

        if (args.length != 1 || !"confirm".equalsIgnoreCase(args[0])) {
            player.sendMessage(Component.text("Usage: /premium confirm", NamedTextColor.RED));
            return;
        }

        plugin.getDatabaseManager().getAccountData(player.getUsername()).orTimeout(5, TimeUnit.SECONDS).whenComplete((opt, ex) -> {
            plugin.getProxy().getScheduler().buildTask(plugin, () -> {
                if (ex != null || opt.isEmpty()) {
                    player.sendMessage(Component.text("Error getting your data or account not registered.", NamedTextColor.RED));
                    return;
                }

                var account = opt.get();
                if (!account.isRegistered()) {
                    player.sendMessage(Component.text("You must be registered to enable premium mode.", NamedTextColor.RED));
                    return;
                }

                boolean currentStatus = account.isPremiumEnabled();
                if (currentStatus) {
                    player.sendMessage(Component.text("Premium mode is already enabled.", NamedTextColor.YELLOW));
                    return;
                }

                plugin.getDatabaseManager().setPremiumEnabled(player.getUsername(), true).whenComplete((v, err) -> {
                    plugin.getProxy().getScheduler().buildTask(plugin, () -> {
                        if (err != null) {
                            player.sendMessage(Component.text("An error occurred while updating your status.", NamedTextColor.RED));
                            return;
                        }

                        plugin.setPremiumStatus(player.getUsername(), true);
                        player.disconnect(Component.text("Premium mode activated! Please rejoin to validate your account.", NamedTextColor.GREEN));
                    }).schedule();
                });
            }).schedule();
        });
    }

    @Override
    public List<String> suggest(Invocation invocation) {
        String[] args = invocation.arguments().isEmpty() ? new String[0] : invocation.arguments().split(" ");
        if (args.length == 0 || (args.length == 1 && args[0].isEmpty())) {
            return CONFIRM_SUGGESTION;
        }
        return List.of();
    }

    @Override
    public boolean hasPermission(Invocation invocation) {
        if (!(invocation.source() instanceof Player player)) return true;
        return player.hasPermission("simplelogin.premium");
    }
}
