package top.skyeyefast.mchjong.client;

import top.skyeyefast.mchjong.engine.VariantApi;

/** Registers the client definition of a mahjong variant. */
@VariantApi
public interface ClientVariantModule {
    /**
     * MChjong calls this once during client loader initialization, before any
     * client variant registry read. Implementations must only register their
     * client definition and must not read the registries.
     */
    void register();
}
