package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import net.minecraft.client.renderer.texture.TextureProvider2d;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.DyeColor;
import top.skyeyefast.mchjong.world.MahjongContent;

/** Resource-pack pattern and dyed weave baked into one opaque surface on first use after each reload. */
final class ClothTexture extends TextureProvider2d {
    private final DyeColor dye;
    private final boolean folded;

    ClothTexture(DyeColor dye, boolean folded) {
        this.dye = dye;
        this.folded = folded;
    }

    @Override public TextureContents prepareState(ResourceManager resources, Identifier id) {
        return new TextureContents(bake(resources, dye, folded), null);
    }

    static int tint(DyeColor dye) {
        return switch (dye) {
            case WHITE -> 0xf9fffe;
            case ORANGE -> 0xf9801d;
            case MAGENTA -> 0xc74ebd;
            case LIGHT_BLUE -> 0x3ab3da;
            case YELLOW -> 0xfed83d;
            case LIME -> 0x80c71f;
            case PINK -> 0xf38baa;
            case GRAY -> 0x474f52;
            case LIGHT_GRAY -> 0x9d9d97;
            case CYAN -> 0x169c9c;
            case PURPLE -> 0x8932b8;
            case BLUE -> 0x3c44aa;
            case BROWN -> 0x835432;
            case GREEN -> 0x5e7c16;
            case RED -> 0xb02e26;
            case BLACK -> 0x1d1d21;
        };
    }

    private static NativeImage bake(ResourceManager resources, DyeColor dye, boolean folded) {
        try (var patternStream = resources.open(FurnitureMesh.CLOTH_PATTERN);
             var pattern = NativeImage.read(patternStream);
             var stream = resources.open(MahjongContent.id("textures/furniture/felt.png"));
             var felt = NativeImage.read(stream)) {
            int width = Math.max(256, pattern.getWidth()), height = Math.max(256, pattern.getHeight());
            var image = new NativeImage(width, height, false);
            try {
                float spanX = folded ? .56875f : 2.625f, spanZ = folded ? .53125f : 2.625f;
                int rgb = ClothTexture.tint(dye);
                for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
                    int fx = Math.floorMod((int) Math.floor((x / (float) width - .5f) * spanX * felt.getWidth()), felt.getWidth());
                    int fy = Math.floorMod((int) Math.floor((y / (float) height - .5f) * spanZ * felt.getHeight()), felt.getHeight());
                    float edge = Math.min(Math.min(x, width - 1 - x) / (float) width,
                        Math.min(y, height - 1 - y) / (float) height);
                    float shade = !folded && edge >= .012f && edge < .024f ? .82f : 1;
                    int base = felt.getPixel(fx, fy), tinted = 0xff000000;
                    for (int shift = 0; shift <= 16; shift += 8)
                        tinted |= Math.round((base >>> shift & 255) * (rgb >>> shift & 255) / 255f * shade) << shift;
                    int ink = pattern.getPixel(x * pattern.getWidth() / width, y * pattern.getHeight() / height);
                    image.setPixel(x, y, over(tinted, ink));
                }
                return image;
            } catch (RuntimeException | Error error) {
                image.close();
                throw error;
            }
        } catch (IOException error) {
            throw new java.io.UncheckedIOException(error);
        }
    }

    static int over(int base, int ink) {
        int alpha = ink >>> 24, result = 0xff000000;
        for (int shift = 0; shift <= 16; shift += 8)
            result |= (((ink >>> shift & 255) * alpha + (base >>> shift & 255) * (255 - alpha) + 127) / 255) << shift;
        return result;
    }
}
