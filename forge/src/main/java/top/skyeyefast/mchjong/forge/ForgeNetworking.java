package top.skyeyefast.mchjong.forge;

import top.skyeyefast.mchjong.platform.ResourceIds;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.NetworkDirection;
import top.skyeyefast.mchjong.network.*;

final class ForgeNetworking {
    private ForgeNetworking() {}

    static void register() {
        var channel = NetworkRegistry.ChannelBuilder.named(ResourceIds.of("mchjong", "play"))
            .networkProtocolVersion(() -> "28").clientAcceptedVersions("28"::equals).serverAcceptedVersions("28"::equals).simpleChannel();
        channel.messageBuilder(VoiceChoicePayload.class, 0, NetworkDirection.PLAY_TO_SERVER)
            .encoder(VoiceChoicePayload::write).decoder(VoiceChoicePayload::decode).consumerMainThread((payload, context) -> {
                if (context.get().getSender() != null) payload.handle(context.get().getSender());
            }).add();
        channel.messageBuilder(BoxPrintPayload.class, 1, NetworkDirection.PLAY_TO_SERVER)
            .encoder(BoxPrintPayload::write).decoder(BoxPrintPayload::decode).consumerMainThread((payload, context) -> {
                if (context.get().getSender() != null) payload.handle(context.get().getSender());
            }).add();
        channel.messageBuilder(StickChoicePayload.class, 2, NetworkDirection.PLAY_TO_SERVER)
            .encoder(StickChoicePayload::write).decoder(StickChoicePayload::decode).consumerMainThread((payload, context) -> {
                if (context.get().getSender() != null) payload.handle(context.get().getSender());
            }).add();
        channel.messageBuilder(RiichiActionPayload.class, 3, NetworkDirection.PLAY_TO_SERVER)
            .encoder(RiichiActionPayload::write).decoder(RiichiActionPayload::decode).consumerMainThread((payload, context) -> {
                if (context.get().getSender() != null) TableNetworking.receive(context.get().getSender(), payload);
            }).add();
        channel.messageBuilder(TableRoomActionPayload.class, 4, NetworkDirection.PLAY_TO_SERVER)
            .encoder(TableRoomActionPayload::write).decoder(TableRoomActionPayload::decode).consumerMainThread((payload, context) -> {
                if (context.get().getSender() != null) TableNetworking.receive(context.get().getSender(), payload);
            }).add();
        channel.messageBuilder(NextHandPayload.class, 5, NetworkDirection.PLAY_TO_SERVER)
            .encoder(NextHandPayload::write).decoder(NextHandPayload::decode).consumerMainThread((payload, context) -> {
                if (context.get().getSender() != null) TableNetworking.receive(context.get().getSender(), payload);
            }).add();
        channel.messageBuilder(TableActionPayload.class, 6, NetworkDirection.PLAY_TO_SERVER)
            .encoder(TableActionPayload::write).decoder(TableActionPayload::decode).consumerMainThread((payload, context) -> {
                if (context.get().getSender() != null) TableNetworking.receive(context.get().getSender(), payload);
            }).add();
        channel.messageBuilder(TableVariantPayload.class, 9, NetworkDirection.PLAY_TO_SERVER)
            .encoder(TableVariantPayload::write).decoder(TableVariantPayload::decode).consumerMainThread((payload, context) -> {
                if (context.get().getSender() != null) TableNetworking.receive(context.get().getSender(), payload);
            }).add();
        channel.messageBuilder(MatchAutomationPayload.class, 10, NetworkDirection.PLAY_TO_SERVER)
            .encoder(MatchAutomationPayload::write).decoder(MatchAutomationPayload::decode).consumerMainThread((payload, context) -> {
                if (context.get().getSender() != null) TableNetworking.receive(context.get().getSender(), payload);
            }).add();
        channel.messageBuilder(RiichiControlPayload.class, 11, NetworkDirection.PLAY_TO_SERVER)
            .encoder(RiichiControlPayload::write).decoder(RiichiControlPayload::decode).consumerMainThread((payload, context) -> {
                if (context.get().getSender() != null) TableNetworking.receive(context.get().getSender(), payload);
            }).add();
        channel.messageBuilder(TableSessionControlPayload.class, 12, NetworkDirection.PLAY_TO_SERVER)
            .encoder(TableSessionControlPayload::write).decoder(TableSessionControlPayload::decode).consumerMainThread((payload, context) -> {
                if (context.get().getSender() != null) TableNetworking.receive(context.get().getSender(), payload);
            }).add();
        channel.messageBuilder(RiichiHandOrderPayload.class, 13, NetworkDirection.PLAY_TO_SERVER)
            .encoder(RiichiHandOrderPayload::write).decoder(RiichiHandOrderPayload::decode).consumerMainThread((payload, context) -> {
                if (context.get().getSender() != null) TableNetworking.receive(context.get().getSender(), payload);
            }).add();
        channel.messageBuilder(TableSeatPayload.class, 14, NetworkDirection.PLAY_TO_SERVER)
            .encoder(TableSeatPayload::write).decoder(TableSeatPayload::decode).consumerMainThread((payload, context) -> {
                if (context.get().getSender() != null) TableNetworking.receive(context.get().getSender(), payload);
            }).add();
        channel.messageBuilder(RiichiRulesPayload.class, 15, NetworkDirection.PLAY_TO_SERVER)
            .encoder(RiichiRulesPayload::write).decoder(RiichiRulesPayload::decode).consumerMainThread((payload, context) -> {
                if (context.get().getSender() != null) TableNetworking.receive(context.get().getSender(), payload);
            }).add();
        channel.messageBuilder(TableRulesPayload.class, 16, NetworkDirection.PLAY_TO_SERVER)
            .encoder(TableRulesPayload::write).decoder(TableRulesPayload::decode).consumerMainThread((payload, context) -> {
                if (context.get().getSender() != null) TableNetworking.receive(context.get().getSender(), payload);
            }).add();
        channel.messageBuilder(RiichiVisibilityPayload.class, 17, NetworkDirection.PLAY_TO_SERVER)
            .encoder(RiichiVisibilityPayload::write).decoder(RiichiVisibilityPayload::decode).consumerMainThread((payload, context) -> {
                if (context.get().getSender() != null) TableNetworking.receive(context.get().getSender(), payload);
            }).add();
        channel.messageBuilder(VoiceAppearancePayload.class, 18, NetworkDirection.PLAY_TO_CLIENT)
            .encoder(VoiceAppearancePayload::write).decoder(VoiceAppearancePayload::decode)
            .consumerMainThread((payload, context) -> top.skyeyefast.mchjong.client.VoicePresets.receive(payload)).add();
        channel.messageBuilder(RiichiViewPayload.class, 19, NetworkDirection.PLAY_TO_CLIENT)
            .encoder(RiichiViewPayload::write).decoder(RiichiViewPayload::decode)
            .consumerMainThread((payload, context) -> top.skyeyefast.mchjong.client.ClientRiichiNetworking.receive(payload)).add();
        channel.messageBuilder(TableViewPayload.class, 20, NetworkDirection.PLAY_TO_CLIENT)
            .encoder(TableViewPayload::write).decoder(TableViewPayload::decode)
            .consumerMainThread((payload, context) -> TablePayloadVariants.receive(payload)).add();
        channel.messageBuilder(ChunkedPayload.class, 22, NetworkDirection.PLAY_TO_CLIENT)
            .encoder(ChunkedPayload::write).decoder(ChunkedPayload::decode)
            .consumerMainThread((payload, context) -> {
                if (payload.kind().statistics()) top.skyeyefast.mchjong.client.ClientStatistics.receive(payload);
                else top.skyeyefast.mchjong.client.ClientReplays.receive(payload);
            }).add();
        channel.messageBuilder(PresetBundlePayload.class, 23, NetworkDirection.PLAY_TO_CLIENT)
            .encoder(PresetBundlePayload::write).decoder(PresetBundlePayload::decode)
            .consumerMainThread((payload, context) -> top.skyeyefast.mchjong.client.TileFacePresets.receive(payload)).add();
        channel.messageBuilder(StickAppearancePayload.class, 24, NetworkDirection.PLAY_TO_CLIENT)
            .encoder(StickAppearancePayload::write).decoder(StickAppearancePayload::decode)
            .consumerMainThread((payload, context) -> top.skyeyefast.mchjong.client.RiichiStickPresets.receive(payload)).add();
        channel.messageBuilder(TableClockPayload.class, 28, NetworkDirection.PLAY_TO_SERVER)
            .encoder(TableClockPayload::write).decoder(TableClockPayload::decode).consumerMainThread((payload, context) -> {
                if (context.get().getSender() != null) TableNetworking.receive(context.get().getSender(), payload);
            }).add();
        channel.messageBuilder(YakuSetsPayload.class, 30, NetworkDirection.PLAY_TO_CLIENT)
            .encoder(YakuSetsPayload::write).decoder(YakuSetsPayload::decode)
            .consumerMainThread((payload, context) -> top.skyeyefast.mchjong.client.ClientYakuSets.receive(payload)).add();
        channel.messageBuilder(VariantListPayload.class, 32, NetworkDirection.PLAY_TO_CLIENT)
            .encoder(VariantListPayload::write).decoder(VariantListPayload::decode)
            .consumerMainThread((payload, context) ->
                top.skyeyefast.mchjong.client.ClientVariantDefinitions.receive(payload, context.get().getNetworkManager())).add();
        channel.messageBuilder(BotAdviceRequest.class, 33, NetworkDirection.PLAY_TO_SERVER)
            .encoder(BotAdviceRequest::write).decoder(BotAdviceRequest::decode).consumerMainThread((payload, context) -> {
                if (context.get().getSender() != null) BotAdviceNetworking.receive(context.get().getSender(), payload);
            }).add();
        channel.messageBuilder(BotAdviceReply.class, 34, NetworkDirection.PLAY_TO_CLIENT)
            .encoder(BotAdviceReply::write).decoder(BotAdviceReply::decode)
            .consumerMainThread((payload, context) -> top.skyeyefast.mchjong.client.ClientBotAdvice.receive(payload)).add();
        channel.messageBuilder(PresetManifestPayload.class, 35, NetworkDirection.PLAY_TO_CLIENT)
            .encoder(PresetManifestPayload::write).decoder(PresetManifestPayload::decode)
            .consumerMainThread((payload, context) -> top.skyeyefast.mchjong.client.TileFacePresets.receive(payload)).add();
        channel.messageBuilder(PresetRequestPayload.class, 36, NetworkDirection.PLAY_TO_SERVER)
            .encoder(PresetRequestPayload::write).decoder(PresetRequestPayload::decode).consumerMainThread((payload, context) -> {
                if (context.get().getSender() != null) top.skyeyefast.mchjong.config.ServerPresets.request(context.get().getSender(), payload);
            }).add();
        channel.messageBuilder(CalculatorOpenPayload.class, 37, NetworkDirection.PLAY_TO_CLIENT)
            .encoder(CalculatorOpenPayload::write).decoder(CalculatorOpenPayload::decode)
            .consumerMainThread((payload, context) -> top.skyeyefast.mchjong.client.CalculatorScreen.open(payload.context())).add();
        PayloadPackets.initialize(payload -> channel.toVanillaPacket(payload, NetworkDirection.PLAY_TO_SERVER),
            payload -> channel.toVanillaPacket(payload, NetworkDirection.PLAY_TO_CLIENT));
    }
}
