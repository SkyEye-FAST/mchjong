package top.skyeyefast.mchjong.smoke;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import vazkii.patchouli.api.PatchouliConfigAccess.TextOverflowMode;
import vazkii.patchouli.client.book.BookContents;
import vazkii.patchouli.client.book.BookEntry;
import vazkii.patchouli.client.book.gui.GuiBookEntry;
import vazkii.patchouli.common.book.BookRegistry;

/** Opens each selected handbook spread in a real client and checks the layout it renders. */
final class HandbookCheck {
    private static final Logger LOG = LoggerFactory.getLogger("mchjong-handbook");
    private static final Identifier BOOK = Identifier.fromNamespaceAndPath("mchjong", "guide");
    private static final List<String> BOOK_LOCALES = List.of("en_us", "ja_jp", "zh_cn", "zh_tw");

    private record Spread(BookEntry entry, int page) {}

    private final Path output = Path.of(System.getProperty("mchjong.handbook.output"));
    private final boolean screenshots = Boolean.getBoolean("mchjong.handbook.screenshots");
    private final List<String> selection = property("entries", "all");
    private final List<String> locales = property("locales", String.join(",", BOOK_LOCALES));
    private final List<String> summary = new ArrayList<>();
    private final List<String> issues = new ArrayList<>();
    private final List<Spread> spreads = new ArrayList<>();

    private boolean started, finished, rendered;
    private int ticks, localeIndex, nextSpread;
    private String locale;
    private Set<String> localizedKeys;
    private CompletableFuture<Void> reload;
    private CompletableFuture<Void> screenshot;
    private GuiBookEntry openScreen;

    void start() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(Minecraft client) {
        if (finished) return;
        try {
            if (++ticks > 12_000) throw new IllegalStateException("Handbook check timed out");
            if (!started) {
                if (client.screen instanceof AccessibilityOnboardingScreen onboarding) onboarding.onClose();
                if (client.screen instanceof TitleScreen) {
                    started = true;
                    if (!BOOK_LOCALES.containsAll(locales)) throw new IllegalArgumentException("Unknown handbook locale: " + locales);
                    client.options.guiScale().set(2);
                    client.resizeGui();
                    FabricSmoke.createWorld(client, "handbook-check-" + System.currentTimeMillis(), "MChjong handbook check");
                }
                return;
            }
            if (client.player == null || client.getSingleplayerServer() == null) return;
            if (screenshot != null) {
                if (!screenshot.isDone()) return;
                screenshot.join();
                screenshot = null;
            }
            if (openScreen != null) {
                if (client.screen != openScreen) throw new IllegalStateException("The handbook screen closed before capture");
                if (!rendered) return;
                screenshot = capture(client, spreads.get(nextSpread - 1));
                openScreen = null;
                return;
            }
            if (reload != null) {
                if (!reload.isDone()) return;
                reload.join();
                reload = null;
                prepareLocale(client);
            }
            while (nextSpread < spreads.size()) {
                inspectSpread(client, spreads.get(nextSpread++));
                if (screenshots) return;
            }
            if (localeIndex == locales.size()) {
                finish(client);
                return;
            }
            client.setScreen(null);
            locale = locales.get(localeIndex++);
            client.options.languageCode = locale;
            client.getLanguageManager().setSelected(locale);
            reload = client.reloadResourcePacks();
        } catch (Throwable failure) {
            LOG.error("Handbook check failed", failure);
            issues.add("ERROR\t" + failure);
            finish(client);
        }
    }

    private void prepareLocale(Minecraft client) throws IOException {
        var book = Objects.requireNonNull(BookRegistry.INSTANCE.books.get(BOOK), "Patchouli did not load " + BOOK);
        if (book.getContents().isErrored()) throw new IllegalStateException("Patchouli could not load " + BOOK, book.getContents().getException());
        if (book.overflowMode != TextOverflowMode.OVERFLOW)
            throw new IllegalStateException("The handbook must keep its OVERFLOW mode to measure all lines at native size");

        localizedKeys = new HashSet<>();
        // Minecraft loads English as a fallback. Only load the selected locale here to detect missing keys.
        var lang = Identifier.fromNamespaceAndPath(BOOK.getNamespace(), "lang/" + locale + ".json");
        for (var resource : client.getResourceManager().getResourceStack(lang)) {
            try (var reader = resource.openAsReader()) {
                for (var entry : JsonParser.parseReader(reader).getAsJsonObject().entrySet()) {
                    if (entry.getValue().getAsString().isBlank()) localizedKeys.remove(entry.getKey());
                    else localizedKeys.add(entry.getKey());
                }
            }
        }

        var entries = select(book.getContents());
        if (entries.isEmpty()) throw new IllegalArgumentException("No handbook entries match " + selection);
        spreads.clear();
        nextSpread = 0;
        int pages = 0;
        for (BookEntry entry : entries) {
            int count = entry.getPages().size();
            pages += count;
            for (int page = 0; page < count; page += 2) spreads.add(new Spread(entry, page));
        }
        String counts = locale + "\t" + entries.size() + " entries\t" + pages + " pages";
        summary.add(counts);
        LOG.info("Checking {}", counts);
    }

    private List<BookEntry> select(BookContents book) {
        if (selection.equals(List.of("all")))
            return book.entries.values().stream().sorted(Comparator.comparing(BookEntry::getId)).toList();
        var ids = selection.stream().map(id -> Identifier.parse(id.contains(":") ? id : BOOK.getNamespace() + ":" + id)).toList();
        if (ids.size() == 1 && book.categories.containsKey(ids.getFirst()))
            return book.entries.values().stream().filter(entry -> entry.getCategory().getId().equals(ids.getFirst()))
                .sorted(Comparator.comparing(BookEntry::getId)).toList();
        return ids.stream().map(id -> {
            var entry = book.entries.get(id);
            if (entry == null) throw new IllegalArgumentException("Unknown handbook entry: " + id);
            return entry;
        }).toList();
    }

    private void inspectSpread(Minecraft client, Spread spread) {
        var entry = spread.entry();
        var screen = new GuiBookEntry(entry.getBook(), entry, spread.page() / 2);
        client.setScreen(screen);
        var pages = entry.getPages();
        for (int page = spread.page(); page < Math.min(spread.page() + 2, pages.size()); page++) {
            for (var text : HandbookLayout.inspect(pages, page)) {
                String key = text.key();
                String location = locale + "\t" + entry.getId() + "\t" + page + "\t" + (key.isEmpty() ? "(literal text)" : key);
                if (!key.isEmpty() && !localizedKeys.contains(key)) issues.add("MISSING\t" + location + "\t-");
                if (text.overflowLines() > 0) issues.add("OVERFLOW\t" + location + "\t" + text.overflowLines());
            }
        }
        if (screenshots) {
            rendered = false;
            openScreen = screen;
            ScreenEvents.afterExtract(screen).register((gui, graphics, mouseX, mouseY, tickDelta) -> rendered = true);
        }
    }

    private CompletableFuture<Void> capture(Minecraft client, Spread spread) throws IOException {
        var id = spread.entry().getId();
        var folder = output.resolve("screens").resolve(locale).resolve(id.getNamespace()).resolve(id.getPath());
        Files.createDirectories(folder);
        var done = new CompletableFuture<Void>();
        Screenshot.takeScreenshot(client.getMainRenderTarget(), image -> {
            try (image) {
                image.writeToFile(folder.resolve("pages-%03d.png".formatted(spread.page())));
                done.complete(null);
            } catch (IOException failure) {
                done.completeExceptionally(failure);
            }
        });
        return done;
    }

    private void finish(Minecraft client) {
        finished = true;
        try {
            Files.createDirectories(output);
            var report = new ArrayList<String>();
            report.add(issues.isEmpty() ? "PASS" : "FAIL");
            report.addAll(summary);
            report.add(issues.size() + " issues");
            report.add("Result\tLocale\tEntry\tPage index (zero-based)\tText key\tOverflow lines");
            report.addAll(issues);
            Files.write(output.resolve("report.txt"), report);
            LOG.info("Handbook check {} with {} issues. See {}/report.txt", report.getFirst(), issues.size(), output);
        } catch (IOException failure) {
            LOG.error("Cannot write the handbook check report", failure);
        }
        client.stop();
    }

    private static List<String> property(String name, String fallback) {
        return Arrays.stream(System.getProperty("mchjong.handbook." + name, fallback).split(",", -1))
            .map(String::strip).distinct().toList();
    }
}
