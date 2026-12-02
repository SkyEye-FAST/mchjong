package top.skyeyefast.mchjong.hongkong;

import top.skyeyefast.mchjong.engine.VariantDefinitions;
import top.skyeyefast.mchjong.hongkong.engine.HongKongDefinition;
import top.skyeyefast.mchjong.hongkong.network.HongKongTablePayloads;
import top.skyeyefast.mchjong.network.TablePayloadVariants;

public final class HongKongModule {
    private HongKongModule() {}

    public static void register() {
        var definition = new HongKongDefinition();
        VariantDefinitions.register(definition);
        TablePayloadVariants.register(definition.variant(), new HongKongTablePayloads());
    }
}
