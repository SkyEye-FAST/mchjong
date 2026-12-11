package top.skyeyefast.mchjong.forge;

import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.ForgePayload;
import net.minecraftforge.network.NetworkProtocol;
import top.skyeyefast.mchjong.network.*;

final class ForgeNetworking {
    private ForgeNetworking() {}

    static void register() {
        var channel = ChannelBuilder.named("mchjong:play").networkProtocolVersion(28)
            .payloadChannel().protocol(NetworkProtocol.PLAY)
            .serverbound()
            .addMain(PresetRequestPayload.TYPE, PresetRequestPayload.CODEC, (payload, context) -> {
                if (context.getSender() != null) top.skyeyefast.mchjong.config.ServerPresets.request(context.getSender(), payload);
            })
            .addMain(VoiceChoicePayload.TYPE, VoiceChoicePayload.CODEC, (payload, context) -> {
                if (context.getSender() != null) payload.handle(context.getSender());
            })
            .addMain(BoxPrintPayload.TYPE, BoxPrintPayload.CODEC, (payload, context) -> {
                if (context.getSender() != null) payload.handle(context.getSender());
            })
            .addMain(StickChoicePayload.TYPE, StickChoicePayload.CODEC, (payload, context) -> {
                if (context.getSender() != null) payload.handle(context.getSender());
            })
            .addMain(RiichiActionPayload.TYPE, RiichiActionPayload.CODEC, (payload, context) -> {
                if (context.getSender() != null) TableNetworking.receive(context.getSender(), payload);
            })
            .addMain(BotAdviceRequest.TYPE, BotAdviceRequest.CODEC, (payload, context) -> {
                if (context.getSender() != null) BotAdviceNetworking.receive(context.getSender(), payload);
            })
            .addMain(TableRoomActionPayload.TYPE, TableRoomActionPayload.CODEC, (payload, context) -> {
                if (context.getSender() != null) TableNetworking.receive(context.getSender(), payload);
            })
            .addMain(TableActionPayload.TYPE, TableActionPayload.CODEC, (payload, context) -> {
                if (context.getSender() != null) TableNetworking.receive(context.getSender(), payload);
            })
            .addMain(FreePlayActionPayload.TYPE, FreePlayActionPayload.CODEC, (payload, context) -> {
                if (context.getSender() != null) TableNetworking.receive(context.getSender(), payload);
            })
            .addMain(NextHandPayload.TYPE, NextHandPayload.CODEC, (payload, context) -> {
                if (context.getSender() != null) TableNetworking.receive(context.getSender(), payload);
            })
            .addMain(TableVariantPayload.TYPE, TableVariantPayload.CODEC, (payload, context) -> {
                if (context.getSender() != null) TableNetworking.receive(context.getSender(), payload);
            })
            .addMain(MatchAutomationPayload.TYPE, MatchAutomationPayload.CODEC, (payload, context) -> {
                if (context.getSender() != null) TableNetworking.receive(context.getSender(), payload);
            })
            .addMain(RiichiControlPayload.TYPE, RiichiControlPayload.CODEC, (payload, context) -> {
                if (context.getSender() != null) TableNetworking.receive(context.getSender(), payload);
            })
            .addMain(TableSessionControlPayload.TYPE, TableSessionControlPayload.CODEC, (payload, context) -> {
                if (context.getSender() != null) TableNetworking.receive(context.getSender(), payload);
            })
            .addMain(RiichiHandOrderPayload.TYPE, RiichiHandOrderPayload.CODEC, (payload, context) -> {
                if (context.getSender() != null) TableNetworking.receive(context.getSender(), payload);
            })
            .addMain(TableSeatPayload.TYPE, TableSeatPayload.CODEC, (payload, context) -> {
                if (context.getSender() != null) TableNetworking.receive(context.getSender(), payload);
            })
            .addMain(RiichiRulesPayload.TYPE, RiichiRulesPayload.CODEC, (payload, context) -> {
                if (context.getSender() != null) TableNetworking.receive(context.getSender(), payload);
            })
            .addMain(TableRulesPayload.TYPE, TableRulesPayload.CODEC, (payload, context) -> {
                if (context.getSender() != null) TableNetworking.receive(context.getSender(), payload);
            })
            .addMain(TableClockPayload.TYPE, TableClockPayload.CODEC, (payload, context) -> {
                if (context.getSender() != null) TableNetworking.receive(context.getSender(), payload);
            })
            .addMain(RiichiVisibilityPayload.TYPE, RiichiVisibilityPayload.CODEC, (payload, context) -> {
                if (context.getSender() != null) TableNetworking.receive(context.getSender(), payload);
            })
            .clientbound()
            .addMain(CalculatorOpenPayload.TYPE, CalculatorOpenPayload.CODEC,
                (payload, context) -> top.skyeyefast.mchjong.client.CalculatorScreen.open(payload.context()))
            .addMain(BotAdviceReply.TYPE, BotAdviceReply.CODEC,
                (payload, context) -> top.skyeyefast.mchjong.client.ClientBotAdvice.receive(payload))
            .addMain(VariantListPayload.TYPE, VariantListPayload.CODEC,
                (payload, context) -> top.skyeyefast.mchjong.client.ClientVariantDefinitions.receive(payload, context.getConnection()))
            .addMain(top.skyeyefast.mchjong.network.YakuSetsPayload.TYPE, top.skyeyefast.mchjong.network.YakuSetsPayload.CODEC,
                (payload, context) -> top.skyeyefast.mchjong.client.ClientYakuSets.receive(payload))
            .addMain(VoiceAppearancePayload.TYPE, VoiceAppearancePayload.CODEC,
                (payload, context) -> top.skyeyefast.mchjong.client.VoicePresets.receive(payload))
            .addMain(RiichiViewPayload.TYPE, RiichiViewPayload.CODEC,
                (payload, context) -> top.skyeyefast.mchjong.client.ClientRiichiNetworking.receive(payload))
            .addMain(TableViewPayload.TYPE, TableViewPayload.CODEC,
                (payload, context) -> TablePayloadVariants.receive(payload))
            .addMain(ChunkedPayload.TYPE, ChunkedPayload.CODEC, (payload, context) -> {
                if (payload.kind().statistics()) top.skyeyefast.mchjong.client.ClientStatistics.receive(payload);
                else top.skyeyefast.mchjong.client.ClientReplays.receive(payload);
            })
            .addMain(PresetManifestPayload.TYPE, PresetManifestPayload.CODEC,
                (payload, context) -> top.skyeyefast.mchjong.client.TileFacePresets.receive(payload))
            .addMain(PresetBundlePayload.TYPE, PresetBundlePayload.CODEC,
                (payload, context) -> top.skyeyefast.mchjong.client.TileFacePresets.receive(payload))
            .addMain(StickAppearancePayload.TYPE, StickAppearancePayload.CODEC,
                (payload, context) -> top.skyeyefast.mchjong.client.RiichiStickPresets.receive(payload))
            .build();
        PayloadPackets.initialize(payload -> ForgePayload.create(payload.type().id(), buffer -> channel.encode(buffer, payload)));
    }
}
