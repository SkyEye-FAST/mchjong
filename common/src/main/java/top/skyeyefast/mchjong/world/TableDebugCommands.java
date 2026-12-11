package top.skyeyefast.mchjong.world;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.BooleanArgument;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.LongArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.suggestions.SuggestLiteralString;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import top.skyeyefast.mchjong.engine.FreePlayDefinition;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.TableDebugSettings;
import top.skyeyefast.mchjong.engine.VariantDefinitions;

/** Operator controls scoped to the running Minecraft server. */
public final class TableDebugCommands {
    private static final Map<MinecraftServer, TableDebugSettings> SETTINGS = new WeakHashMap<>();

    /** Creates seated companions; the Touhou Little Maid integration registers it when that mod loads. */
    public interface CompanionSpawner {
        boolean spawn(EntityType<?> type, MahjongTableBlockEntity table, ServerPlayer owner, List<Integer> seats);
    }

    private static CompanionSpawner companionSpawner;

    private TableDebugCommands() {}

    public static void registerCompanionSpawner(CompanionSpawner spawner) { companionSpawner = spawner; }

    static TableDebugSettings settings(MinecraftServer server) {
        return SETTINGS.computeIfAbsent(server, ignored -> new TableDebugSettings());
    }

    static LiteralArgumentBuilder<CommandSourceStack> commands() {
        return Commands.literal("debug").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
            .then(toggle("autoplay", (settings, value) -> settings.autoplay = value))
            .then(toggle("clock", (settings, value) -> settings.clock = value))
            .then(toggle("unattended", (settings, value) -> settings.unattended = value))
            .then(milliseconds("pace", 720_000, (settings, value) -> settings.paceMillis = value))
            .then(milliseconds("resultDelay", 10_000, (settings, value) -> settings.resultDelayMillis = value))
            .then(Commands.literal("seed")
                .then(Commands.literal("off").executes(context -> seed(context.getSource(), null)))
                .then(Commands.argument("seed", LongArgument.longArg()).executes(context ->
                    seed(context.getSource(), LongArgument.getLong(context, "seed")))))
            .then(Commands.literal("status").executes(context -> {
                var source = context.getSource();
                status(source);
                for (var table : MahjongTableBlockEntity.nearbyTables(source.getLevel(), source.getPosition()))
                    source.sendSuccess(table::debugStools, false);
                return 1;
            }).then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(context -> {
                var table = table(context);
                status(context.getSource());
                context.getSource().sendSuccess(table::debugStools, false);
                return 1;
            })))
            .then(Commands.literal("seat").then(Commands.argument("player", EntityArgument.player())
                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                    .executes(context -> seat(context, -1))
                    .then(Commands.argument("seat", StringArgument.word())
                        .suggests(SuggestLiteralString.suggestLiteral("south", "east", "north", "west", "0", "1", "2", "3"))
                        .executes(context -> seat(context, seatIndex(StringArgument.getString(context, "seat"))))))))
            .then(Commands.literal("companions").then(Commands.argument("pos", BlockPosArgument.blockPos())
                .then(Commands.argument("owner", EntityArgument.player())
                    .executes(context -> companions(context, 0))
                    .then(Commands.argument("count", IntegerArgument.integer(1, 3))
                        .executes(context -> companions(context, IntegerArgument.getInteger(context, "count")))))))
            .then(Commands.literal("start").then(Commands.argument("pos", BlockPosArgument.blockPos())
                .executes(context -> start(context, MahjongVariant.RIICHI, null))
                .then(Commands.argument("variant", StringArgument.word())
                    .suggests(new SuggestLiteralString(variantKeys()).toBrigadier())
                    .executes(context -> start(context, variant(context), null))
                    .then(Commands.argument("preset", StringArgument.word())
                        .suggests(SuggestionProviders.serverOnly((server, context, builder) -> SuggestionContext.suggest(presets(variant(context), true), builder)))
                        .executes(context -> start(context, variant(context), StringArgument.getString(context, "preset")))))))
            .then(Commands.literal("botmatch").then(Commands.argument("pos", BlockPosArgument.blockPos())
                .then(Commands.argument("variant", StringArgument.word())
                    .suggests(new SuggestLiteralString(botMatchVariantKeys()).toBrigadier())
                    .executes(context -> botmatch(context, null))
                    .then(Commands.argument("preset", StringArgument.word())
                        .suggests(SuggestionProviders.serverOnly((server, context, builder) -> SuggestionContext.suggest(presets(variant(context), false), builder)))
                        .executes(context -> botmatch(context, StringArgument.getString(context, "preset")))))))
            .then(Commands.literal("rig").then(Commands.argument("pos", BlockPosArgument.blockPos())
                .then(Commands.argument("scenario", StringArgument.word())
                    .suggests(new SuggestLiteralString(VariantDefinitions.debugRigs().stream()
                        .map(name -> name.toLowerCase(Locale.ROOT)).toList()).toBrigadier())
                    .executes(TableDebugCommands::rig))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> toggle(String name, BiConsumer<TableDebugSettings, Boolean> update) {
        return Commands.literal(name).then(Commands.argument("enabled", BooleanArgument.bool()).executes(context -> {
            var source = context.getSource();
            update.accept(settings(source.getServer()), BooleanArgument.getBool(context, "enabled"));
            return status(source);
        }));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> milliseconds(
            String name, int maximum, BiConsumer<TableDebugSettings, Integer> update) {
        return Commands.literal(name).then(Commands.argument("milliseconds", IntegerArgument.integer(0, maximum))
            .executes(context -> {
                var source = context.getSource();
                update.accept(settings(source.getServer()), IntegerArgument.getInteger(context, "milliseconds"));
                return status(source);
            }));
    }

    private static int seed(CommandSourceStack source, Long seed) {
        settings(source.getServer()).seed = seed;
        return status(source);
    }

    private static int status(CommandSourceStack source) {
        var settings = settings(source.getServer());
        source.sendSuccess(() -> Component.translatable("message.mchjong.debug_status",
            toggleValue(settings.autoplay), settings.paceMillis, settings.resultDelayMillis,
            toggleValue(settings.clock), toggleValue(settings.unattended),
            settings.seed == null ? toggleValue(false) : settings.seed.toString()), false);
        return 1;
    }

    private static Component toggleValue(boolean enabled) {
        return Component.translatable(enabled ? "options.on" : "options.off");
    }

    private static MahjongTableBlockEntity table(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var pos = BlockPosArgument.getLoadedBlockPos(context, "pos");
        if (!(context.getSource().getLevel().getBlockEntity(pos) instanceof MahjongTableBlockEntity table) || table.isRemoved())
            throw TableCommands.error("message.mchjong.table_unavailable");
        return table;
    }

    private static MahjongVariant variant(CommandContext<?> context) throws CommandSyntaxException {
        try {
            return MahjongVariant.valueOf(upper(StringArgument.getString(context, "variant")));
        } catch (IllegalArgumentException invalid) {
            throw TableCommands.error("message.mchjong.debug_variant");
        }
    }

    private static List<String> presets(MahjongVariant variant, boolean includeSanma) {
        return VariantDefinitions.debugPresets(variant, includeSanma).stream()
            .map(name -> name.toLowerCase(Locale.ROOT)).toList();
    }

    private static int botmatch(CommandContext<CommandSourceStack> context, String preset) throws CommandSyntaxException {
        var variant = variant(context);
        if (variant == FreePlayDefinition.FREE_PLAY)
            throw TableCommands.error("message.mchjong.debug_botmatch_unavailable");
        var table = table(context);
        table.startDebugBotMatch(variant, checkedPreset(variant, preset, false));
        var pos = table.getBlockPos();
        context.getSource().sendSuccess(() -> Component.translatable("message.mchjong.debug_botmatch",
            pos.getX(), pos.getY(), pos.getZ()), true);
        return 1;
    }

    private static String checkedPreset(MahjongVariant variant, String preset, boolean includeSanma) throws CommandSyntaxException {
        if (preset == null) return null;
        if (!presets(variant, includeSanma).contains(preset.toLowerCase(Locale.ROOT)))
            throw TableCommands.error("message.mchjong.debug_preset");
        return upper(preset);
    }

    private static int seatIndex(String selector) throws CommandSyntaxException {
        for (int seat = 0; seat < TableGeometry.SIDES.length; seat++)
            if (TableGeometry.SIDES[seat].getName().equalsIgnoreCase(selector) || Integer.toString(seat).equals(selector))
                return seat;
        throw TableCommands.error("message.mchjong.debug_seat_selector");
    }

    private static int seat(CommandContext<CommandSourceStack> context, int requested) throws CommandSyntaxException {
        var player = EntityArgument.getPlayer(context, "player");
        var table = table(context);
        table.debugSeat(player, requested);
        context.getSource().sendSuccess(table::debugStools, true);
        return 1;
    }

    private static int companions(CommandContext<CommandSourceStack> context, int requested) throws CommandSyntaxException {
        if (companionSpawner == null) throw TableCommands.error("message.mchjong.debug_companion_missing");
        var id = Identifier.fromNamespaceAndPath("touhou_little_maid", "maid");
        var type = BuiltInRegistries.ENTITY_TYPE.getOptional(id)
            .orElseThrow(() -> TableCommands.error("message.mchjong.debug_companion_missing"));
        var table = table(context);
        var owner = EntityArgument.getPlayer(context, "owner");
        var free = table.debugCompanionStools(owner);
        int count = requested == 0 ? free.size() : requested;
        if (count == 0 || count > free.size()) throw TableCommands.error("message.mchjong.debug_no_free_stool");
        if (!companionSpawner.spawn(type, table, owner, free.subList(0, count)))
            throw TableCommands.error("message.mchjong.debug_companion_spawn");
        context.getSource().sendSuccess(table::debugStools, true);
        return count;
    }

    private static int start(CommandContext<CommandSourceStack> context, MahjongVariant variant, String preset)
            throws CommandSyntaxException {
        var table = table(context);
        table.startDebugSeatedMatch(variant, checkedPreset(variant, preset, true));
        var pos = table.getBlockPos();
        context.getSource().sendSuccess(() -> Component.translatable("message.mchjong.debug_start",
            pos.getX(), pos.getY(), pos.getZ()), true);
        return 1;
    }

    private static int rig(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        String scenario = upper(StringArgument.getString(context, "scenario"));
        if (!VariantDefinitions.debugRigs().contains(scenario))
            throw TableCommands.error("message.mchjong.debug_scenario");
        var table = table(context);
        if (!table.queueDebugRig(scenario)) throw TableCommands.error("message.mchjong.debug_rig_rules");
        var pos = table.getBlockPos();
        var name = scenario.toLowerCase(Locale.ROOT);
        context.getSource().sendSuccess(() -> Component.translatable("message.mchjong.debug_rig",
            name, pos.getX(), pos.getY(), pos.getZ()), true);
        return 1;
    }

    private static String upper(String name) { return name.toUpperCase(Locale.ROOT); }

    private static List<String> variantKeys() {
        return MahjongVariant.values().stream().map(MahjongVariant::key).toList();
    }

    private static List<String> botMatchVariantKeys() {
        return MahjongVariant.values().stream()
            .filter(variant -> variant != FreePlayDefinition.FREE_PLAY)
            .map(MahjongVariant::key).toList();
    }
}
