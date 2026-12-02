package top.skyeyefast.mchjong.hongkong.client;

import top.skyeyefast.mchjong.client.ClientVariantDefinitions;

public final class HongKongClientModule {
    private HongKongClientModule() {}

    public static void register() {
        ClientVariantDefinitions.register(new HongKongClientDefinition());
    }
}
