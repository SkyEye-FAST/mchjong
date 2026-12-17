package top.skyeyefast.mchjong.client;

import com.mojang.math.Axis;
import java.util.Comparator;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.DyeColor;
import net.minecraft.resources.ResourceLocation;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.item.TileFacePreset;
import top.skyeyefast.mchjong.item.TileMaterial;

/** Tile faces use the same HD resource atlas as the physical tiles. */
public final class TileGui {
    private TileGui() {}

    public static void tile(GuiGraphics graphics, int tile, int x, int y, int width, boolean back, boolean sideways, boolean marked, TileFacePreset preset) {
        tile(graphics, tile, x, y, width, back, sideways, marked, false, preset, TileMaterial.BONE, null);
    }

    public static void tile(GuiGraphics graphics, int tile, int x, int y, int width, boolean back, boolean sideways,
                            boolean marked, boolean dimmed, TileFacePreset preset) {
        tile(graphics, tile, x, y, width, back, sideways, marked, dimmed, preset, TileMaterial.BONE, null);
    }

    public static void tile(GuiGraphics graphics, int tile, int x, int y, int width, boolean back, boolean sideways,
                            boolean marked, boolean dimmed, TileFacePreset preset, TileMaterial material, DyeColor dye) {
        tile(graphics, tile, x, y, width, back, sideways, marked, dimmed, preset, material, dye, TileBackPresets.DEFAULT);
    }
    public static void tile(GuiGraphics graphics, int tile, int x, int y, int width, boolean back, boolean sideways,
                            boolean marked, boolean dimmed, TileFacePreset preset, TileMaterial material, DyeColor dye,
                            ResourceLocation backPreset) {
        drawTile(graphics, tile, x, y, width, back, sideways, marked, dimmed, 0, preset, material, dye, backPreset);
    }

    static void tile(GuiGraphics graphics, int tile, int x, int y, int width, boolean back, boolean sideways,
                     boolean marked, boolean dimmed, TileFacePreset preset, TileAppearance appearance) {
        var style = appearance.of(tile);
        drawTile(graphics, tile, x, y, width, back, sideways, marked, dimmed, 0, preset, style.material(), style.back(), style.backPreset());
    }

    public static void tile3d(GuiGraphics graphics, int tile, int x, int y, int width, boolean back, boolean sideways,
                              boolean marked, boolean dimmed, int depth, TileFacePreset preset, TileMaterial material, DyeColor dye) {
        tile3d(graphics, tile, x, y, width, back, sideways, marked, dimmed, depth, preset, material, dye, TileBackPresets.DEFAULT);
    }
    public static void tile3d(GuiGraphics graphics, int tile, int x, int y, int width, boolean back, boolean sideways,
                              boolean marked, boolean dimmed, int depth, TileFacePreset preset, TileMaterial material, DyeColor dye,
                              ResourceLocation backPreset) {
        drawTile(graphics, tile, x, y, width, back, sideways, marked, dimmed, Math.max(1, depth), preset, material, dye, backPreset);
    }

    static void tile3d(GuiGraphics graphics, int tile, int x, int y, int width, boolean back, boolean sideways,
                       boolean marked, boolean dimmed, int depth, TileFacePreset preset, TileAppearance appearance) {
        var style = appearance.of(tile);
        drawTile(graphics, tile, x, y, width, back, sideways, marked, dimmed, Math.max(1, depth), preset, style.material(), style.back(), style.backPreset());
    }

    private static void drawTile(GuiGraphics graphics, int tile, int x, int y, int width, boolean back, boolean sideways,
                                 boolean marked, boolean dimmed, int depth, TileFacePreset preset, TileMaterial material, DyeColor dye,
                                 ResourceLocation backPreset) {
        drawTile(graphics, tile, x, y, width, back, sideways, marked, dimmed, depth, preset, material, dye, backPreset,
            tile < 0 || back ? -1 : TileMesh.face(tile), TileDimensions.LARGE);
    }

    static void tileArtwork(GuiGraphics graphics, int tile, int x, int y, int width, boolean back, boolean sideways,
                            boolean marked, boolean dimmed, int depth, TileFacePreset preset, TileMaterial material, DyeColor dye,
                            ResourceLocation backPreset, java.util.function.IntUnaryOperator artwork) {
        drawTile(graphics, tile, x, y, width, back, sideways, marked, dimmed, depth, preset, material, dye, backPreset,
            tile < 0 || back ? -1 : artwork.applyAsInt(tile), TileDimensions.LARGE);
    }

    static void tileArtwork(GuiGraphics graphics, int tile, int x, int y, int width, boolean back, boolean sideways,
                            boolean marked, boolean dimmed, int depth, TileFacePreset preset, TileMaterial material, DyeColor dye,
                            ResourceLocation backPreset, java.util.function.IntUnaryOperator artwork, TileDimensions dimensions) {
        drawTile(graphics, tile, x, y, width, back, sideways, marked, dimmed, depth, preset, material, dye, backPreset,
            tile < 0 || back ? -1 : artwork.applyAsInt(tile), dimensions);
    }

    static void tileArtwork(GuiGraphics graphics, int tile, int x, int y, int width, boolean back, boolean sideways,
                            boolean marked, boolean dimmed, int depth, TileFacePreset preset, TileAppearance appearance,
                            java.util.function.IntUnaryOperator artwork, TileDimensions dimensions) {
        var style = appearance.of(tile);
        drawTile(graphics, tile, x, y, width, back, sideways, marked, dimmed, depth, preset, style.material(), style.back(), style.backPreset(),
            tile < 0 || back ? -1 : artwork.applyAsInt(tile), dimensions);
    }

    private static void drawTile(GuiGraphics graphics, int tile, int x, int y, int width, boolean back, boolean sideways,
                                 boolean marked, boolean dimmed, int depth, TileFacePreset preset, TileMaterial material, DyeColor dye,
                                 ResourceLocation backPreset, int artwork, TileDimensions dimensions) {
        int height = Math.round(width * dimensions.ratio());
        int bodyColor = TileMesh.bodyColor(material, dye);
        int backColor = TileMesh.backColor(material, dye);
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        if (depth > 0) {
            int w = sideways ? height : width, h = sideways ? width : height;
            int backDepth = Math.max(1, depth / 3);
            int bodyDepth = depth - backDepth;
            if (bodyDepth > 0) blitTinted(graphics, TileRenderTypes.bodyTexture(material), 0, h, w, bodyDepth,
                16, net.minecraft.util.Mth.clamp(Math.round(16f * bodyDepth / Math.max(1, h)), 1, 16), shade(bodyColor, .92));
            blitTinted(graphics, TileRenderTypes.backTexture(material, dye), 0, h + depth - backDepth, w, backDepth,
                16, net.minecraft.util.Mth.clamp(Math.round(16f * backDepth / Math.max(1, h)), 1, 16), backColor);
        }
        if (sideways) {
            graphics.pose().translate(height, 0, 0);
            graphics.pose().mulPose(Axis.ZP.rotationDegrees(90));
        }
        if (back || tile < 0) {
            blitTinted(graphics, TileRenderTypes.backTexture(material, dye), 1, 1, width - 2, height - 2, 16, 16, backColor);
            graphics.blit(TileBackPresets.texture(backPreset), 1, 1, width - 2, height - 2, 0, 0,
                TileMesh.TILE_WIDTH, TileMesh.TILE_HEIGHT, TileMesh.TILE_WIDTH, TileMesh.TILE_HEIGHT);
        } else {
            graphics.fill(0, 0, width, height, 0xfff4eedb);
            float[] region = TileMesh.artworkRegion(artwork, (height - 2) / (float) Math.max(1, width - 2));
            graphics.blit(TileMesh.atlas(preset), 1, 1, width - 2, height - 2, region[0], region[1],
                Math.round(region[2]), Math.round(region[3]), TileMesh.ATLAS_WIDTH, TileMesh.ATLAS_HEIGHT);
        }
        if (depth > 0 && !dimmed) {
            graphics.fill(1, 1, width - 1, 2, 0x55ffffff);
            graphics.fill(1, 2, 2, height - 1, 0x33ffffff);
            graphics.fill(width - 2, 2, width - 1, height - 1, 0x33000000);
            graphics.fill(2, height - 2, width - 1, height - 1, 0x44000000);
        }
        if (dimmed) graphics.fill(1, 1, width - 1, height - 1, 0x660b1418);
        graphics.renderOutline(0, 0, width, height, marked ? 0xffffbd51 : 0xffa99c80);
        graphics.pose().popPose();
    }

    private static void blitTinted(GuiGraphics graphics, ResourceLocation texture, int x, int y, int width, int height,
                                   int uWidth, int vHeight, int color) {
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        graphics.setColor(((color >> 16) & 255) / 255f, ((color >> 8) & 255) / 255f,
            (color & 255) / 255f, ((color >>> 24) & 255) / 255f);
        graphics.blit(texture, x, y, width, height, 0, 0, uWidth, vHeight, 16, 16);
        graphics.setColor(1, 1, 1, 1);
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
    }

    private static int shade(int color, double scale) {
        return color & 0xff000000 | (int) (((color >> 16) & 255) * scale) << 16
            | (int) (((color >> 8) & 255) * scale) << 8 | (int) ((color & 255) * scale);
    }

    public static int meldWidth(Meld meld, int owner, int tileWidth) {
        return meldWidth(MeldLayout.of(meld, owner), tileWidth);
    }

    static int meldWidth(MeldLayout layout, int tileWidth) { return (int) Math.ceil(layout.width() * tileWidth / layout.dimensions().width()); }
    public static void meld(GuiGraphics graphics, Meld meld, int owner, int x, int y, int tileWidth, TileFacePreset preset) {
        meld(graphics, meld, owner, x, y, tileWidth, 0, preset, TileMaterial.BONE, null, TileBackPresets.DEFAULT);
    }

    public static void meld(GuiGraphics graphics, Meld meld, int owner, int x, int y, int tileWidth, TileFacePreset preset,
                            TileMaterial material, DyeColor dye) {
        meld(graphics, meld, owner, x, y, tileWidth, 0, preset, material, dye, TileBackPresets.DEFAULT);
    }
    public static void meld(GuiGraphics graphics, Meld meld, int owner, int x, int y, int tileWidth, TileFacePreset preset,
                            TileMaterial material, DyeColor dye, ResourceLocation backPreset) {
        meld(graphics, meld, owner, x, y, tileWidth, 0, preset, material, dye, backPreset);
    }

    static void meld(GuiGraphics graphics, Meld meld, int owner, int x, int y, int tileWidth, TileFacePreset preset,
                     TileAppearance appearance) {
        meldArtwork(graphics, MeldLayout.of(meld, owner), x, y, tileWidth, 0, preset, appearance, TileMesh::face);
    }

    private static void meld(GuiGraphics graphics, Meld meld, int owner, int x, int y, int tileWidth, int depth,
                             TileFacePreset preset, TileMaterial material, DyeColor dye, ResourceLocation backPreset) {
        meldArtwork(graphics, meld, owner, x, y, tileWidth, depth, preset, material, dye, backPreset, TileMesh::face);
    }

    static void meldArtwork(GuiGraphics graphics, Meld meld, int owner, int x, int y, int tileWidth, int depth,
                            TileFacePreset preset, TileMaterial material, DyeColor dye, ResourceLocation backPreset,
                            java.util.function.IntUnaryOperator artwork) {
        meldArtwork(graphics, MeldLayout.of(meld, owner), x, y, tileWidth, depth, preset, material, dye, backPreset, artwork);
    }
    static void meldArtwork(GuiGraphics graphics, MeldLayout layout, int x, int y, int tileWidth, int depth,
                            TileFacePreset preset, TileMaterial material, DyeColor dye, ResourceLocation backPreset,
                            java.util.function.IntUnaryOperator artwork) {
        meldArtwork(graphics, layout, x, y, tileWidth, depth, preset, TileAppearance.uniform(material, dye, backPreset), artwork);
    }

    static void meldArtwork(GuiGraphics graphics, MeldLayout layout, int x, int y, int tileWidth, int depth,
                            TileFacePreset preset, TileAppearance appearance,
                            java.util.function.IntUnaryOperator artwork) {
        double scale = tileWidth / (double) layout.dimensions().width();
        // Paint the rear added-kan tile first so its body and shadow stay behind the called tile.
        for (var part : layout.parts().stream()
                .sorted(Comparator.comparingDouble(MeldLayout.Part::z).thenComparingDouble(MeldLayout.Part::x)).toList()) {
            double span = part.sideways() ? layout.dimensions().height() : layout.dimensions().width();
            double tileDepth = part.sideways() ? layout.dimensions().width() : layout.dimensions().height();
            int px = x + (int) Math.round((part.x() - span / 2) * scale);
            int py = y + (int) Math.round((part.z() + layout.dimensions().height() / 2.0 - tileDepth / 2) * scale);
            tileArtwork(graphics, part.tile(), px, py, tileWidth, part.back(), part.sideways(), part.sideways(), false,
                depth, preset, appearance, artwork, layout.dimensions());
        }
    }
}
