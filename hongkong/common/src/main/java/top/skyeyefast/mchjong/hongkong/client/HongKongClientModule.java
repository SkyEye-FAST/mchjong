package top.skyeyefast.mchjong.hongkong.client;

import top.skyeyefast.mchjong.client.ClientVariantDefinitions;
import top.skyeyefast.mchjong.client.ClientVariantModule;

public final class HongKongClientModule implements ClientVariantModule {
    @Override public void register() {
        ClientVariantDefinitions.register(new HongKongClientDefinition());
    }
}
