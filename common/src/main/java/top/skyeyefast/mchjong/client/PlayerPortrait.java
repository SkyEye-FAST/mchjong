package top.skyeyefast.mchjong.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.world.SeatEntity;

/**
 * Faces that fill their square. Players show their skin's face from Minecraft's player list; a companion seated at a
 * table shows the head of her own current model, rendered from her entity; practice bots have a drawn portrait.
 */
final class PlayerPortrait {
    /** A computer player is a mahjong tile with a face, drawn as an image. */
    private static final Identifier BOT = Identifier.fromNamespaceAndPath("mchjong", "portrait/bot");
    private PlayerPortrait() {}

    static int draw(GuiGraphicsExtractor graphics, RiichiView.Seat player, int x, int y, int size) {
        if (!player.occupied()) return 0;
        return draw(graphics, player.entityBot(), player.bot(), player.name(), x, y, size);
    }

    static int draw(GuiGraphicsExtractor graphics, top.skyeyefast.mchjong.engine.TableParticipant player, int x, int y, int size) {
        return draw(graphics, player, x, y, size, 1);
    }

    static int draw(GuiGraphicsExtractor graphics, top.skyeyefast.mchjong.engine.TableParticipant player, int x, int y, int size, float alpha) {
        if (player.id() == null) return 0;
        return draw(graphics, player.entityBot(), player.bot(), player.name(), x, y, size, alpha);
    }

    static int draw(GuiGraphicsExtractor graphics, boolean entityBot, boolean bot, String name, int x, int y, int size) {
        return draw(graphics, entityBot, bot, name, x, y, size, 1);
    }

    static int draw(GuiGraphicsExtractor graphics, boolean entityBot, boolean bot, String name, int x, int y, int size, float alpha) {
        if (graphics != null && alpha > 0.03f) {
            if (entityBot) {
                graphics.fill(x, y, x + size, y + size, MahjongUi.fade(MahjongUi.INPUT, alpha));
                var companion = seatedCompanion(name);
                if (companion != null) head(graphics, companion, x, y, size);
            } else if (bot) {
                // Replays do not mark companions, so a computer player seated as a companion still shows her face.
                var companion = seatedCompanion(name);
                if (companion != null) {
                    graphics.fill(x, y, x + size, y + size, MahjongUi.fade(MahjongUi.INPUT, alpha));
                    head(graphics, companion, x, y, size);
                } else graphics.blitSprite(RenderPipelines.GUI_TEXTURED, BOT, x, y, size, size, alpha);
            } else {
                var connection = Minecraft.getInstance().getConnection();
                var info = connection == null ? null : connection.getPlayerInfo(name);
                PlayerFaceExtractor.extractRenderState(graphics, info == null ? DefaultPlayerSkin.getDefaultSkin() : info.getSkin(),
                    x, y, size, MahjongUi.fade(0xffffffff, alpha));
            }
        }
        return size + 4;
    }

    /**
     * The seated, non-player entity recorded under {@code name}: tables record a companion by the translation key of
     * her name, or the name itself when it has none. The nearest match wins.
     */
    private static LivingEntity seatedCompanion(String name) {
        var minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return null;
        LivingEntity found = null;
        double nearest = Double.MAX_VALUE;
        for (var entity : minecraft.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || living instanceof Player || !(living.getVehicle() instanceof SeatEntity)) continue;
            var display = living.getName();
            // Lobbies pass the recorded translation key; results and replays pass the translated name.
            String recorded = display.getContents() instanceof TranslatableContents translated ? translated.getKey() : display.getString();
            if (!recorded.equals(name) && !display.getString().equals(name)) continue;
            double distance = minecraft.player == null ? 0 : living.distanceToSqr(minecraft.player);
            if (distance < nearest) { nearest = distance; found = living; }
        }
        return found;
    }

    /** The entity's head, facing the viewer and cut to the square, with its face filling the square. */
    private static void head(GuiGraphicsExtractor graphics, LivingEntity entity, int x, int y, int size) {
        float body = entity.yBodyRot, yaw = entity.getYRot(), pitch = entity.getXRot(), head = entity.yHeadRot, headBefore = entity.yHeadRotO;
        entity.yBodyRot = 180;
        entity.setYRot(180);
        entity.setXRot(0);
        entity.yHeadRot = 180;
        entity.yHeadRotO = 180;
        try {
            var state = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity).createRenderState(entity, 1);
            state.shadowPieces.clear();
            state.outlineColor = 0;
            if (state instanceof net.minecraft.client.renderer.entity.state.LivingEntityRenderState living) {
                living.bodyRot = 180;
                living.yRot = 0;
                living.xRot = 0;
                living.boundingBoxWidth /= living.scale;
                living.boundingBoxHeight /= living.scale;
                living.scale = 1;
            }
            var a = graphics.pose().transformPosition(new org.joml.Vector2f(x, y));
            var b = graphics.pose().transformPosition(new org.joml.Vector2f(x + size, y + size));
            int x0 = Math.round(Math.min(a.x, b.x)), y0 = Math.round(Math.min(a.y, b.y));
            int x1 = Math.round(Math.max(a.x, b.x)), y1 = Math.round(Math.max(a.y, b.y));
            float scale = Math.max(1f, (x1 - x0) * 1.9f);
            MahjongUi.scissor(graphics, x, y, x + size, y + size);
            graphics.entity(state, scale, new Vector3f(0, entity.getEyeHeight() - (y1 - y0) * 0.43f / scale, 0),
                new Quaternionf().rotateZ((float) Math.PI), null, x0, y0, x1, y1);
            graphics.disableScissor();
        } finally {
            entity.yBodyRot = body;
            entity.setYRot(yaw);
            entity.setXRot(pitch);
            entity.yHeadRot = head;
            entity.yHeadRotO = headBefore;
        }
    }
}
