package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import top.skyeyefast.mchjong.engine.VariantApi;
import top.skyeyefast.mchjong.mixin.GuiGraphicsExtractorAccessor;

/**
 * Shared visual vocabulary, taken from the table itself. A panel is felt inside a wooden frame; groups sit in grooves
 * cut into the felt; controls are tiles lying on the felt with their body visible below the face. A selected choice
 * is a tile turned face up and lifted, the others lie face down. Only the primary action of a screen is brass;
 * destructive actions are lacquer red.
 * Text stands on its own: frames and fills are backgrounds for whole groups, never for single words, and large text
 * is the vanilla font scaled by whole numbers with the vanilla drop shadow. Surfaces are material textures tiled at one
 * texel per interface pixel, and frames, grooves and plaques are nine-slice sprites over them; interaction stays in
 * Minecraft's native widget classes.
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
    public static final int RANK_1 = 0xfff6dc96;
    public static final int RANK_2 = 0xffd6deda;
    public static final int RANK_3 = 0xffda9664;
    public static final int RANK_4 = 0xffa0aca8;
    public static final int SHADOW = 0x6e000000;
    /** Translucent seat plates over the immersive table; the viewer's plate is red like the viewer's rows. */
    public static final int PLATE = 0xc80e2822;
    public static final int PLATE_OWN = 0xd85c2219;

    static final int IVORY_HI = 0xfffcf8ec, IVORY_LO = 0xffd6cbb0;
    static final int BACK = 0xff2e7a62, BACK_HI = 0xff42967a, BACK_LO = 0xff1f5846;
    static final int LACQUER_HI = 0xffd65646, LACQUER_LO = 0xff92241c;
    static final int TILE_EDGE = 0xff2f261c;
    static final int GREY_HI = 0xffaaaaa0, GREY_LO = 0xff828278;

    private static final int SURFACE_TILE = 64;
    private static final Identifier FELT = surface("felt"), WOOD_FRAME = sprite("frame"), GROOVE = sprite("groove"),
        PLAQUE = sprite("plaque"), PAPER = surface("paper"), SEAL_SPRITE = sprite("seal"),
        BONE = surface("material/bone"), JADE = surface("material/jade"), BRASS_PLATE = surface("material/brass"),
        LACQUER_PLATE = surface("material/lacquer"), BLACK_LACQUER = surface("material/lacquer_black"),
        STONE = surface("material/stone");
    /** Width of a panel's wooden frame, inside which the felt begins. */
    static final int FRAME_WIDTH = 4;
    /** From a panel's outer edge to its content: the frame and the clear felt that keeps controls off the frame. */
    public static final int INSET = FRAME_WIDTH + 8;
    /** From the window edge to a panel that fills the window, and from the window edge to that panel's content. */
    static final int PANEL_MARGIN = 4, PANEL_CONTENT_MARGIN = PANEL_MARGIN + INSET;

    /** Item height counts for the last row, but the following inter-row gap does not. */
    static int fittingRows(int availableHeight, int rowHeight, int rowStep) {
        return Math.max(1, 1 + Math.floorDiv(availableHeight - rowHeight, rowStep));
    }
    /** Multipliers that sink the felt into a groove and darken red lacquer for the viewer's own rows. */
    private static final int GROOVE_TINT = 0xffbcbcbc, OWN_TINT = 0xff8a7c7c;

    private static Identifier sprite(String name) { return Identifier.fromNamespaceAndPath("mchjong", name); }
    private static Identifier surface(String name) { return Identifier.fromNamespaceAndPath("mchjong", "textures/gui/sprites/" + name + ".png"); }

    /** How a tile-shaped control is drawn: the material of its face and body, each with a tint, and its edge lines. */
    public enum Style {
        /** An ordinary control: a bone face over a jade body. */
        TILE(BONE, -1, JADE, -1, IVORY_HI, IVORY_LO, INK),
        /** The one primary action of a screen: a brass face with ink. */
        PRIMARY(BRASS_PLATE, -1, BRASS_PLATE, 0xff81733f, 0xfff0d48a, 0xffb08a3c, INK),
        /** A destructive action such as leaving or dissolving a room: solid lacquer with an ivory caption. */
        DANGER(LACQUER_PLATE, -1, LACQUER_PLATE, 0xff896c66, LACQUER_HI, LACQUER_LO, IVORY_HI),
        /** An unselected choice in a group: the jade back on top, the bone body below. */
        DOWN(JADE, -1, BONE, 0xffe3ded1, BACK_HI, BACK_LO, TEXT),
        /** An unselected choice that cannot be chosen now: still face down but darker, with a dim caption. */
        DOWN_DISABLED(JADE, 0xffabb8b5, BONE, 0xffb3ada0, BACK, 0xff1a4a3a, 0xff86a89a),
        DISABLED(STONE, -1, STONE, 0xff889c99, GREY_HI, GREY_LO, 0xff5f5f58);

        final Identifier face, body;
        final int faceTint, bodyTint, highlight, shade, caption;

        Style(Identifier face, int faceTint, Identifier body, int bodyTint, int highlight, int shade, int caption) {
            this.face = face; this.faceTint = faceTint; this.body = body; this.bodyTint = bodyTint;
            this.highlight = highlight; this.shade = shade; this.caption = caption;
        }

        /** Caption color; captions on the dark faces carry the vanilla shadow, captions on ivory do not. */
        public int caption() { return caption; }
        public boolean shadow() { return this == DANGER || this == DOWN || this == DOWN_DISABLED; }
    }

    private MahjongUi() {}
    // Scaled table widgets use canvas coordinates, while Minecraft passes window coordinates.
    static void withMouse(GuiGraphicsExtractor graphics, int x, int y, Runnable extract) {
        int previousX = graphics.mouseX(), previousY = graphics.mouseY();
        var mouse = (GuiGraphicsExtractorAccessor) (Object) graphics;
        mouse.mchjong$setMouseX(x);
        mouse.mchjong$setMouseY(y);
        try {
            extract.run();
        } finally {
            mouse.mchjong$setMouseX(previousX);
            mouse.mchjong$setMouseY(previousY);
        }
    }

    static boolean shiftDown() {
        return InputConstants.isKeyDown(InputConstants.KEY_LSHIFT)
            || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT);
    }

    public static int rankColor(int rank) {
        return switch (Math.clamp(rank, 1, 4)) { case 1 -> RANK_1; case 2 -> RANK_2; case 3 -> RANK_3; default -> RANK_4; };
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
        return Math.round((color >>> 24) * Math.clamp(alpha, 0, 1)) << 24 | color & 0xffffff;
    }

    /** A flat rectangle with a one-pixel frame on every side; {@code frame} 0 omits the frame. */
    public static void box(GuiGraphicsExtractor g, int x, int y, int width, int height, int fill, int frame) {
        if (width <= 0 || height <= 0) return;
        g.fill(x, y, x + width, y + height, fill);
        if (frame != 0) g.outline(x, y, width, height, frame);
    }

    /**
     * Draws a GUI sprite, tiled or nine-sliced as its metadata says, multiplied by {@code tint} (ARGB; -1 leaves it as
     * drawn, and the alpha fades it).
     */
    static void sprite(GuiGraphicsExtractor g, Identifier sprite, int x, int y, int width, int height, int tint) {
        if (width > 0 && height > 0) g.blitSprite(GuiPipeline.TEXTURED, sprite, x, y, width, height, tint);
    }

    /**
     * Draws a seamless 64x64 surface texture directly with hardware repeat instead of GUI atlas tiling, avoiding
     * neighbor-sprite bleed across tile boundaries under fractional canvas scaling.
     */
    private static void surface(GuiGraphicsExtractor g, Identifier texture, int x, int y, int width, int height, int tint) {
        if (width > 0 && height > 0) g.blit(GuiPipeline.TEXTURED, texture, x, y, 0, 0, width, height, SURFACE_TILE, SURFACE_TILE, tint);
    }

    /** Felt in a mitred wooden frame with a drop shadow; the frame's rails cast a shadow onto the felt's top and left. */
    public static void panel(GuiGraphicsExtractor g, int x, int y, int width, int height) {
        g.fill(x + 3, y + 3, x + width + 3, y + height + 3, SHADOW);
        felt(g, x + FRAME_WIDTH, y + FRAME_WIDTH, width - 2 * FRAME_WIDTH, height - 2 * FRAME_WIDTH);
        sprite(g, WOOD_FRAME, x, y, width, height, -1);
    }

    /** Bare felt, for areas that are already framed. */
    public static void felt(GuiGraphicsExtractor g, int x, int y, int width, int height) {
        surface(g, FELT, x, y, width, height, -1);
    }

    /** A full-screen panel inset from the window edges, for screens without their own layout box. */
    public static void backdrop(GuiGraphicsExtractor g, int width, int height, int contentWidth) {
        int span = Math.min(contentWidth, width - 2 * PANEL_CONTENT_MARGIN);
        panel(g, (width - span) / 2 - INSET, PANEL_MARGIN, span + 2 * INSET, height - 2 * PANEL_MARGIN);
    }

    /** A groove cut into the felt: dark top and left, lit bottom and right. */
    public static void groove(GuiGraphicsExtractor g, int x, int y, int width, int height) {
        groove(g, x, y, width, height, 1);
    }

    public static void groove(GuiGraphicsExtractor g, int x, int y, int width, int height, float alpha) {
        surface(g, FELT, x, y, width, height, fade(GROOVE_TINT, alpha));
        sprite(g, GROOVE, x, y, width, height, fade(-1, alpha));
    }

    /** The viewer's own row: a groove tinted with lacquer. */
    public static void ownGroove(GuiGraphicsExtractor g, int x, int y, int width, int height) {
        ownGroove(g, x, y, width, height, 1);
    }

    public static void ownGroove(GuiGraphicsExtractor g, int x, int y, int width, int height, float alpha) {
        surface(g, LACQUER_PLATE, x, y, width, height, fade(OWN_TINT, alpha));
        sprite(g, GROOVE, x, y, width, height, fade(-1, alpha));
    }

    /**
     * A lacquered plaque with a brass rim: the card of one player, such as a seat at the point changes or a row of the
     * final standings. The viewer's plaque is red lacquer. It casts a shadow because it lies on the surface rather than
     * in it.
     */
    public static void plaque(GuiGraphicsExtractor g, int x, int y, int width, int height, boolean own, float alpha) {
        if (width <= 0 || height <= 0) return;
        g.fill(x + 2, y + 2, x + width + 2, y + height + 2, fade(SHADOW, alpha));
        surface(g, own ? LACQUER_PLATE : BLACK_LACQUER, x, y, width, height, fade(own ? OWN_TINT : -1, alpha));
        sprite(g, PLAQUE, x, y, width, height, fade(-1, alpha));
    }

    /** A paper slip with a soft shadow: the background of a receipt such as the scoring rows of a win. */
    public static void receipt(GuiGraphicsExtractor g, int x, int y, int width, int height) {
        if (width <= 0 || height <= 0) return;
        g.fill(x + 2, y + 2, x + width + 2, y + height + 2, SHADOW);
        surface(g, PAPER, x, y, width, height, -1);
        g.outline(x, y, width, height, 0xffb4a684);
        g.fill(x + 1, y + 1, x + width - 1, y + 2, IVORY_HI);
    }

    /** A flat square of a control's face material inside a dark edge, such as a checked box. */
    static void face(GuiGraphicsExtractor g, int x, int y, int width, int height, Style style) {
        if (width <= 2 || height <= 2) return;
        g.fill(x, y, x + width, y + height, TILE_EDGE);
        surface(g, style.face, x + 1, y + 1, width - 2, height - 2, style.faceTint);
    }

    /** Dotted leader between a receipt row's name and its value. */
    public static void leader(GuiGraphicsExtractor g, int x, int y, int right) {
        for (int dot = x; dot < right; dot += 3) g.fill(dot, y, dot + 1, y + 1, IVORY_LO);
    }

    /**
     * A tile lying on the felt: a dark outline, the face and, below it, {@code edge} rows of the body. A lifted tile
     * sits two pixels higher with a deeper shadow. Hovering lightens the face; focus adds a brass outline.
     */
    public static void tile(GuiGraphicsExtractor g, int x, int y, int width, int height, Style style, boolean lifted, boolean hover, boolean focused) {
        tile(g, x, y, width, height, style, lifted, hover, focused, 1);
    }

    static void tile(GuiGraphicsExtractor g, int x, int y, int width, int height, Style style, boolean lifted, boolean hover, boolean focused, float alpha) {
        if (width <= 2 || height <= 2) return;
        int edge = Math.clamp(height / 7, 2, 4);
        if (lifted) y -= 2;
        int depth = lifted ? 3 : 1;
        g.fill(x + depth, y + depth, x + width + depth, y + height + depth, fade(SHADOW, alpha));
        g.fill(x, y, x + width, y + height, fade(TILE_EDGE, alpha));
        int faceBottom = y + height - 1 - edge;
        surface(g, style.body, x + 1, faceBottom, width - 2, y + height - 1 - faceBottom, fade(style.bodyTint, alpha));
        surface(g, style.face, x + 1, y + 1, width - 2, faceBottom - y - 1, fade(style.faceTint, alpha));
        g.fill(x + 1, y + 1, x + width - 1, y + 2, fade(style.highlight, alpha));
        g.fill(x + 1, faceBottom - 1, x + width - 1, faceBottom, fade(style.shade, alpha));
        if (hover) g.fill(x + 1, y + 1, x + width - 1, faceBottom, fade(0x26ffffff, alpha));
        if (focused) g.outline(x - 1, y - 1, width + 2, height + 2, fade(BRASS, alpha));
    }

    /** Vertical offset of a tile's caption so it is centered on the face rather than on face and body. */
    public static int faceCenter(int y, int height, boolean lifted) {
        int edge = Math.clamp(height / 7, 2, 4);
        return y - (lifted ? 2 : 0) + (height - edge - 8) / 2;
    }

    /** The dropdown mark: a nine by five pixel triangle pointing down, its top left at (x, y). */
    public static void dropdown(GuiGraphicsExtractor g, int x, int y, int color) {
        dropdown(g, x, y, color, false);
    }

    /** The dropdown mark: a nine by five pixel triangle pointing down, or up while {@code open}. */
    public static void dropdown(GuiGraphicsExtractor g, int x, int y, int color, boolean open) {
        icon(g, open ? "dropup" : "dropdown", x, y, 9, 5, color);
    }

    /**
     * A drawn icon from {@code textures/gui/sprites/icon}: white pixels on transparency, tinted with {@code color} so
     * it takes the caption color of the control it sits on.
     */
    public static void icon(GuiGraphicsExtractor g, String name, int x, int y, int width, int height, int color) {
        sprite(g, sprite("icon/" + name), x, y, width, height, color);
    }

    /** Clips to a rectangle in the current pose's coordinates. */
    public static void scissor(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1) {
        g.enableScissor(x0, y0, x1, y1);
    }

    /** A thin brass scroll thumb in a two-pixel track. */
    public static void scrollThumb(GuiGraphicsExtractor g, int x, int y, int height, int thumbY, int thumbHeight) {
        g.fill(x, y, x + 2, y + height, INPUT);
        g.fill(x, thumbY, x + 2, thumbY + thumbHeight, BRASS);
    }

    /**
     * Large text: the vanilla font at a whole-number scale with the vanilla drop shadow. {@code align} is -1 for left,
     * 0 for centered and 1 for right of x. Returns the drawn width; measures only when {@code g} is null.
     */
    public static int big(GuiGraphicsExtractor g, Font font, Component text, int x, int y, int color, int scale, int align) {
        int width = font.width(text) * scale;
        if (g == null) return width;
        int left = align < 0 ? x : align == 0 ? x - width / 2 : x - width;
        g.pose().pushMatrix();
        g.pose().translate(left, y);
        g.pose().scale(scale, scale);
        g.text(font, text, 0, 0, color, true);
        g.pose().popMatrix();
        return width;
    }

    /** A signed amount such as +1200, -300 or 0 in the positive, negative or muted color; returns the drawn width. */
    public static int delta(GuiGraphicsExtractor g, Font font, long value, int x, int y, int scale, int align) {
        String text = value > 0 ? "+" + value : Long.toString(value);
        return big(g, font, Component.literal(text), x, y, value > 0 ? POSITIVE : value < 0 ? NEGATIVE : MUTED, scale, align);
    }

    private static final int SEAL_HEIGHT = 38;
    private static final float SEAL_ANGLE = 9;

    private static int sealWidth(int textWidth) { return Math.max(64, textWidth * 2 + 28); }

    record SealExtent(double width, double height) {}

    static SealExtent sealExtent(int textWidth) {
        double angle = Math.toRadians(SEAL_ANGLE), cos = Math.cos(angle), sin = Math.sin(angle);
        int width = sealWidth(textWidth);
        return new SealExtent(width * cos + SEAL_HEIGHT * sin, width * sin + SEAL_HEIGHT * cos);
    }

    /**
     * A cinnabar seal impression stamped at a slight angle, centered at (cx, cy): worn ink with a paper-colored inner
     * rule and its text at twice the font size. {@code scale} enlarges it for the stamping motion.
     */
    public static void seal(GuiGraphicsExtractor g, Font font, Component text, int cx, int cy, float scale) {
        seal(g, font, text, cx, cy, scale, 1);
    }

    public static void seal(GuiGraphicsExtractor g, Font font, Component text, int cx, int cy, float scale, float alpha) {
        int width = sealWidth(font.width(text)), height = SEAL_HEIGHT;
        g.pose().pushMatrix();
        g.pose().translate(cx, cy);
        g.pose().rotate((float) Math.toRadians(-SEAL_ANGLE));
        g.pose().scale(scale, scale);
        sprite(g, SEAL_SPRITE, -width / 2, -height / 2, width, height, fade(-1, alpha));
        int ink = fade(IVORY_HI, alpha);
        g.pose().scale(2, 2);
        if ((ink >>> 24) > 3) g.text(font, text, -font.width(text) / 2, -4, ink, false);
        g.pose().popMatrix();
    }

    @VariantApi
    public static void text(GuiGraphicsExtractor g, Font font, Component message, int x, int y, int width, int color, boolean centered) {
        text(g, font, message, x, y, width, color, centered, false);
    }

    public static void text(GuiGraphicsExtractor g, Font font, Component message, int x, int y, int width, int color,
                            boolean centered, boolean shadow) {
        int available = Math.max(0, width);
        // Text that fits keeps its styles, such as a name set apart in brass; only truncated text is flattened.
        if (font.width(message) <= available) {
            g.text(font, message, centered ? x + (width - font.width(message)) / 2 : x, y, color, shadow);
            return;
        }
        String text = message.getString();
        if (font.width(text) > available) {
            String ellipsis = "…";
            text = available < font.width(ellipsis) ? "" : font.plainSubstrByWidth(text, available - font.width(ellipsis)) + ellipsis;
        }
        g.text(font, text, centered ? x + (width - font.width(text)) / 2 : x, y, color, shadow);
    }

    public static void slot(GuiGraphicsExtractor g, int x, int y, boolean locked) {
        groove(g, x - 1, y - 1, 18, 18);
        if (locked) g.outline(x - 1, y - 1, 18, 18, BRASS);
    }
}
