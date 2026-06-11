package com.premiumauth.simplelogin.commands;

import com.premiumauth.simplelogin.SimpleLoginPlugin;
import com.premiumauth.simplelogin.models.Account;
import com.premiumauth.simplelogin.models.MojangProfile;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

public class PremiumCommand implements CommandExecutor {

    private final SimpleLoginPlugin plugin;

    public PremiumCommand(SimpleLoginPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(plugin.getMessageManager().getMessage("command.only_players"));
            return true;
        }

        if (!player.hasPermission("simplelogin.premium")) {
            player.sendMessage(plugin.getMessageManager().getMessage("command.no_permission"));
            return true;
        }
        if (args.length == 0 || !args[0].equalsIgnoreCase("confirm")) {
            player.sendMessage(plugin.getMessageManager().getMessage("premium.warning"));
            return true;
        }

        String username = player.getName();
        player.sendMessage(plugin.getMessageManager().getMessage("premium.verifying"));

        plugin.getDatabaseManager().getAccount(username).thenAccept(optAccount -> {
            if (optAccount.isPresent() && optAccount.get().isPremiumEnabled()) {
                sync(() -> player.sendMessage(plugin.getMessageManager().getMessage("premium.already_verified")));
                return;
            }

            plugin.getMojangApiService().fetchPremiumProfile(username).thenAccept(optProfile -> {
                sync(() -> {
                    if (optProfile.isEmpty()) {
                        player.sendMessage(plugin.getMessageManager().getMessage("premium.not_found"));
                        return;
                    }

                    MojangProfile profile = optProfile.get();
                    UUID premiumUuid = profile.getUniqueId();
                    if (premiumUuid == null) {
                        player.sendMessage(plugin.getMessageManager().getMessage("general.error"));
                        return;
                    }

                    if (optAccount.isPresent()) {
                        Account account = optAccount.get();
                        account.setPremiumUuid(premiumUuid);
                        account.setPremium(true);
                        account.setVerificationPending(true);

                        plugin.getDatabaseManager().updateAccount(account).thenRun(() ->
                                sync(() -> player.kick(plugin.getMessageManager().getMessage("premium.kick_success")))
                        ).exceptionally(ex -> {
                            sync(() -> player.sendMessage(plugin.getMessageManager().getMessage("general.error")));
                            plugin.getLogger().severe(plugin.getMessageManager().getString("database.update_error") + " : " + ex.getMessage());
                            return null;
                        });
                    } else {
                        plugin.getDatabaseManager().createAccount(username, player.getUniqueId()).thenRun(() ->
                                plugin.getDatabaseManager().getAccount(username).thenAccept(newOpt -> {
                                    if (newOpt.isEmpty()) {
                                        sync(() -> player.sendMessage(plugin.getMessageManager().getMessage("general.error")));
                                        return;
                                    }
                                    Account account = newOpt.get();
                                    account.setPremiumUuid(premiumUuid);
                                    account.setPremium(true);
                                    account.setVerificationPending(true);

                                    plugin.getDatabaseManager().updateAccount(account).thenRun(() ->
                                            sync(() -> player.kick(plugin.getMessageManager().getMessage("premium.kick_success")))
                                    ).exceptionally(ex -> {
                                        sync(() -> player.sendMessage(plugin.getMessageManager().getMessage("general.error")));
                                        plugin.getLogger().severe(plugin.getMessageManager().getString("database.update_error") + " : " + ex.getMessage());
                                        return null;
                                    });
                                })
                        ).exceptionally(ex -> {
                            sync(() -> player.sendMessage(plugin.getMessageManager().getMessage("general.error")));
                            plugin.getLogger().severe(plugin.getMessageManager().getString("database.update_error") + " : " + ex.getMessage());
                            return null;
                        });
                    }
                });
            }).exceptionally(ex -> {
                sync(() -> player.sendMessage(plugin.getMessageManager().getMessage("general.error")));
                return null;
            });
        });

        return true;
    }

    private void sync(Runnable task) {
        plugin.getServer().getScheduler().runTask(plugin, task);
    }
}
