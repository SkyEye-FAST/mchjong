package top.skyeyefast.mchjong.compat.create;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import com.simibubi.create.api.behaviour.display.DisplaySource;
import com.simibubi.create.api.registry.CreateRegistries;
import com.simibubi.create.content.redstone.displayLink.DisplayLinkContext;
import com.simibubi.create.content.redstone.displayLink.source.NumericSingleLineDisplaySource;
import com.simibubi.create.content.redstone.displayLink.source.ValueListDisplaySource;
import com.simibubi.create.content.redstone.displayLink.target.DisplayTargetStats;
import com.simibubi.create.foundation.gui.ModularGuiLineBuilder;
import net.createmod.catnip.data.IntAttached;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.apache.commons.lang3.mutable.MutableInt;
import top.skyeyefast.mchjong.world.MahjongContent;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity.MonitorReading;
import top.skyeyefast.mchjong.world.MatchMonitorBlockEntity;

/** Optional Create display sources bound to {@link MahjongContent#MATCH_MONITOR}. */
public final class CreateDisplaySources {
    private static final int REFRESH_TICKS = 20;
    private static final DeferredRegister<DisplaySource> DISPLAY_SOURCES =
        DeferredRegister.create(CreateRegistries.DISPLAY_SOURCE, MahjongContent.MOD_ID);

    public static final DeferredHolder<DisplaySource, MatchPointsSource> MATCH_POINTS =
        DISPLAY_SOURCES.register("match_points", MatchPointsSource::new);
    public static final DeferredHolder<DisplaySource, MatchRoundSource> MATCH_ROUND =
        DISPLAY_SOURCES.register("match_round", MatchRoundSource::new);
    public static final DeferredHolder<DisplaySource, LastHandSource> LAST_HAND =
        DISPLAY_SOURCES.register("last_hand", LastHandSource::new);
    public static final DeferredHolder<DisplaySource, WallTilesSource> WALL_TILES =
        DISPLAY_SOURCES.register("wall_tiles", WallTilesSource::new);
    public static final DeferredHolder<DisplaySource, SeatedPlayersSource> SEATED_PLAYERS =
        DISPLAY_SOURCES.register("seated_players", SeatedPlayersSource::new);

    private CreateDisplaySources() {}

    static void register(IEventBus bus) {
        DISPLAY_SOURCES.register(bus);
        bus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(() -> {
            DisplaySource.BY_BLOCK.add(MahjongContent.MATCH_MONITOR, MATCH_POINTS.get());
            DisplaySource.BY_BLOCK.add(MahjongContent.MATCH_MONITOR, MATCH_ROUND.get());
            DisplaySource.BY_BLOCK.add(MahjongContent.MATCH_MONITOR, LAST_HAND.get());
            DisplaySource.BY_BLOCK.add(MahjongContent.MATCH_MONITOR, WALL_TILES.get());
            DisplaySource.BY_BLOCK.add(MahjongContent.MATCH_MONITOR, SEATED_PLAYERS.get());
        }));
    }

    private static MonitorReading reading(DisplayLinkContext context) {
        return context.getSourceBlockEntity() instanceof MatchMonitorBlockEntity monitor ? monitor.reading() : null;
    }

    private static boolean hasMatch(MonitorReading reading) {
        return reading != null && (reading.signals().playing() || reading.signals().finished());
    }

    /** Companions are recorded under their entity name's translation key, as on the client's room list. */
    private static MutableComponent participantName(String name) {
        return Language.getInstance().has(name) ? Component.translatable(name) : Component.literal(name);
    }

    private static int clampInt(long value) {
        return (int) Math.clamp(value, Integer.MIN_VALUE, Integer.MAX_VALUE);
    }

    private static IntStream sortedSeats(List<Long> values, int count, int limit) {
        return IntStream.range(0, count).boxed()
            .sorted(Comparator.comparingLong((Integer seat) -> values.get(seat)).reversed()
                .thenComparingInt(Integer::intValue))
            .limit(Math.max(0, limit))
            .mapToInt(Integer::intValue);
    }

    /** Create sizes the flap value column from the largest value's digits; a shown sign needs one digit more. */
    private static int flapWidth(int value, boolean plusSign) {
        long digits = Math.abs((long) value);
        return (int) Math.min(Integer.MAX_VALUE, value < 0 || plusSign && value > 0 ? digits * 10 : digits);
    }

    public static final class MatchPointsSource extends ValueListDisplaySource {
        @Override public int getPassiveRefreshTicks() { return REFRESH_TICKS; }
        @Override protected boolean valueFirst() { return false; }
        @Override protected boolean shortenNumbers(DisplayLinkContext context) { return false; }
        @Override public void initConfigurationWidgets(DisplayLinkContext context, ModularGuiLineBuilder builder, boolean isFirstLine) {}

        @Override protected Stream<IntAttached<MutableComponent>> provideEntries(DisplayLinkContext context, int maxRows) {
            MonitorReading reading = reading(context);
            if (!hasMatch(reading)) return Stream.empty();
            List<Long> points = reading.signals().points();
            List<String> names = reading.names();
            int count = Math.min(points.size(), names.size());
            return sortedSeats(points, count, maxRows)
                .mapToObj(seat -> IntAttached.with(clampInt(points.get(seat)), participantName(names.get(seat))));
        }

        @Override public List<List<MutableComponent>> provideFlapDisplayText(DisplayLinkContext context, DisplayTargetStats stats) {
            MutableInt max = new MutableInt(0);
            context.flapDisplayContext = max;
            return provideEntries(context, stats.maxRows()).map(entry -> {
                max.setValue(Math.max(max.intValue(), flapWidth(entry.getFirst(), false)));
                return createComponentsFromEntry(context, entry);
            }).toList();
        }
    }

    public static final class MatchRoundSource extends DisplaySource {
        @Override public int getPassiveRefreshTicks() { return REFRESH_TICKS; }

        @Override public List<MutableComponent> provideText(DisplayLinkContext context, DisplayTargetStats stats) {
            MonitorReading reading = reading(context);
            List<MutableComponent> lines;
            if (!hasMatch(reading)) {
                lines = List.of(Component.translatable("monitor.mchjong.display.no_match"));
            } else {
                Component caption = reading.roundCaption();
                MutableComponent remaining = Component.translatable("monitor.mchjong.display.tiles_remaining",
                    reading.signals().remaining());
                lines = caption == null ? List.of(remaining) : List.of(caption.copy(), remaining);
            }
            if (context.getTargetBlockEntity() instanceof LecternBlockEntity && lines.size() > 1) {
                MutableComponent page = lines.getFirst().copy();
                for (int i = 1; i < lines.size(); i++) page.append("\n").append(lines.get(i));
                return List.of(page);
            }
            return lines;
        }
    }

    public static final class LastHandSource extends ValueListDisplaySource {
        @Override public int getPassiveRefreshTicks() { return REFRESH_TICKS; }
        @Override protected boolean valueFirst() { return false; }
        @Override protected boolean shortenNumbers(DisplayLinkContext context) { return false; }
        @Override public void initConfigurationWidgets(DisplayLinkContext context, ModularGuiLineBuilder builder, boolean isFirstLine) {}

        @Override protected Stream<IntAttached<MutableComponent>> provideEntries(DisplayLinkContext context, int maxRows) {
            MonitorReading reading = reading(context);
            if (!hasMatch(reading) || reading.lastHandChanges().isEmpty()) return Stream.empty();
            List<Long> changes = reading.lastHandChanges();
            List<String> names = reading.names();
            int count = Math.min(changes.size(), names.size());
            return sortedSeats(changes, count, maxRows)
                .mapToObj(seat -> IntAttached.with(clampInt(changes.get(seat)), participantName(names.get(seat))));
        }

        @Override protected List<MutableComponent> createComponentsFromEntry(DisplayLinkContext context, IntAttached<MutableComponent> entry) {
            int change = entry.getFirst();
            MutableComponent name = entry.getSecond().append(WHITESPACE);
            String formatted = change > 0 ? "+" + change : String.valueOf(change);
            MutableComponent value = Component.literal(formatted).append(WHITESPACE);
            return Arrays.asList(name, value);
        }

        @Override public List<List<MutableComponent>> provideFlapDisplayText(DisplayLinkContext context, DisplayTargetStats stats) {
            MutableInt max = new MutableInt(0);
            context.flapDisplayContext = max;
            return provideEntries(context, stats.maxRows()).map(entry -> {
                max.setValue(Math.max(max.intValue(), flapWidth(entry.getFirst(), true)));
                return createComponentsFromEntry(context, entry);
            }).toList();
        }
    }

    public static final class WallTilesSource extends NumericSingleLineDisplaySource {
        @Override public int getPassiveRefreshTicks() { return REFRESH_TICKS; }
        @Override protected boolean allowsLabeling(DisplayLinkContext context) { return true; }

        @Override protected MutableComponent provideLine(DisplayLinkContext context, DisplayTargetStats stats) {
            MonitorReading reading = reading(context);
            if (!hasMatch(reading)) return EMPTY_LINE;
            return Component.literal(String.valueOf(reading.signals().remaining()));
        }
    }

    public static final class SeatedPlayersSource extends NumericSingleLineDisplaySource {
        @Override public int getPassiveRefreshTicks() { return REFRESH_TICKS; }
        @Override protected boolean allowsLabeling(DisplayLinkContext context) { return true; }

        @Override protected MutableComponent provideLine(DisplayLinkContext context, DisplayTargetStats stats) {
            // Unlike the other sources, the seat count also matters in the lobby while players gather.
            MonitorReading reading = reading(context);
            return reading == null ? EMPTY_LINE : Component.literal(String.valueOf(reading.signals().seated()));
        }
    }
}
