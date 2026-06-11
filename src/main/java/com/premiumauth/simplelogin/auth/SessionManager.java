package com.premiumauth.simplelogin.auth;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manage active player sessions in memory.
 * Thread-safe using ConcurrentHashMap.
 */
public class SessionManager {

    private final Map<UUID, PlayerSession> activeSessions = new ConcurrentHashMap<>();

/**
     * Register a new session for one player.
     *
     * @param username player's name.
     * @param uniqueId UUID with which I log in to the server.
     * @param premiumAuthenticated true if validated as a legitimate premium session.
     * @return the session created.
     */
    public PlayerSession createSession(String username, UUID uniqueId, boolean premiumAuthenticated) {
        PlayerSession session = new PlayerSession(username, uniqueId, premiumAuthenticated);
        PlayerSession prev = activeSessions.putIfAbsent(uniqueId, session);
        return prev == null ? session : prev;
    }

    /**
     * Gets a player's active session.
     *
     * @param uniqueId UUID of the player.
     * @return the session or null if it does not exist.
     */
    public PlayerSession getSession(UUID uniqueId) {
        return activeSessions.get(uniqueId);
    }

    /**
     * Deletes a player's session.
     *
     * @param uniqueId UUID of the player.
     */
    public void removeSession(UUID uniqueId) {
        activeSessions.remove(uniqueId);
    }

    /**
     * Check if a player has a valid premium session active.
     *
     * @param uniqueId UUID of the player.
     * @return true if the session exists and was authenticated as premium.
     */
    public boolean isPremiumAuthenticated(UUID uniqueId) {
        PlayerSession session = activeSessions.get(uniqueId);
        return session != null && session.isPremiumAuthenticated();
    }

    /**
     * Check if a player is locally authenticated (/login or /register)
     * or if it is premium self-authenticated.
     *
     * @param uniqueId UUID of the player.
     * @return true if you can interact freely.
     */
    public boolean isAuthenticated(UUID uniqueId) {
        PlayerSession session = activeSessions.get(uniqueId);
        return session != null && session.isLocallyAuthenticated();
    }

    /**
     * Mark a session as locally authenticated.
     *
     * @param uniqueId UUID of the player.
     */
    public void authenticate(UUID uniqueId) {
        PlayerSession session = activeSessions.get(uniqueId);
        if (session != null) {
            session.setLocallyAuthenticated(true);
        }
    }
}
