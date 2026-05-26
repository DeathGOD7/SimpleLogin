package com.premiumauth.simplelogin.auth;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages active player sessions in memory.
 * Thread-safe through ConcurrentHashMap.
 */
public class SessionManager {

    private final Map<UUID, PlayerSession> activeSessions = new ConcurrentHashMap<>();

    /**
     * Registers a new session only if one does not already exist.
     *
     * @param username             player name.
     * @param uniqueId             UUID used to join the server.
     * @param premiumAuthenticated true if this was validated as a real premium session.
     * @return the existing or newly created session.
     */
    public PlayerSession createSession(String username, UUID uniqueId, boolean premiumAuthenticated) {
        PlayerSession session = new PlayerSession(username, uniqueId, premiumAuthenticated);
        PlayerSession prev = activeSessions.putIfAbsent(uniqueId, session);
        return prev == null ? session : prev;
    }

    /**
     * Creates or replaces a session in memory.
     *
     * @param username             player name.
     * @param uniqueId             UUID used to join the server.
     * @param premiumAuthenticated true if this is a premium session.
     * @return the new session.
     */
    public PlayerSession createOrReplaceSession(String username, UUID uniqueId, boolean premiumAuthenticated) {
        PlayerSession session = new PlayerSession(username, uniqueId, premiumAuthenticated);
        activeSessions.put(uniqueId, session);
        return session;
    }

    /**
     * Creates or replaces an authenticated session in memory.
     * Non-premium sessions are marked locally authenticated as well.
     *
     * @param username             player name.
     * @param uniqueId             UUID used to join the server.
     * @param premiumAuthenticated true if this is a premium session.
     * @return the authenticated session.
     */
    public PlayerSession createAuthenticatedSession(String username, UUID uniqueId, boolean premiumAuthenticated) {
        PlayerSession session = createOrReplaceSession(username, uniqueId, premiumAuthenticated);
        if (!premiumAuthenticated) {
            session.setLocallyAuthenticated(true);
        }
        return session;
    }

    /**
     * Gets the active session for a player.
     *
     * @param uniqueId player UUID.
     * @return the session or null if it does not exist.
     */
    public PlayerSession getSession(UUID uniqueId) {
        return activeSessions.get(uniqueId);
    }

    /**
     * Removes a player's session.
     *
     * @param uniqueId player UUID.
     */
    public void removeSession(UUID uniqueId) {
        activeSessions.remove(uniqueId);
    }

    /**
     * Checks whether a player has an active premium-authenticated session.
     *
     * @param uniqueId player UUID.
     * @return true if the session exists and was authenticated as premium.
     */
    public boolean isPremiumAuthenticated(UUID uniqueId) {
        PlayerSession session = activeSessions.get(uniqueId);
        return session != null && session.isPremiumAuthenticated();
    }

    /**
     * Checks whether a player is locally authenticated (/login or /register)
     * or premium-authenticated.
     *
     * @param uniqueId player UUID.
     * @return true if the player can interact freely.
     */
    public boolean isAuthenticated(UUID uniqueId) {
        PlayerSession session = activeSessions.get(uniqueId);
        return session != null && session.isLocallyAuthenticated();
    }

    /**
     * Marks an existing session as locally authenticated.
     *
     * @param uniqueId player UUID.
     */
    public void authenticate(UUID uniqueId) {
        PlayerSession session = activeSessions.get(uniqueId);
        if (session != null) {
            session.setLocallyAuthenticated(true);
        }
    }
}
