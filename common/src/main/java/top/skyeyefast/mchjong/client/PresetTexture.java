package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.MipmapStrategy;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.client.renderer.texture.TextureProvider2d;
import net.minecraft.client.resources.metadata.texture.TextureMetadataSection;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

/** Retains cosmetic pixels for resource reloads and uses the shared linear sampler. */
final class PresetTexture extends TextureProvider2d {
    private static final TextureMetadataSection METADATA = new TextureMetadataSection(true, true, MipmapStrategy.AUTO, 0);
    private final int width;
    private final int height;
    private final int[] pixels;

    PresetTexture(NativeImage image) {
        try (image) {
            width = image.getWidth();
            height = image.getHeight();
            pixels = image.getPixels();
        }
    }

    @Override public TextureContents prepareState(ResourceManager resources, Identifier id) {
        var image = new NativeImage(width, height, false);
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) image.setPixel(x, y, pixels[y * width + x]);
        return new TextureContents(image, METADATA);
    }
}
