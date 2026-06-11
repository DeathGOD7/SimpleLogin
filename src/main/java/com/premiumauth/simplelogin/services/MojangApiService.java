package com.premiumauth.simplelogin.services;

import com.google.gson.Gson;
import com.premiumauth.simplelogin.SimpleLoginPlugin;
import com.premiumauth.simplelogin.cache.AuthCache;
import com.premiumauth.simplelogin.models.MojangProfile;
import com.premiumauth.simplelogin.utils.RateLimiter;
import okhttp3.HttpUrl;
import okhttp3.ConnectionPool;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.bukkit.Bukkit;

import java.io.IOException;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.logging.Level;

/**
 * Service responsible for interacting with the public Mojang/Microsoft APIs.
 * All operations are asynchronous and respect a conservative rate limit.
 */
public class MojangApiService {

    private static final String PROFILE_URL = "https://api.mojang.com/users/profiles/minecraft/%s";
    private static final String SESSION_URL = "https://sessionserver.mojang.com/session/minecraft/hasJoined";

    private final SimpleLoginPlugin plugin;
    private final AuthCache authCache;
    private final OkHttpClient httpClient;
    private final Gson gson;
    private final RateLimiter rateLimiter;

    public MojangApiService(SimpleLoginPlugin plugin, AuthCache authCache) {
        this.plugin = plugin;
        this.authCache = authCache;
        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(java.time.Duration.ofSeconds(5))
                .readTimeout(java.time.Duration.ofSeconds(5))
                .connectionPool(new ConnectionPool(5, 60, TimeUnit.SECONDS))
                .build();
        this.gson = new Gson();
        // Mojang recommends not exceeding ~600 req/10min. 1 per second is conservative and safe.
        this.rateLimiter = new RateLimiter(1.0);
    }

    /**
     * Fetches a player's premium profile from the Mojang API.
     * Checks the cache first; if absent, performs the HTTP request.
     *
     * @param username username to query.
     * @return CompletableFuture with the profile, empty if not premium or the API fails.
     */
    public CompletableFuture<Optional<MojangProfile>> fetchPremiumProfile(String username) {
        Optional<MojangProfile> cached = authCache.getProfile(username);
        if (cached.isPresent()) {
            return CompletableFuture.completedFuture(cached);
        }

        return supplyAsync(() -> {
            try {
                rateLimiter.acquire();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return Optional.<MojangProfile>empty();
            }

            String url = String.format(PROFILE_URL, username);
            Request request = new Request.Builder()
                    .url(url)
                    .header("User-Agent", "simplelogin/1.0")
                    .get()
                    .build();

            try (Response response = httpClient.newCall(request).execute()) {
                if (response.code() == 204 || response.code() == 404) {
                    // No premium profile exists with that name.
                    return Optional.<MojangProfile>empty();
                }
                if (!response.isSuccessful() || response.body() == null) {
                    plugin.getLogger().warning("Unexpected response from Mojang Profile API: " + response.code());
                    return Optional.<MojangProfile>empty();
                }

                String body = response.body().string();
                MojangProfile profile = gson.fromJson(body, MojangProfile.class);
                if (profile != null && profile.getId() != null) {
                    authCache.putProfile(username, profile);
                    return Optional.of(profile);
                }
                return Optional.<MojangProfile>empty();
            } catch (IOException e) {
                plugin.getLogger().log(Level.SEVERE, "I/O error querying Mojang profile for: " + username, e);
                return Optional.<MojangProfile>empty();
            }
        });
    }

    /**
     * Validates a premium session against Mojang's session server (hasJoined).
     * This endpoint verifies that the client actually authenticated with Microsoft/Mojang.
     *
     * @param username   player's username.
     * @param serverHash hash generated during the handshake (serverId).
     * @return CompletableFuture with the validated profile, empty if the session is invalid.
     */
    public CompletableFuture<Optional<MojangProfile>> validateSession(String username, String serverHash) {
        Optional<MojangProfile> cached = authCache.getSession(username, serverHash);
        if (cached.isPresent()) {
            return CompletableFuture.completedFuture(cached);
        }

        return supplyAsync(() -> {
            try {
                rateLimiter.acquire();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return Optional.<MojangProfile>empty();
            }

            HttpUrl url = HttpUrl.parse(SESSION_URL).newBuilder()
                    .addQueryParameter("username", username)
                    .addQueryParameter("serverId", serverHash)
                    .build();

            Request request = new Request.Builder()
                    .url(url)
                    .header("User-Agent", "simplelogin/1.0")
                    .get()
                    .build();

            try (Response response = httpClient.newCall(request).execute()) {
                if (response.code() == 204 || response.code() == 400 || response.code() == 403) {
                    // Session invalid or not authenticated.
                    return Optional.<MojangProfile>empty();
                }
                if (!response.isSuccessful() || response.body() == null) {
                    plugin.getLogger().warning("Unexpected response from Mojang Session API: " + response.code());
                    return Optional.<MojangProfile>empty();
                }

                String body = response.body().string();
                MojangProfile profile = gson.fromJson(body, MojangProfile.class);
                if (profile != null && profile.getId() != null) {
                    authCache.putSession(username, serverHash, profile);
                    return Optional.of(profile);
                }
                return Optional.<MojangProfile>empty();
            } catch (IOException e) {
                plugin.getLogger().log(Level.SEVERE, "I/O error validating Mojang session for: " + username, e);
                return Optional.<MojangProfile>empty();
            }
        });
    }

    /**
     * Invalidates cache entries for a specific user.
     * Useful when a player changes premium status or leaves the server.
     *
     * @param username username.
     */
    public void invalidateCache(String username) {
        authCache.invalidateProfile(username);
        authCache.invalidateSession(username);
    }

    private <T> CompletableFuture<T> supplyAsync(Supplier<T> supplier) {
        return CompletableFuture.supplyAsync(supplier, command ->
                Bukkit.getScheduler().runTaskAsynchronously(plugin, command));
    }
}
