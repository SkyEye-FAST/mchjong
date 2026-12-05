package top.skyeyefast.mchjong.client;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.joml.Quaternionf;
import top.skyeyefast.mchjong.world.SeatEntity;

/**
 * Faces that fill their square. Online players show their skin's face from Minecraft's player list and offline players
 * resolve their skin asynchronously from their UUID; a companion seated at a table shows the head of her own current
 * model, rendered from her entity; practice bots have a drawn portrait.
 */
final class PlayerPortrait {
    /** A computer player is a mahjong tile with a face, drawn as an image. */
    private static final ResourceLocation BOT = top.skyeyefast.mchjong.platform.ResourceIds.of("mchjong", "textures/gui/sprites/portrait/bot.png");
    private static final long RETRY_MILLIS = 60_000L;
    private static final Map<UUID, ResourceLocation> SKINS = new ConcurrentHashMap<>();
    private static final Set<UUID> FETCHING = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Long> FAILED = new ConcurrentHashMap<>();
    private PlayerPortrait() {}

    static int draw(GuiGraphics graphics, top.skyeyefast.mchjong.engine.TableParticipant player, int x, int y, int size) {
        return draw(graphics, player, x, y, size, 1);
    }

    static int draw(GuiGraphics graphics, top.skyeyefast.mchjong.engine.TableParticipant player, int x, int y, int size, float alpha) {
        if (player.id() == null) return 0;
        return draw(graphics, player.id(), player.entityBot(), player.bot(), player.name(), x, y, size, alpha);
    }

    static int draw(GuiGraphics graphics, UUID id, boolean entityBot, boolean bot, String name, int x, int y, int size) {
        return draw(graphics, id, entityBot, bot, false, name, x, y, size, 1);
    }

    static int draw(GuiGraphics graphics, UUID id, boolean entityBot, boolean bot, String name, int x, int y, int size, float alpha) {
        return draw(graphics, id, entityBot, bot, false, name, x, y, size, alpha);
    }

    // Replays do not mark companions, so replay bot plates fall back to seated companion lookup by name.
    static int drawReplay(GuiGraphics graphics, UUID id, boolean bot, String name, int x, int y, int size) {
        return draw(graphics, id, false, bot, true, name, x, y, size, 1);
    }

    private static int draw(GuiGraphics graphics, UUID id, boolean entityBot, boolean bot, boolean companionFallback,
                            String name, int x, int y, int size, float alpha) {
        if (graphics != null && alpha > 0.03f) {
            if (entityBot) {
                graphics.fill(x, y, x + size, y + size, MahjongUi.fade(MahjongUi.INPUT, alpha));
                var companion = seatedCompanion(name);
                if (companion != null) head(graphics, companion, x, y, size);
            } else if (bot) {
                var companion = companionFallback ? seatedCompanion(name) : null;
                if (companion != null) {
                    graphics.fill(x, y, x + size, y + size, MahjongUi.fade(MahjongUi.INPUT, alpha));
                    head(graphics, companion, x, y, size);
                } else {
                    if (alpha < 1) {
                        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
                        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
                        graphics.setColor(1, 1, 1, alpha);
                    }
                    graphics.blit(BOT, x, y, size, size, 0, 0, 16, 16, 16, 16);
                    if (alpha < 1) {
                        graphics.setColor(1, 1, 1, 1);
                        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
                    }
                }
            } else {
                var texture = resolveSkin(id, name);
                if (alpha < 1) {
                    com.mojang.blaze3d.systems.RenderSystem.enableBlend();
                    com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
                    graphics.setColor(1, 1, 1, alpha);
                }
                PlayerFaceRenderer.draw(graphics, texture, x, y, size);
                if (alpha < 1) {
                    graphics.setColor(1, 1, 1, 1);
                    com.mojang.blaze3d.systems.RenderSystem.disableBlend();
                }
            }
        }
        return size + 4;
    }

    private static ResourceLocation resolveSkin(UUID id, String name) {
        var minecraft = Minecraft.getInstance();
        var connection = minecraft.getConnection();
        if (connection != null) {
            var info = id != null ? connection.getPlayerInfo(id) : null;
            if (info == null && name != null) info = connection.getPlayerInfo(name);
            if (info != null) return info.getSkinLocation();
        }
        if (id == null) return DefaultPlayerSkin.getDefaultSkin();
        var cached = SKINS.get(id);
        if (cached != null) return cached;
        Long failedAt = FAILED.get(id);
        if ((failedAt == null || Util.getMillis() - failedAt >= RETRY_MILLIS) && FETCHING.add(id)) {
            Util.backgroundExecutor().execute(() -> fetchSkin(minecraft, id, name));
        }
        return DefaultPlayerSkin.getDefaultSkin(id);
    }

    private static void fetchSkin(Minecraft minecraft, UUID id, String name) {
        try {
            var service = minecraft.getMinecraftSessionService();
            var profile = service == null ? null
                : service.fillProfileProperties(new com.mojang.authlib.GameProfile(id, name == null ? "" : name), false);
            if (profile == null || !service.getTextures(profile, false).containsKey(com.mojang.authlib.minecraft.MinecraftProfileTexture.Type.SKIN)) {
                FAILED.put(id, Util.getMillis());
                FETCHING.remove(id);
                return;
            }
            minecraft.execute(() -> {
                try {
                    minecraft.getSkinManager().registerSkins(profile, (type, texture, ignored) -> {
                        if (type == com.mojang.authlib.minecraft.MinecraftProfileTexture.Type.SKIN) {
                            SKINS.putIfAbsent(id, texture);
                            FAILED.remove(id);
                            FETCHING.remove(id);
                        }
                    }, false);
                } catch (RuntimeException ignored) {
                    FAILED.put(id, Util.getMillis());
                    FETCHING.remove(id);
                }
            });
        } catch (RuntimeException ignored) {
            FAILED.put(id, Util.getMillis());
            FETCHING.remove(id);
        }
    }

    /**
     * The seated, non-player entity recorded under {@code name}: tables record a companion by the translation key of
     * her name, or the name itself when it has none. The nearest match wins.
     */
    private static LivingEntity seatedCompanion(String name) {
        var minecraft = Minecraft.getInstance();
        if (minecraft.level == null || name == null || name.isEmpty()) return null;
        LivingEntity found = null;
        double nearest = Double.MAX_VALUE;
        for (var entity : minecraft.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || living instanceof Player || !(living.getVehicle() instanceof SeatEntity)) continue;
            var display = living.getName();
            // Lobbies pass the recorded translation key; results and replays pass the translated name.
            if (!(display.getContents() instanceof TranslatableContents translated && translated.getKey().equals(name))
                && !display.getString().equals(name)) continue;
            double distance = minecraft.player == null ? 0 : living.distanceToSqr(minecraft.player);
            if (distance < nearest) { nearest = distance; found = living; }
        }
        return found;
    }

    /** The entity's head, facing the viewer and cut to the square, with its face filling the square. */
    private static void head(GuiGraphics graphics, LivingEntity entity, int x, int y, int size) {
        float body = entity.yBodyRot, yaw = entity.getYRot(), pitch = entity.getXRot(), head = entity.yHeadRot, headBefore = entity.yHeadRotO;
        entity.yBodyRot = 180;
        entity.setYRot(180);
        entity.setXRot(0);
        entity.yHeadRot = 180;
        entity.yHeadRotO = 180;
        float scale = size * 1.9f;
        MahjongUi.scissor(graphics, x, y, x + size, y + size);
        InventoryScreen.renderEntityInInventory(graphics, Math.round(x + size / 2f),
            Math.round(y + size * 0.07f + entity.getEyeHeight() * scale), Math.round(scale),
            new Quaternionf().rotateZ((float) Math.PI), null, entity);
        graphics.disableScissor();
        entity.yBodyRot = body;
        entity.setYRot(yaw);
        entity.setXRot(pitch);
        entity.yHeadRot = head;
        entity.yHeadRotO = headBefore;
    }
}
