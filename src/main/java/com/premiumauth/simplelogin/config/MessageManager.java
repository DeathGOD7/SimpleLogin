package com.premiumauth.simplelogin.config;

import com.premiumauth.simplelogin.SimpleLoginPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

public class MessageManager {
    private final SimpleLoginPlugin plugin;
    private FileConfiguration messages;
    private File messagesFile;
    private final Map<String, String> cache = new HashMap<>();
    private final MiniMessage miniMessage = MiniMessage.miniMessage();
    private final LegacyComponentSerializer legacySerializer = LegacyComponentSerializer.legacyAmpersand();

    public MessageManager(SimpleLoginPlugin plugin) {
        this.plugin = plugin;
        loadMessages();
    }

    public void loadMessages() {
        if (!plugin.getDataFolder().exists()) {
            plugin.getDataFolder().mkdirs();
        }

        String language = plugin.getConfigManager().getLanguage();
        File messagesDir = new File(plugin.getDataFolder(), "messages");
        if (!messagesDir.exists()) {
            messagesDir.mkdirs();
        }

        messagesFile = new File(messagesDir, language + ".yml");

        if (!messagesFile.exists()) {
            boolean copied = false;
            try (InputStream in = plugin.getResource("messages/" + language + ".yml")) {
                if (in != null) {
                    Files.copy(in, messagesFile.toPath());
                    copied = true;
                }
            } catch (IOException e) {
                plugin.getLogger().severe("No se pudo copiar messages/" + language + ".yml: " + e.getMessage());
            }

            if (!copied) {
                try (InputStream fallback = plugin.getResource("messages/es.yml")) {
                    if (fallback != null) {
                        Files.copy(fallback, messagesFile.toPath());
                    } else {
                        messagesFile.createNewFile();
                    }
                } catch (IOException e) {
                    plugin.getLogger().severe("No se pudo crear el archivo de mensajes: " + e.getMessage());
                }
            }
        }

        messages = YamlConfiguration.loadConfiguration(messagesFile);

        // Save Defaults - To ensure all lang keys are there
        try (InputStream in = plugin.getResource("messages/en.yml")) {
            if (in != null) {
                YamlConfiguration defaults = YamlConfiguration.loadConfiguration(new InputStreamReader(in));
                messages.setDefaults(defaults);
                messages.options().copyDefaults(true);
            }
        } catch (IOException e) {
            plugin.getLogger().severe("Failed to load default message file: " + e.getMessage());
        }

        saveMessages();


        // Clear cache of message file and repopulate
        cache.clear();
        for (String key : messages.getKeys(true)) {
            if (messages.isString(key)) {
                cache.put(key, messages.getString(key));
            }
        }
    }

    public void saveMessages() {
        try {
            messages.save(messagesFile);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not save messages.yml: " + e.getMessage());
        }
    }

    public Component getMessage(String path, Map<String, String> placeholders) {
        String raw = cache.getOrDefault(path, messages.getString(path, "<red>Missing message: " + path + "</red>"));
        String prefix = cache.getOrDefault("prefix", "<gradient:#00b4d8:#48cae4>SimpleLogin</gradient>");
        
        raw = raw.replace("{prefix}", prefix);
        
        if (placeholders != null) {
            for (Map.Entry<String, String> entry : placeholders.entrySet()) {
                raw = raw.replace("{" + entry.getKey() + "}", entry.getValue());
            }
        }
        
        // Soporta colores clasicos & y MiniMessage
        if (raw.contains("&")) {
            return legacySerializer.deserialize(raw);
        }
        return miniMessage.deserialize(raw);
    }

    public Component getMessage(String path) {
        return getMessage(path, null);
    }

    public String getString(String path) {
        return cache.getOrDefault(path, path);
    }
}
