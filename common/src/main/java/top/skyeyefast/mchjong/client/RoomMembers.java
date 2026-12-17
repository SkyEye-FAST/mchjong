package top.skyeyefast.mchjong.client;

import java.util.List;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.ExternalBot;
import top.skyeyefast.mchjong.engine.PlayerPresence;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.engine.VariantApi;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

/** Shared member labels for the preparation roster, match roster, HUD and replays. */
public final class RoomMembers {
    private RoomMembers() {}

    static List<ExternalBot> externalBots(MahjongTableBlockEntity table) {
        var state = table == null ? null : table.clientState();
        return state == null ? List.of() : state.snapshot().externalBots();
    }
    static Component name(TableRoomView room, int seat) {
        var player = room.seats().get(seat).participant();
        return player.id() == null ? Component.translatable("room.mchjong.empty") : name(player.name());
    }

    /**
     * Companions are recorded under their entity name's translation key, including in replays, which do not mark
     * companions. Names with a client translation are translated; other names are shown as written.
     */
    @VariantApi
    public static Component name(String name) {
        return Language.getInstance().has(name) ? Component.translatable(name) : Component.literal(name);
    }

    static Component names(List<String> names) {
        var text = Component.empty();
        for (int i = 0; i < names.size(); i++) text.append(i == 0 ? "" : "  ").append(name(names.get(i)));
        return text;
    }
    /** A member's status, led by the seat's role when the rules give seats roles, otherwise by the drawn wind. */
    static Component status(TableRoomView room, List<ExternalBot> bots, int seat, Component role) {
        var state = room.seats().get(seat); var player = state.participant();
        if (player.id() == null) return Component.empty();
        var result = (player.bot() ? botName(room, bots, seat) : presence(state.presence())).copy();
        if (player.bot() && state.presence() != PlayerPresence.SEATED) result.append("  ").append(presence(state.presence()));
        if (player.ready()) result.append("  ").append(Component.translatable("ui.mchjong.ready"));
        if (role != null) result = Component.translatable("room.mchjong.member", role, result);
        else if (state.wind() >= 0) result = Component.translatable("room.mchjong.member", wind(state.wind()), result);
        if (seat == room.host()) result = Component.translatable("ui.mchjong.annotation", result, Component.translatable("room.mchjong.host.short"));
        return result;
    }
    static Component botName(TableRoomView room, List<ExternalBot> externalBots, int seat) {
        var state = room.seats().get(seat);
        if (state.participant().externalBotId() != null) return externalBots.stream()
            .filter(bot -> bot.id().equals(state.participant().externalBotId()))
            .findFirst().<Component>map(bot -> Component.literal(bot.name()))
            .orElse(Component.literal(state.participant().externalBotId()));
        return Component.translatable(state.participant().difficulty().translationKey());
    }

    static Component wind(int wind) {
        return Component.translatable(wind < 0 ? "room.mchjong.wind_unknown"
            : "wind.mchjong." + new String[]{"east", "south", "west", "north"}[wind]);
    }

    static Component presence(PlayerPresence presence) {
        if (presence == null) return Component.translatable("room.mchjong.empty");
        return Component.translatable(presenceKey(presence));
    }

    private static String presenceKey(PlayerPresence presence) {
        return switch (presence) {
            case SEATED -> "room.mchjong.present";
            case AWAY -> "room.mchjong.away";
            case DISCONNECTED -> "room.mchjong.disconnected";
        };
    }

}
