package top.skyeyefast.mchjong.client;

import com.mojang.math.Axis;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import top.skyeyefast.mchjong.engine.VariantApi;
import top.skyeyefast.mchjong.platform.ResourceIds;

/**
 * Shared visual vocabulary, taken from the table itself. A panel is felt inside a wooden frame; groups sit in grooves
 * cut into the felt; controls are tiles lying on the felt with their body visible below the face. A selected choice
 * is a tile turned face up and lifted, the others lie face down. Only the primary action of a screen is brass;
 * destructive actions are lacquer red.
 * Text stands on its own: frames and fills are backgrounds for whole groups, never for single words, and large text
 * is the vanilla font scaled by whole numbers with the vanilla drop shadow. Everything is drawn with fills, two tiled
 * sprites and text so it ports across Minecraft versions; interaction stays in Minecraft's native widget classes.
 */
public final class MahjongUi {
    /** Dim over the world behind screens that do not cover it. */
    public static final int BACKDROP = 0xa0060c0a;
    /** The felt of panels. */
    public static final int PANEL = 0xff1f4d42;
    /** A groove in the felt, the background of rows and lists. */
    public static final int SURFACE = 0xff163a32;
    public static final int HOVER = 0xff275f52;
    /** The deepest groove: fields, sliders and empty seats. */
    public static final int INPUT = 0xff0e2822;
    /** The lit lower and right edge of a groove; also the thin frame of plain boxes. */
    public static final int EDGE = 0xff2c6254;
    public static final int FRAME = EDGE;
    /** A row picked out from its list without being the viewer's own. */
    public static final int SELECTED = 0xff1c4a3f;
    public static final int TEXT = 0xfff1ead6;
    @VariantApi
    public static final int MUTED = 0xffb8d4c6;
    public static final int DISABLED = 0xff7f948c;
    /** Brass: names set apart inside text, first place, scroll thumbs and focus. */
    public static final int ACCENT = 0xffe3c082;
    public static final int BRASS = 0xffdab25c;
    public static final int POSITIVE = 0xff8ce084;
    public static final int NEGATIVE = 0xffff7868;
    /** Light blue: a lead over the viewer when comparing table points. */
    public static final int LEAD = 0xff7cb6ff;
    /** The east wind and other red words on dark grounds. */
    public static final int SEAL = 0xffec6050;
    /** Ink on ivory. */
    public static final int INK = 0xff2b2218;
    public static final int RED_INK = 0xffb22c24;
    /** The viewer's own row: the groove tinted with lacquer. */
    public static final int OWN = 0xff5c2219;
    public static final int OWN_FRAME = 0xff8c3e32;
    public static final int RANK_1 = 0xfff6dc96;
    public static final int RANK_2 = 0xffd6deda;
    public static final int RANK_3 = 0xffda9664;
    public static final int RANK_4 = 0xffa0aca8;
    public static final int SHADOW = 0x6e000000;
    /** Translucent seat plates over the immersive table; the viewer's plate is red like the viewer's rows. */
    public static final int PLATE = 0xc80e2822;
    public static final int PLATE_OWN = 0xd85c2219;

    static final int IVORY = 0xfff0e9d6, IVORY_HI = 0xfffcf8ec, IVORY_LO = 0xffd6cbb0;
    static final int BACK = 0xff2e7a62, BACK_HI = 0xff42967a, BACK_LO = 0xff1f5846;
    static final int LACQUER = 0xffba3428, LACQUER_HI = 0xffd65646, LACQUER_LO = 0xff92241c, LACQUER_BACK = 0xff641610;
    static final int TILE_EDGE = 0xff2f261c;
    static final int WOOD_HI = 0xff945434, WOOD_LO = 0xff542a16, WOOD_LINE = 0xff28140a;
    static final int GREY = 0xff969690, GREY_HI = 0xffaaaaa0, GREY_LO = 0xff828278, GREY_BODY = 0xff505c56;

    private static final ResourceLocation FELT = ResourceIds.of("mchjong", "textures/gui/sprites/felt.png");
    private static final ResourceLocation WOOD = ResourceIds.of("mchjong", "textures/gui/sprites/wood.png");

    /** How a tile-shaped control is drawn. */
    public enum Style {
        /** An ordinary control: an ivory face over a green body. */
        TILE(IVORY, IVORY_HI, IVORY_LO, BACK, INK),
        /** The one primary action of a screen: a brass face with ink. */
        PRIMARY(BRASS, 0xfff0d48a, 0xffb08a3c, 0xff6e5018, INK),
        /** A destructive action such as leaving or dissolving a room: solid lacquer with an ivory caption. */
        DANGER(LACQUER, LACQUER_HI, LACQUER_LO, LACQUER_BACK, IVORY_HI),
        /** An unselected choice in a group: the green back on top, the ivory body below. */
        DOWN(BACK, BACK_HI, BACK_LO, IVORY_LO, TEXT),
        /** An unselected choice that cannot be chosen now: still face down, with a dim caption. */
        DOWN_DISABLED(BACK_LO, BACK, 0xff1a4a3a, 0xffa89e86, 0xff86a89a),
        DISABLED(GREY, GREY_HI, GREY_LO, GREY_BODY, 0xff5f5f58);

        final int face, highlight, shade, body, caption;

        Style(int face, int highlight, int shade, int body, int caption) {
            this.face = face; this.highlight = highlight; this.shade = shade; this.body = body; this.caption = caption;
        }

        /** Caption color; captions on the dark faces carry the vanilla shadow, captions on ivory do not. */
        public int caption() { return caption; }
        public boolean shadow() { return this == DANGER || this == DOWN || this == DOWN_DISABLED; }
    }

    private MahjongUi() {}

    public static int rankColor(int rank) {
        return switch (Mth.clamp(rank, 1, 4)) { case 1 -> RANK_1; case 2 -> RANK_2; case 3 -> RANK_3; default -> RANK_4; };
    }

    /** Linear blend of two opaque colors; {@code amount} 0 keeps {@code base}. */
    public static int mix(int base, int other, float amount) {
        int a = base >>> 24;
        int r = Math.round(((base >> 16) & 255) * (1 - amount) + ((other >> 16) & 255) * amount);
        int g = Math.round(((base >> 8) & 255) * (1 - amount) + ((other >> 8) & 255) * amount);
        int b = Math.round((base & 255) * (1 - amount) + (other & 255) * amount);
        return a << 24 | r << 16 | g << 8 | b;
    }

    /** Multiplies the alpha channel, for fades. */
    public static int fade(int color, float alpha) {
        return Math.round((color >>> 24) * Mth.clamp(alpha, 0f, 1f)) << 24 | color & 0xffffff;
    }

    /** A flat rectangle with a one-pixel frame on every side; {@code frame} 0 omits the frame. */
    public static void box(GuiGraphics g, int x, int y, int width, int height, int fill, int frame) {
        if (width <= 0 || height <= 0) return;
        g.fill(x, y, x + width, y + height, fill);
        if (frame != 0) g.renderOutline(x, y, width, height, frame);
    }

    /**
     * Felt in a wooden frame with a drop shadow: dark line, lit top and left, shaded bottom and right, dark line, then
     * the felt sunk below the frame.
     */
    public static void panel(GuiGraphics g, int x, int y, int width, int height) {
        int frame = 4;
        g.fill(x + 3, y + 3, x + width + 3, y + height + 3, SHADOW);
        g.fill(x, y, x + width, y + height, WOOD_LINE);
        tileTexture(g, WOOD, x + 1, y + 1, width - 2, height - 2);
        g.fill(x + 1, y + 1, x + width - 1, y + 2, WOOD_HI);
        g.fill(x + 1, y + 1, x + 2, y + height - 1, WOOD_HI);
        g.fill(x + 1, y + height - 2, x + width - 1, y + height - 1, WOOD_LO);
        g.fill(x + width - 2, y + 1, x + width - 1, y + height - 1, WOOD_LO);
        g.fill(x + frame - 1, y + frame - 1, x + width - frame + 1, y + height - frame + 1, WOOD_LINE);
        felt(g, x + frame, y + frame, width - 2 * frame, height - 2 * frame);
        g.fill(x + frame, y + frame, x + width - frame, y + frame + 1, INPUT);
        g.fill(x + frame, y + frame, x + frame + 1, y + height - frame, INPUT);
    }

    /** Bare felt, for areas that are already framed. */
    public static void felt(GuiGraphics g, int x, int y, int width, int height) {
        if (width > 0 && height > 0) tileTexture(g, FELT, x, y, width, height);
    }

    private static void tileTexture(GuiGraphics g, ResourceLocation texture, int x, int y, int width, int height) {
        for (int dy = 0; dy < height; dy += 32) {
            int h = Math.min(32, height - dy);
            for (int dx = 0; dx < width; dx += 32) {
                int w = Math.min(32, width - dx);
                g.blit(texture, x + dx, y + dy, w, h, 0, 0, w, h, 32, 32);
            }
        }
    }

    /** A full-screen panel inset from the window edges, for screens without their own layout box. */
    public static void backdrop(GuiGraphics g, int width, int height, int contentWidth) {
        int span = Math.min(contentWidth, width - 24);
        panel(g, (width - span) / 2 - 8, 6, span + 16, height - 12);
    }

    /** A groove cut into the felt: dark top and left, lit bottom and right. */
    public static void groove(GuiGraphics g, int x, int y, int width, int height) {
        groove(g, x, y, width, height, 1);
    }

    public static void groove(GuiGraphics g, int x, int y, int width, int height, float alpha) {
        groove(g, x, y, width, height, fade(SURFACE, alpha), fade(INPUT, alpha), fade(EDGE, alpha));
    }

    /** The viewer's own row: a groove tinted with lacquer. */
    public static void ownGroove(GuiGraphics g, int x, int y, int width, int height) {
        ownGroove(g, x, y, width, height, 1);
    }

    public static void ownGroove(GuiGraphics g, int x, int y, int width, int height, float alpha) {
        groove(g, x, y, width, height, fade(OWN, alpha), fade(0xff3a120c, alpha), fade(OWN_FRAME, alpha));
    }

    private static void groove(GuiGraphics g, int x, int y, int width, int height, int fill, int dark, int light) {
        if (width <= 0 || height <= 0) return;
        g.fill(x, y, x + width, y + height, fill);
        g.fill(x, y, x + width, y + 1, dark);
        g.fill(x, y, x + 1, y + height, dark);
        g.fill(x, y + height - 1, x + width, y + height, light);
        g.fill(x + width - 1, y, x + width, y + height, light);
    }

    /** An ivory slip: the background of a receipt such as the scoring rows of a win. */
    public static void receipt(GuiGraphics g, int x, int y, int width, int height) {
        box(g, x, y, width, height, IVORY, TILE_EDGE);
        g.fill(x + 1, y + 1, x + width - 1, y + 2, IVORY_HI);
    }

    /** Dotted leader between a receipt row's name and its value. */
    public static void leader(GuiGraphics g, int x, int y, int right) {
        for (int dot = x; dot < right; dot += 3) g.fill(dot, y, dot + 1, y + 1, IVORY_LO);
    }

    /**
     * A tile lying on the felt: a dark outline, the face and, below it, {@code edge} rows of the body. A lifted tile
     * sits two pixels higher with a deeper shadow. Hovering lightens the face; focus adds a brass outline.
     */
    public static void tile(GuiGraphics g, int x, int y, int width, int height, Style style, boolean lifted, boolean hover, boolean focused) {
        tile(g, x, y, width, height, style, lifted, hover, focused, 1);
    }

    static void tile(GuiGraphics g, int x, int y, int width, int height, Style style, boolean lifted, boolean hover, boolean focused, float alpha) {
        if (width <= 2 || height <= 2) return;
        int edge = Mth.clamp(height / 7, 2, 4);
        if (lifted) y -= 2;
        int depth = lifted ? 3 : 1;
        g.fill(x + depth, y + depth, x + width + depth, y + height + depth, fade(SHADOW, alpha));
        g.fill(x, y, x + width, y + height, fade(TILE_EDGE, alpha));
        int faceBottom = y + height - 1 - edge;
        g.fill(x + 1, faceBottom, x + width - 1, y + height - 1, fade(style.body, alpha));
        int face = hover ? mix(style.face, 0xffffffff, 0.14f) : style.face;
        g.fill(x + 1, y + 1, x + width - 1, faceBottom, fade(face, alpha));
        g.fill(x + 1, y + 1, x + width - 1, y + 2, fade(hover ? mix(style.highlight, 0xffffffff, 0.14f) : style.highlight, alpha));
        g.fill(x + 1, faceBottom - 1, x + width - 1, faceBottom, fade(style.shade, alpha));
        if (focused) g.renderOutline(x - 1, y - 1, width + 2, height + 2, fade(BRASS, alpha));
    }

    /** Vertical offset of a tile's caption so it is centered on the face rather than on face and body. */
    public static int faceCenter(int y, int height, boolean lifted) {
        int edge = Mth.clamp(height / 7, 2, 4);
        return y - (lifted ? 2 : 0) + (height - edge - 8) / 2;
    }

    /** The dropdown mark: a nine by five pixel triangle pointing down, its top left at (x, y). */
    public static void dropdown(GuiGraphics g, int x, int y, int color) {
        dropdown(g, x, y, color, false);
    }

    /** The dropdown mark: a nine by five pixel triangle pointing down, or up while {@code open}. */
    public static void dropdown(GuiGraphics g, int x, int y, int color, boolean open) {
        icon(g, open ? "dropup" : "dropdown", x, y, 9, 5, color);
    }

    /**
     * A drawn icon from {@code textures/gui/sprites/icon}: white pixels on transparency, tinted with {@code color} so
     * it takes the caption color of the control it sits on.
     */
    public static void icon(GuiGraphics g, String name, int x, int y, int width, int height, int color) {
        int texWidth = switch (name) {
            case "arrow_left", "arrow_right" -> 4;
            case "check" -> 7;
            case "first", "last" -> 6;
            default -> 9;
        };
        int texHeight = switch (name) {
            case "check" -> 6;
            case "dropdown", "dropup" -> 5;
            default -> 7;
        };
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        g.setColor(((color >> 16) & 255) / 255f, ((color >> 8) & 255) / 255f, (color & 255) / 255f, (color >>> 24) / 255f);
        g.blit(ResourceIds.of("mchjong", "textures/gui/sprites/icon/" + name + ".png"), x, y, width, height, 0, 0, texWidth, texHeight, texWidth, texHeight);
        g.setColor(1, 1, 1, 1);
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
    }

    /**
     * Clips to a rectangle given in the current pose's coordinates. Minecraft's own scissor takes window GUI
     * coordinates, which differ inside translated or scaled content such as the immersive canvas.
     */
    public static void scissor(GuiGraphics g, int x0, int y0, int x1, int y1) {
        var matrix = g.pose().last().pose();
        var a = matrix.transformPosition(new org.joml.Vector3f(x0, y0, 0));
        var b = matrix.transformPosition(new org.joml.Vector3f(x1, y1, 0));
        g.enableScissor(Math.round(Math.min(a.x, b.x)), Math.round(Math.min(a.y, b.y)),
            Math.round(Math.max(a.x, b.x)), Math.round(Math.max(a.y, b.y)));
    }

    /** A thin brass scroll thumb in a two-pixel track. */
    public static void scrollThumb(GuiGraphics g, int x, int y, int height, int thumbY, int thumbHeight) {
        g.fill(x, y, x + 2, y + height, INPUT);
        g.fill(x, thumbY, x + 2, thumbY + thumbHeight, BRASS);
    }

    /**
     * Large text: the vanilla font at a whole-number scale with the vanilla drop shadow. {@code align} is -1 for left,
     * 0 for centered and 1 for right of x. Returns the drawn width; measures only when {@code g} is null.
     */
    public static int big(GuiGraphics g, Font font, Component text, int x, int y, int color, int scale, int align) {
        int width = font.width(text) * scale;
        if (g == null) return width;
        int left = align < 0 ? x : align == 0 ? x - width / 2 : x - width;
        g.pose().pushPose();
        g.pose().translate(left, y, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, text, 0, 0, color, true);
        g.pose().popPose();
        return width;
    }

    /** A signed amount such as +1200, -300 or 0 in the positive, negative or muted color; returns the drawn width. */
    public static int delta(GuiGraphics g, Font font, long value, int x, int y, int scale, int align) {
        String text = value > 0 ? "+" + value : Long.toString(value);
        return big(g, font, Component.literal(text), x, y, value > 0 ? POSITIVE : value < 0 ? NEGATIVE : MUTED, scale, align);
    }

    /**
     * A red seal stamped at a slight angle, centered at (cx, cy): lacquer with an ivory inner rule and its text at
     * twice the font size. {@code scale} enlarges it for the stamping motion.
     */
    public static void seal(GuiGraphics g, Font font, Component text, int cx, int cy, float scale) {
        int textWidth = font.width(text) * 2;
        int width = Math.max(64, textWidth + 24), height = 36;
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().mulPose(Axis.ZP.rotationDegrees(-9));
        g.pose().scale(scale, scale, 1);
        int left = -width / 2, top = -height / 2;
        g.fill(left, top, left + width, top + height, LACQUER_LO);
        g.fill(left + 2, top + 2, left + width - 2, top + height - 2, LACQUER);
        g.renderOutline(left + 5, top + 5, width - 10, height - 10, IVORY_HI);
        g.pose().scale(2, 2, 1);
        g.drawString(font, text, -font.width(text) / 2, -4, IVORY_HI, false);
        g.pose().popPose();
    }

    @VariantApi
    public static void text(GuiGraphics g, Font font, Component message, int x, int y, int width, int color, boolean centered) {
        text(g, font, message, x, y, width, color, centered, false);
    }

    public static void text(GuiGraphics g, Font font, Component message, int x, int y, int width, int color,
                            boolean centered, boolean shadow) {
        int available = Math.max(0, width);
        // Text that fits keeps its styles, such as a name set apart in brass; only truncated text is flattened.
        if (font.width(message) <= available) {
            g.drawString(font, message, centered ? x + (width - font.width(message)) / 2 : x, y, color, shadow);
            return;
        }
        String text = message.getString();
        if (font.width(text) > available) {
            String ellipsis = "…";
            text = available < font.width(ellipsis) ? "" : font.plainSubstrByWidth(text, available - font.width(ellipsis)) + ellipsis;
        }
        g.drawString(font, text, centered ? x + (width - font.width(text)) / 2 : x, y, color, shadow);
    }

    public static void slot(GuiGraphics g, int x, int y, boolean locked) {
        groove(g, x - 1, y - 1, 18, 18);
        if (locked) g.renderOutline(x - 1, y - 1, 18, 18, BRASS);
    }
}
