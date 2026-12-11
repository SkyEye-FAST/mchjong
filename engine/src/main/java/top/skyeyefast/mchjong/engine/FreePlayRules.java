package top.skyeyefast.mchjong.engine;

import java.util.Objects;

/** Lobby rules selection for a free play table, naming an equipment profile. */
@VariantApi
public record FreePlayRules(String profile) implements TableRules {
    public FreePlayRules {
        Objects.requireNonNull(profile);
        if (profile.isBlank()) throw new IllegalArgumentException("Free play profile id must not be blank");
    }
}
