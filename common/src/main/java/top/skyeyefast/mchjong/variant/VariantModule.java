package top.skyeyefast.mchjong.variant;

import top.skyeyefast.mchjong.engine.VariantApi;

/** Registers the engine definition and table payloads of a mahjong variant. */
@VariantApi
public interface VariantModule {
    /**
     * MChjong calls this once during loader initialization, before any variant
     * registry read. Implementations must only register their variant and must
     * not read the registries.
     */
    void register();
}
