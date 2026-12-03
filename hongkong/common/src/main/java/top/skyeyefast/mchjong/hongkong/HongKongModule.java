package top.skyeyefast.mchjong.hongkong;

import top.skyeyefast.mchjong.engine.VariantDefinitions;
import top.skyeyefast.mchjong.hongkong.engine.HongKongDefinition;
import top.skyeyefast.mchjong.hongkong.network.HongKongTablePayloads;
import top.skyeyefast.mchjong.network.TablePayloadVariants;
import top.skyeyefast.mchjong.variant.VariantModule;

public final class HongKongModule implements VariantModule {
    @Override public void register() {
        var definition = new HongKongDefinition();
        VariantDefinitions.register(definition);
        TablePayloadVariants.register(definition.variant(), new HongKongTablePayloads());
    }
}
