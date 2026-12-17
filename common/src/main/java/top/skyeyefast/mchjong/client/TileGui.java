package top.skyeyefast.mchjong.client;

import java.util.Comparator;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.DyeColor;
import net.minecraft.resources.Identifier;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.item.TileFacePreset;
import top.skyeyefast.mchjong.item.TileMaterial;

/** Tile faces use the same HD resource atlas as the physical tiles. */
public final class TileGui {
    private TileGui() {}

    public static void tile(GuiGraphicsExtractor graphics, int tile, int x, int y, int width, boolean back, boolean sideways, boolean marked, TileFacePreset preset) {
        tile(graphics, tile, x, y, width, back, sideways, marked, false, preset, TileMaterial.BONE, null);
    }

    public static void tile(GuiGraphicsExtractor graphics, int tile, int x, int y, int width, boolean back, boolean sideways,
                            boolean marked, boolean dimmed, TileFacePreset preset) {
        tile(graphics, tile, x, y, width, back, sideways, marked, dimmed, preset, TileMaterial.BONE, null);
    }

    public static void tile(GuiGraphicsExtractor graphics, int tile, int x, int y, int width, boolean back, boolean sideways,
                            boolean marked, boolean dimmed, TileFacePreset preset, TileMaterial material, DyeColor dye) {
        tile(graphics, tile, x, y, width, back, sideways, marked, dimmed, preset, material, dye, TileBackPresets.DEFAULT);
    }
    public static void tile(GuiGraphicsExtractor graphics, int tile, int x, int y, int width, boolean back, boolean sideways,
                            boolean marked, boolean dimmed, TileFacePreset preset, TileMaterial material, DyeColor dye,
                            Identifier backPreset) {
        drawTile(graphics, tile, x, y, width, back, sideways, marked, dimmed, 0, preset, material, dye, backPreset);
    }

    static void tile(GuiGraphicsExtractor graphics, int tile, int x, int y, int width, boolean back, boolean sideways,
                     boolean marked, boolean dimmed, TileFacePreset preset, TileAppearance appearance) {
        var style = appearance.of(tile);
        drawTile(graphics, tile, x, y, width, back, sideways, marked, dimmed, 0, preset, style.material(), style.back(), style.backPreset());
    }

    public static void tile3d(GuiGraphicsExtractor graphics, int tile, int x, int y, int width, boolean back, boolean sideways,
                              boolean marked, boolean dimmed, int depth, TileFacePreset preset, TileMaterial material, DyeColor dye) {
        tile3d(graphics, tile, x, y, width, back, sideways, marked, dimmed, depth, preset, material, dye, TileBackPresets.DEFAULT);
    }
    public static void tile3d(GuiGraphicsExtractor graphics, int tile, int x, int y, int width, boolean back, boolean sideways,
                              boolean marked, boolean dimmed, int depth, TileFacePreset preset, TileMaterial material, DyeColor dye,
                              Identifier backPreset) {
        drawTile(graphics, tile, x, y, width, back, sideways, marked, dimmed, Math.max(1, depth), preset, material, dye, backPreset);
    }

    static void tile3d(GuiGraphicsExtractor graphics, int tile, int x, int y, int width, boolean back, boolean sideways,
                       boolean marked, boolean dimmed, int depth, TileFacePreset preset, TileAppearance appearance) {
        var style = appearance.of(tile);
        drawTile(graphics, tile, x, y, width, back, sideways, marked, dimmed, Math.max(1, depth), preset, style.material(), style.back(), style.backPreset());
    }

    private static void drawTile(GuiGraphicsExtractor graphics, int tile, int x, int y, int width, boolean back, boolean sideways,
                                 boolean marked, boolean dimmed, int depth, TileFacePreset preset, TileMaterial material, DyeColor dye,
                                 Identifier backPreset) {
        drawTile(graphics, tile, x, y, width, back, sideways, marked, dimmed, depth, preset, material, dye, backPreset,
            tile < 0 || back ? -1 : TileMesh.face(tile), TileDimensions.LARGE);
    }

    static void tileArtwork(GuiGraphicsExtractor graphics, int tile, int x, int y, int width, boolean back, boolean sideways,
                            boolean marked, boolean dimmed, int depth, TileFacePreset preset, TileMaterial material, DyeColor dye,
                            Identifier backPreset, java.util.function.IntUnaryOperator artwork) {
        drawTile(graphics, tile, x, y, width, back, sideways, marked, dimmed, depth, preset, material, dye, backPreset,
            tile < 0 || back ? -1 : artwork.applyAsInt(tile), TileDimensions.LARGE);
    }

    static void tileArtwork(GuiGraphicsExtractor graphics, int tile, int x, int y, int width, boolean back, boolean sideways,
                            boolean marked, boolean dimmed, int depth, TileFacePreset preset, TileMaterial material, DyeColor dye,
                            Identifier backPreset, java.util.function.IntUnaryOperator artwork, TileDimensions dimensions) {
        drawTile(graphics, tile, x, y, width, back, sideways, marked, dimmed, depth, preset, material, dye, backPreset,
            tile < 0 || back ? -1 : artwork.applyAsInt(tile), dimensions);
    }

    static void tileArtwork(GuiGraphicsExtractor graphics, int tile, int x, int y, int width, boolean back, boolean sideways,
                            boolean marked, boolean dimmed, int depth, TileFacePreset preset, TileAppearance appearance,
                            java.util.function.IntUnaryOperator artwork, TileDimensions dimensions) {
        var style = appearance.of(tile);
        drawTile(graphics, tile, x, y, width, back, sideways, marked, dimmed, depth, preset, style.material(), style.back(), style.backPreset(),
            tile < 0 || back ? -1 : artwork.applyAsInt(tile), dimensions);
    }

    private static void drawTile(GuiGraphicsExtractor graphics, int tile, int x, int y, int width, boolean back, boolean sideways,
                                 boolean marked, boolean dimmed, int depth, TileFacePreset preset, TileMaterial material, DyeColor dye,
                                 Identifier backPreset, int artwork, TileDimensions dimensions) {
        int height = Math.round(width * dimensions.ratio());
        int bodyColor = TileMesh.bodyColor(material, dye);
        int backColor = TileMesh.backColor(material, dye);
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        if (depth > 0) {
            int w = sideways ? height : width, h = sideways ? width : height;
            int backDepth = Math.max(1, depth / 3);
            int bodyDepth = depth - backDepth;
            if (bodyDepth > 0) blitTinted(graphics, TileRenderTypes.bodyTexture(material), 0, h, w, bodyDepth,
                16, Math.clamp(Math.round(16f * bodyDepth / Math.max(1, h)), 1, 16), shade(bodyColor, .92));
            blitTinted(graphics, TileRenderTypes.backTexture(material, dye), 0, h + depth - backDepth, w, backDepth,
                16, Math.clamp(Math.round(16f * backDepth / Math.max(1, h)), 1, 16), backColor);
        }
        if (sideways) {
            graphics.pose().translate(height, 0);
            graphics.pose().rotate((float) Math.toRadians(90));
        }
        if (back || tile < 0) {
            var texture = TileRenderTypes.backTexture(material, dye);
            int textureWidth = 16;
            int textureHeight = 16;
            graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, texture,
                1, 1, 0, 0, width - 2, height - 2, textureWidth, textureHeight, textureWidth, textureHeight, backColor);
            graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, TileBackPresets.texture(backPreset),
                1, 1, 0, 0, width - 2, height - 2, TileMesh.TILE_WIDTH, TileMesh.TILE_HEIGHT, TileMesh.TILE_WIDTH, TileMesh.TILE_HEIGHT);
        } else {
            graphics.fill(0, 0, width, height, 0xfff4eedb);
            float[] region = TileMesh.artworkRegion(artwork, (height - 2) / (float) Math.max(1, width - 2));
            graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, TileMesh.atlas(preset), 1, 1,
                region[0], region[1], width - 2, height - 2, Math.round(region[2]), Math.round(region[3]),
                TileMesh.ATLAS_WIDTH, TileMesh.ATLAS_HEIGHT);
        }
        if (depth > 0 && !dimmed) {
            graphics.fill(1, 1, width - 1, 2, 0x55ffffff);
            graphics.fill(1, 2, 2, height - 1, 0x33ffffff);
            graphics.fill(width - 2, 2, width - 1, height - 1, 0x33000000);
            graphics.fill(2, height - 2, width - 1, height - 1, 0x44000000);
        }
        if (dimmed) graphics.fill(1, 1, width - 1, height - 1, 0x660b1418);
        graphics.outline(0, 0, width, height, marked ? 0xffffbd51 : 0xffa99c80);
        graphics.pose().popMatrix();
    }

    private static void blitTinted(GuiGraphicsExtractor graphics, Identifier texture, int x, int y, int width, int height,
                                   int uWidth, int vHeight, int color) {
        graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, texture,
            x, y, 0, 0, width, height, uWidth, vHeight, 16, 16, color);
    }

    private static int shade(int color, double scale) {
        return color & 0xff000000 | (int) (((color >> 16) & 255) * scale) << 16
            | (int) (((color >> 8) & 255) * scale) << 8 | (int) ((color & 255) * scale);
    }

    public static int meldWidth(Meld meld, int owner, int tileWidth) {
        return meldWidth(MeldLayout.of(meld, owner), tileWidth);
    }

    static int meldWidth(MeldLayout layout, int tileWidth) { return (int) Math.ceil(layout.width() * tileWidth / layout.dimensions().width()); }
    public static void meld(GuiGraphicsExtractor graphics, Meld meld, int owner, int x, int y, int tileWidth, TileFacePreset preset) {
        meld(graphics, meld, owner, x, y, tileWidth, 0, preset, TileMaterial.BONE, null, TileBackPresets.DEFAULT);
    }

    public static void meld(GuiGraphicsExtractor graphics, Meld meld, int owner, int x, int y, int tileWidth, TileFacePreset preset,
                            TileMaterial material, DyeColor dye) {
        meld(graphics, meld, owner, x, y, tileWidth, 0, preset, material, dye, TileBackPresets.DEFAULT);
    }
    public static void meld(GuiGraphicsExtractor graphics, Meld meld, int owner, int x, int y, int tileWidth, TileFacePreset preset,
                            TileMaterial material, DyeColor dye, Identifier backPreset) {
        meld(graphics, meld, owner, x, y, tileWidth, 0, preset, material, dye, backPreset);
    }

    static void meld(GuiGraphicsExtractor graphics, Meld meld, int owner, int x, int y, int tileWidth, TileFacePreset preset,
                     TileAppearance appearance) {
        meldArtwork(graphics, MeldLayout.of(meld, owner), x, y, tileWidth, 0, preset, appearance, TileMesh::face);
    }

    private static void meld(GuiGraphicsExtractor graphics, Meld meld, int owner, int x, int y, int tileWidth, int depth,
                             TileFacePreset preset, TileMaterial material, DyeColor dye, Identifier backPreset) {
        meldArtwork(graphics, meld, owner, x, y, tileWidth, depth, preset, material, dye, backPreset, TileMesh::face);
    }

    static void meldArtwork(GuiGraphicsExtractor graphics, Meld meld, int owner, int x, int y, int tileWidth, int depth,
                            TileFacePreset preset, TileMaterial material, DyeColor dye, Identifier backPreset,
                            java.util.function.IntUnaryOperator artwork) {
        meldArtwork(graphics, MeldLayout.of(meld, owner), x, y, tileWidth, depth, preset, material, dye, backPreset, artwork);
    }
    static void meldArtwork(GuiGraphicsExtractor graphics, MeldLayout layout, int x, int y, int tileWidth, int depth,
                            TileFacePreset preset, TileMaterial material, DyeColor dye, Identifier backPreset,
                            java.util.function.IntUnaryOperator artwork) {
        meldArtwork(graphics, layout, x, y, tileWidth, depth, preset, TileAppearance.uniform(material, dye, backPreset), artwork);
    }

    static void meldArtwork(GuiGraphicsExtractor graphics, MeldLayout layout, int x, int y, int tileWidth, int depth,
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
