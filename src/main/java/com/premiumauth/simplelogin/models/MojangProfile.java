package com.premiumauth.simplelogin.models;

import java.util.UUID;

/**
 * DTO representing the response from Mojang APIs for a player profile.
 * Compatible with Gson serialization.
 */
public class MojangProfile {

    private String id;
    private String name;

    /**
     * @return username returned by Mojang.
     */
    public String getName() {
        return name;
    }

    /**
     * @return UUID as a string without dashes (Mojang raw format).
     */
    public String getId() {
        return id;
    }

    /**
     * Converts Mojang's raw ID to a standard Java {@link UUID}.
     *
     * @return UUID of the premium player, or null if the raw id is invalid.
     */
    public UUID getUniqueId() {
        if (id == null || id.length() != 32) {
            return null;
        }
        String formatted = id.replaceFirst(
                "([0-9a-fA-F]{8})([0-9a-fA-F]{4})([0-9a-fA-F]{4})([0-9a-fA-F]{4})([0-9a-fA-F]{12})",
                "$1-$2-$3-$4-$5"
        );
        return UUID.fromString(formatted);
    }
}
