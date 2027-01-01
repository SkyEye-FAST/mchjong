package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;
import net.minecraft.world.level.block.Blocks;
import top.skyeyefast.mchjong.item.TileFacePreset;
import top.skyeyefast.mchjong.item.TileMaterial;
import top.skyeyefast.mchjong.mixin.GuiGraphicsExtractorAccessor;


/** Rule-independent tile solids, materials and visibility-ordered painting through TableProjection. */
final class ImmersiveTable {
    private static final double CAMERA_Z = 1500 * .694;
    private static final double CAMERA_H = 1500 * .72;
    private static final double ORDER_EPSILON = 1e-4;
    private final TileDimensions dimensions;
    private final double ratio;
    ImmersiveTable(TileDimensions dimensions) { this.dimensions = dimensions; ratio = dimensions.ratio(); }
    double thickness(double width) { return width * dimensions.depth() / dimensions.width(); }
    private TileAppearance appearance = TileAppearance.DEFAULT;
    private boolean depthTest;
    record Vertex(double x, double z, double h) {}
    record Face(Vertex[] vertices, Identifier texture, float u0, float v0, float u1, float v1, int color, boolean contact) {
        double depth() {
            double sum = 0;
            for (var v : vertices) sum += .694 * v.z() + .72 * v.h();
            return sum / 4;
        }
        double cameraDepth() {
            double x = 0, z = 0, h = 0;
            for (var v : vertices) { x += v.x(); z += v.z(); h += v.h(); }
            double dx = x / 4, dz = z / 4 - CAMERA_Z, dh = h / 4 - CAMERA_H;
            return -(dx * dx + dz * dz + dh * dh);
        }
    }
    private record ProjectedFace(GuiPipeline pipeline, TextureSetup textureSetup, Matrix3x2f pose,
                                 TableProjection.Point[] points, float u0, float v0, float u1, float v1,
                                 int color, ScreenRectangle bounds) implements GuiElementRenderState {
        @Override public void buildVertices(VertexConsumer out) {
            for (int i = 3; i >= 0; i--) {
                var p = points[i];
                out.addVertex(pose.m00() * p.x() + pose.m10() * p.y() + pose.m20(),
                    pose.m01() * p.x() + pose.m11() * p.y() + pose.m21(), 0)
                    .setUv(i == 0 || i == 3 ? u0 : u1, i < 2 ? v0 : v1)
                    .setColor(color);
            }
        }
        @Override public ScreenRectangle scissorArea() { return null; }
    }
    final List<Face> faces = new ArrayList<>();
    private final List<Face> outlines = new ArrayList<>();

    private TileFacePreset preset;
    private java.util.function.IntUnaryOperator artworkIndex;

    void begin(GuiGraphicsExtractor graphics, TileFacePreset preset, TileMaterial material,
               net.minecraft.world.item.DyeColor dye, Identifier backPreset,
               java.util.function.IntUnaryOperator artworkIndex) {
        begin(graphics, preset, TileAppearance.uniform(material, dye, backPreset), artworkIndex);
    }

    void begin(GuiGraphicsExtractor graphics, TileFacePreset preset, TileAppearance appearance,
               java.util.function.IntUnaryOperator artworkIndex) {
        this.preset = preset;
        this.artworkIndex = artworkIndex;
        this.appearance = appearance;
        depthTest = !appearance.hasGlass();
        faces.clear();
        outlines.clear();
    }

    int size() { return faces.size(); }

    /** Transform a queued solid while removing its stationary contact shadow. */
    void transformFrom(int first, java.util.function.UnaryOperator<Vertex> transform) {
        for (int i = faces.size() - 1; i >= first; i--) {
            var face = faces.get(i);
            if (face.contact()) { faces.remove(i); continue; }
            var vertices = new Vertex[4];
            for (int j = 0; j < 4; j++) vertices[j] = transform.apply(face.vertices()[j]);
            faces.set(i, new Face(vertices, face.texture(), face.u0(), face.v0(), face.u1(), face.v1(), face.color(), false));
        }
    }

    void cloth(int side, double x0, double z0, double x1, double z1, double h) {
        faces.add(new Face(rectangle(side, x0, z0, x1, z1, h),
            FurnitureMesh.CLOTH_PATTERN, 0, 0, 1, 1, 0xffffffff, false));
    }

    void texturedFlat(int side, double x0, double z0, double x1, double z1, double h,
                      Identifier texture, float u0, float v0, float u1, float v1) {
        faces.add(new Face(rectangle(side, x0, z0, x1, z1, h), texture, u0, v0, u1, v1, 0xffffffff, false));
    }

    void paint(GuiGraphicsExtractor graphics) {
        paint(graphics, v -> TableProjection.project(v.x(), v.z(), v.h()), Face::cameraDepth, depthTest, true);
    }

    void paint(GuiGraphicsExtractor graphics, java.util.function.Function<Vertex, TableProjection.Point> projection,
               java.util.function.ToDoubleFunction<Face> depth, boolean useDepth) {
        paint(graphics, projection, depth, useDepth, false);
    }

    private void paint(GuiGraphicsExtractor graphics, java.util.function.Function<Vertex, TableProjection.Point> projection,
                       java.util.function.ToDoubleFunction<Face> depth, boolean useDepth, boolean perspectiveX) {
        // Minecraft 26.4 renders GUI passes into COLOR_ONLY targets without a depth attachment, so opaque solids must
        // cull back-facing quads and resolve visibility order on the CPU before submission.
        List<OrderedFace> ordered;
        if (useDepth) {
            faces.addAll(outlines);
            outlines.clear();
            ordered = orderFaces(faces, projection, depth, true, perspectiveX);
        } else {
            // Glass tiles are painted without a depth test, so an outline has to follow every tile.
            ordered = new ArrayList<>(orderFaces(faces, projection, depth, false, perspectiveX));
            ordered.addAll(orderFaces(outlines, projection, depth, false, perspectiveX));
            outlines.clear();
        }
        var textures = Minecraft.getInstance().getTextureManager();
        var renderState = ((GuiGraphicsExtractorAccessor) (Object) graphics).mchjong$guiRenderState();
        for (var entry : ordered) {
            var face = entry.face();
            var texture = textures.getTexture(face.texture());
            var setup = TextureSetup.singleTexture(texture.textureView(), texture.sampler());
            var pose = new Matrix3x2f(graphics.pose());
            int left = (int) Math.floor(entry.minX()), top = (int) Math.floor(entry.minY());
            var bounds = new ScreenRectangle(left, top, Math.max(1, (int) Math.ceil(entry.maxX()) - left),
                Math.max(1, (int) Math.ceil(entry.maxY()) - top)).transformMaxBounds(pose);
            renderState.addGuiElement(new ProjectedFace(GuiPipeline.TEXTURED, setup, pose, entry.points(),
                face.u0(), face.v0(), face.u1(), face.v1(), face.color(), bounds));
        }
        if (!ordered.isEmpty()) graphics.nextStratum();
        faces.clear();
    }

    record OrderedFace(Face face, TableProjection.Point[] points, float minX, float minY, float maxX, float maxY,
                       double minVx, double maxVx, double minVz, double maxVz, double minVh, double maxVh,
                       double tieDepth, int index) {}

    static List<OrderedFace> orderFaces(List<Face> source,
                                        java.util.function.Function<Vertex, TableProjection.Point> projection,
                                        java.util.function.ToDoubleFunction<Face> depth,
                                        boolean cullBackfaces, boolean perspectiveX) {
        if (source.isEmpty()) return List.of();
        var contacts = new ArrayList<OrderedFace>();
        var solids = new ArrayList<OrderedFace>(source.size());
        for (int index = 0; index < source.size(); index++) {
            var face = source.get(index);
            var points = new TableProjection.Point[4];
            float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
            double minVx = Double.POSITIVE_INFINITY, maxVx = Double.NEGATIVE_INFINITY;
            double minVz = Double.POSITIVE_INFINITY, maxVz = Double.NEGATIVE_INFINITY;
            double minVh = Double.POSITIVE_INFINITY, maxVh = Double.NEGATIVE_INFINITY;
            for (int i = 0; i < 4; i++) {
                var v = face.vertices()[i];
                var p = projection.apply(v);
                points[i] = p;
                minX = Math.min(minX, p.x()); minY = Math.min(minY, p.y());
                maxX = Math.max(maxX, p.x()); maxY = Math.max(maxY, p.y());
                minVx = Math.min(minVx, v.x()); maxVx = Math.max(maxVx, v.x());
                minVz = Math.min(minVz, v.z()); maxVz = Math.max(maxVz, v.z());
                minVh = Math.min(minVh, v.h()); maxVh = Math.max(maxVh, v.h());
            }
            if (cullBackfaces && !face.contact() && !frontFacing(points)) continue;
            var entry = new OrderedFace(face, points, minX, minY, maxX, maxY,
                minVx, maxVx, minVz, maxVz, minVh, maxVh, depth.applyAsDouble(face), index);
            if (face.contact()) contacts.add(entry);
            else solids.add(entry);
        }
        var tieOrder = Comparator.comparingDouble(OrderedFace::tieDepth).thenComparingInt(OrderedFace::index);
        contacts.sort(tieOrder);
        if (solids.size() <= 1 || (!perspectiveX && !cullBackfaces)) {
            solids.sort(tieOrder);
            contacts.addAll(solids);
            return contacts;
        }
        int n = solids.size();
        @SuppressWarnings("unchecked")
        List<Integer>[] after = new List[n];
        int[] indegree = new int[n];
        for (int i = 0; i < n; i++) {
            var a = solids.get(i);
            for (int j = i + 1; j < n; j++) {
                var b = solids.get(j);
                if (a.maxX() <= b.minX() || b.maxX() <= a.minX()
                    || a.maxY() <= b.minY() || b.maxY() <= a.minY()) continue;
                boolean aBehindB = isBehind(a, b, perspectiveX);
                boolean bBehindA = isBehind(b, a, perspectiveX);
                if (aBehindB && !bBehindA) {
                    if (after[i] == null) after[i] = new ArrayList<>(4);
                    after[i].add(j);
                    indegree[j]++;
                } else if (bBehindA && !aBehindB) {
                    if (after[j] == null) after[j] = new ArrayList<>(4);
                    after[j].add(i);
                    indegree[i]++;
                }
            }
        }
        var ready = new PriorityQueue<Integer>((i, j) -> tieOrder.compare(solids.get(i), solids.get(j)));
        for (int i = 0; i < n; i++) if (indegree[i] == 0) ready.add(i);
        var result = new ArrayList<OrderedFace>(contacts.size() + n);
        result.addAll(contacts);
        boolean[] emitted = new boolean[n];
        while (!ready.isEmpty()) {
            int current = ready.poll();
            emitted[current] = true;
            result.add(solids.get(current));
            var next = after[current];
            if (next != null) {
                for (int neighbor : next) if (--indegree[neighbor] == 0) ready.add(neighbor);
            }
        }
        if (result.size() < contacts.size() + n) {
            var remaining = new ArrayList<OrderedFace>();
            for (int i = 0; i < n; i++) if (!emitted[i]) remaining.add(solids.get(i));
            remaining.sort(tieOrder);
            result.addAll(remaining);
        }
        return result;
    }

    static boolean frontFacing(TableProjection.Point[] points) {
        double area = 0;
        for (int i = 0; i < 4; i++) {
            var a = points[i];
            var b = points[(i + 1) & 3];
            area += (double) a.x() * b.y() - (double) b.x() * a.y();
        }
        return area > 0;
    }

    private static boolean isBehind(OrderedFace a, OrderedFace b, boolean perspectiveX) {
        if (a.maxVz() <= b.minVz() + ORDER_EPSILON && a.minVz() < b.maxVz() - ORDER_EPSILON) return true;
        if (a.maxVh() <= b.minVh() + ORDER_EPSILON && a.minVh() < b.maxVh() - ORDER_EPSILON) return true;
        if (perspectiveX) {
            if (a.maxVx() <= b.minVx() + ORDER_EPSILON && a.minVx() < b.maxVx() - ORDER_EPSILON
                && b.minVx() <= ORDER_EPSILON) return true;
            if (a.minVx() >= b.maxVx() - ORDER_EPSILON && a.maxVx() > b.minVx() + ORDER_EPSILON
                && b.maxVx() >= -ORDER_EPSILON) return true;
        }
        return false;
    }

    void tile(int tile, int side, double x, double z, double width, boolean back, boolean sideways, boolean dim, double h) {
        var style = appearance.of(tile);
        int backColor = TileMesh.backColor(style.material(), style.back());
        int bodyColor = TileMesh.bodyColor(style.material(), style.back());
        Identifier backTexture = TileRenderTypes.backTexture(style.material(), style.back());
        Identifier bodyTexture = TileRenderTypes.bodyTexture(style.material());
        double w = sideways ? width * ratio : width, d = sideways ? width : width * ratio;
        double top = h + thickness(width);
        double scale = thickness(width) / TileDimensions.CANONICAL.depth();
        double backLayer = (TileMesh.CORE_BACK + TileDimensions.CANONICAL.depth() / 2) * scale;
        double bodyLayer = (TileMesh.CORE_FRONT - TileMesh.CORE_BACK) * scale;
        double faceLayer = thickness(width) - backLayer - bodyLayer;
        boolean showBack = back || tile < 0;
        double bottomLayer = showBack ? faceLayer : backLayer;
        int faceColor = dim ? 0xffb1b9b2 : 0xfff4f0e5;
        int bottomColor = showBack ? faceColor : backColor;
        int topColor = showBack ? backColor : faceColor;
        contact(side, x, z, w, d);
        if (showBack) {
            box(side, x, z, w, d, h, h + bottomLayer, bottomColor, bottomColor);
            texturedBox(side, x, z, w, d, h + bottomLayer, h + bottomLayer + bodyLayer, bodyTexture, bodyColor, width);
            texturedBox(side, x, z, w, d, h + bottomLayer + bodyLayer, top, backTexture, topColor, width);
        } else {
            texturedBox(side, x, z, w, d, h, h + bottomLayer, backTexture, bottomColor, width);
            texturedBox(side, x, z, w, d, h + bottomLayer, h + bottomLayer + bodyLayer, bodyTexture, bodyColor, width);
            box(side, x, z, w, d, h + bottomLayer + bodyLayer, top, topColor, topColor);
        }
        Vertex[] face = rectangle(side, x - w / 2 + 1, z - d / 2 + 1, x + w / 2 - 1, z + d / 2 - 1, top + .2);
        if (sideways) face = new Vertex[]{face[1], face[2], face[3], face[0]};
        artwork(face, tile, back, dim, (float) ((width * ratio - 2) / (width - 2)), style);
    }

    /** Frames the top of a tile lying on the cloth, inside its edge so that adjacent tiles cannot cover the frame. */
    void outline(int side, double x, double z, double width, boolean sideways, int color) {
        double w = (sideways ? width * ratio : width) / 2, d = (sideways ? width : width * ratio) / 2;
        double h = thickness(width) + .4, line = width * .1;
        int first = faces.size();
        flat(side, x - w, z - d, x + w, z - d + line, h, color);
        flat(side, x - w, z + d - line, x + w, z + d, h, color);
        flat(side, x - w, z - d + line, x - w + line, z + d - line, h, color);
        flat(side, x + w - line, z - d + line, x + w, z + d - line, h, color);
        var frame = faces.subList(first, faces.size());
        outlines.addAll(frame);
        frame.clear();
    }

    /** Only a tile's face, projected flat onto the cloth without a body. */
    void face(int tile, int side, double x, double z, double w) {
        double d = w * ratio;
        solid(rectangle(side, x - w / 2, z - d / 2, x + w / 2, z + d / 2, .3), 0xfff4f0e5);
        artwork(rectangle(side, x - w / 2 + 1, z - d / 2 + 1, x + w / 2 - 1, z + d / 2 - 1, .4), tile, false, false,
            (float) ((d - 2) / (w - 2)), appearance.of(tile));
    }

    void standing(int tile, int side, double x, double z, double w) {
        var style = appearance.of(tile);
        int backColor = TileMesh.backColor(style.material(), style.back());
        int bodyColor = TileMesh.bodyColor(style.material(), style.back());
        Identifier backTexture = TileRenderTypes.backTexture(style.material(), style.back());
        Identifier bodyTexture = TileRenderTypes.bodyTexture(style.material());
        double d = thickness(w), h = w * ratio;
        double scale = thickness(w) / TileDimensions.CANONICAL.depth();
        double coreBack = TileMesh.CORE_BACK * scale, coreFront = TileMesh.CORE_FRONT * scale;
        contact(side, x, z, w, d);
        if (appearance.glassThrough(tile)) {
            // Paint the white face plate and the engraving first so the translucent glass blends over them. Seen from
            // behind through the glass, the engraving is mirrored; the face projected onto the cloth stays readable.
            box(side, x, z + (coreFront + d / 2) / 2, w, d / 2 - coreFront, 0, h, 0xfff4f0e5, 0xfff4f0e5);
            solid(new Vertex[]{vertex(side, x + w / 2.0, z + coreFront - .05, h),
                vertex(side, x - w / 2.0, z + coreFront - .05, h),
                vertex(side, x - w / 2.0, z + coreFront - .05, 0),
                vertex(side, x + w / 2.0, z + coreFront - .05, 0)}, 0xfff4f0e5);
            artwork(new Vertex[]{vertex(side, x + w / 2.0 - 1, z + coreFront - .1, h - 2),
                vertex(side, x - w / 2.0 + 1, z + coreFront - .1, h - 2),
                vertex(side, x - w / 2.0 + 1, z + coreFront - .1, 2),
                vertex(side, x + w / 2.0 - 1, z + coreFront - .1, 2)}, tile, false, false, (float) ((h - 4) / (w - 2)), style, true);
            texturedBox(side, x, z + (coreBack + coreFront) / 2, w, coreFront - coreBack, 0, h, bodyTexture, bodyColor, w);
            texturedBox(side, x, z + (coreBack - d / 2) / 2, w, coreBack + d / 2, 0, h, backTexture, backColor, w);
        } else {
            texturedBox(side, x, z + (coreBack - d / 2) / 2, w, coreBack + d / 2, 0, h, backTexture, backColor, w);
            texturedBox(side, x, z + (coreBack + coreFront) / 2, w, coreFront - coreBack, 0, h, bodyTexture, bodyColor, w);
            // Keep the opaque face plate closed so its rear is visible through glass.
            box(side, x, z + (coreFront + d / 2) / 2, w, d / 2 - coreFront, 0, h, 0xfff4f0e5, 0xfff4f0e5);
            artwork(new Vertex[]{vertex(side, x + w / 2.0 - 1, z - d / 2 - .1, h - 2),
                vertex(side, x - w / 2.0 + 1, z - d / 2 - .1, h - 2),
                vertex(side, x - w / 2.0 + 1, z - d / 2 - .1, 2),
                vertex(side, x + w / 2.0 - 1, z - d / 2 - .1, 2)}, -1, true, false, 0, style);
        }
        var front = new Vertex[]{vertex(side, x - w / 2.0, z + d / 2 + .1, h),
            vertex(side, x + w / 2.0, z + d / 2 + .1, h),
            vertex(side, x + w / 2.0, z + d / 2 + .1, 0),
            vertex(side, x - w / 2.0, z + d / 2 + .1, 0)};
        solid(front, 0xfff4f0e5);
        if (tile >= 0) {
            artwork(new Vertex[]{vertex(side, x - w / 2.0 + 1, z + d / 2 + .2, h - 2),
                vertex(side, x + w / 2.0 - 1, z + d / 2 + .2, h - 2),
                vertex(side, x + w / 2.0 - 1, z + d / 2 + .2, 2),
                vertex(side, x - w / 2.0 + 1, z + d / 2 + .2, 2)}, tile, false, false, (float) ((h - 4) / (w - 2)), style);
        }
    }

    void box(int side, double x, double z, double w, double d, double bottom, double top, int body, int cap) {
        box(side, x, z, w, d, bottom, top, body, cap, null, 0);
    }

    private void texturedBox(int side, double x, double z, double w, double d, double bottom, double top,
                             Identifier texture, int color, double tileWidth) {
        box(side, x, z, w, d, bottom, top, color, color, texture, tileWidth);
    }

    private void box(int side, double x, double z, double w, double d, double bottom, double top, int body, int cap,
                     Identifier texture, double tileWidth) {
        Vertex[] low = rectangle(side, x - w / 2, z - d / 2, x + w / 2, z + d / 2, bottom);
        Vertex[] high = rectangle(side, x - w / 2, z - d / 2, x + w / 2, z + d / 2, top);
        float vSide = texture == null ? TileMesh.SWATCH_V : (float) Math.min(1, (top - bottom) / (tileWidth * ratio));
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            Vertex[] quad = {low[i], low[j], high[j], high[i]};
            int shaded = shade(body, i == 0 || i == 3 ? .74 : .9);
            if (texture == null) solid(quad, shaded);
            else {
                float uSide = (float) Math.min(1, (i % 2 == 0 ? w : d) / tileWidth);
                faces.add(new Face(quad, texture, 0, 0, uSide, vSide, shaded, false));
            }
        }
        if (texture == null) solid(high, cap);
        else faces.add(new Face(high, texture, 0, 0, (float) Math.min(1, w / tileWidth),
            (float) Math.min(1, d / (tileWidth * ratio)), cap, false));
    }

    static int shade(int color, double scale) {
        return (color & 0xff000000) | (int) (((color >> 16) & 255) * scale) << 16
            | (int) (((color >> 8) & 255) * scale) << 8 | (int) ((color & 255) * scale);
    }

    void deposit(int side, double z, double bottom, Identifier id) {
        double length = 2 * RiichiDeposits.HALF_LENGTH * TableImmersiveTable.WORLD_SCALE;
        // Flatten the model for the narrow console rim so its projection clears the text and lamps.
        double width = 1.5 * RiichiDeposits.HALF_WIDTH * TableImmersiveTable.WORLD_SCALE;
        double height = .5 * RiichiDeposits.HEIGHT * TableImmersiveTable.WORLD_SCALE;
        var block = RiichiStickPresets.block(id);
        if (RiichiStickPresets.isCopperChain(id)) {
            depositStrip(side, z, length * .725, width, bottom + height / 2,
                RiichiStickModel.COPPER_CHAIN_TEXTURE, 0, 0, 3, 16);
        } else if (block != null) {
            boolean bamboo = block == Blocks.BAMBOO, lightning = block == Blocks.LIGHTNING_ROD.weathering().unaffected();
            double shaft = bamboo ? length : length * .725;
            int body = bamboo ? 0xff607d38 : lightning ? 0xffba704c : 0xffddd5e0;
            String texture = bamboo ? "bamboo_stalk" : lightning ? "lightning_rod" : "end_rod";
            box(side, 0, z, shaft, width / 2, bottom, bottom + height / 2, body, body);
            depositStrip(side, z, shaft, width / 2, bottom + height / 2 + .01,
                Identifier.fromNamespaceAndPath("minecraft", "textures/block/" + texture + ".png"),
                0, lightning ? 4 : 0, 2, !bamboo && !lightning ? 15 : 16);
            if (!bamboo) box(side, shaft / 2 - 2, z, 5, width, bottom, bottom + height, body, body);
        } else {
            var definition = RiichiStickPresets.definition(id);
            if (definition != null) {
                length *= definition.length() / RiichiStickPresets.DEFAULT_LENGTH;
                width = Math.min(5.5, width * definition.width() / RiichiStickPresets.DEFAULT_WIDTH);
                height = Math.min(2, height * definition.height() / RiichiStickPresets.DEFAULT_HEIGHT);
            }
            var texture = RiichiStickPresets.texture(id);
            Vertex[] low = rectangle(side, -length / 2, z - width / 2, length / 2, z + width / 2, bottom);
            Vertex[] high = rectangle(side, -length / 2, z - width / 2, length / 2, z + width / 2, bottom + height);
            float u = .5f / 384, v = .5f / 32;
            for (int i = 0; i < 4; i++) {
                int j = (i + 1) % 4;
                faces.add(new Face(new Vertex[]{low[i], low[j], high[j], high[i]}, texture,
                    u, .5f, u, .5f, shade(0xffffffff, i == 0 || i == 3 ? .74 : .9), false));
            }
            faces.add(new Face(high, texture, u, v, 1 - u, 1 - v, 0xffffffff, false));
        }
    }

    /** Block-model strips run up their texture; turn the sampled face to lie along the console lane. */
    private void depositStrip(int side, double z, double length, double width, double top, Identifier texture,
                              int u0, int v0, int u1, int v1) {
        var p = rectangle(side, -length / 2, z - width / 2, length / 2, z + width / 2, top);
        faces.add(new Face(new Vertex[]{p[3], p[0], p[1], p[2]}, texture,
            (u0 + .5f) / 16, (v0 + .5f) / 16, (u1 - .5f) / 16, (v1 - .5f) / 16, 0xffffffff, false));
    }

    void flat(int side, double x0, double z0, double x1, double z1, double h, int color) {
        solid(rectangle(side, x0, z0, x1, z1, h), color);
    }
    private void solid(Vertex[] vertices, int color) {
        faces.add(new Face(vertices, TileMesh.atlas(preset), TileMesh.SWATCH_U, TileMesh.SWATCH_V, TileMesh.SWATCH_U, TileMesh.SWATCH_V, color, false));
    }
    private void contact(int side, double x, double z, double w, double d) {
        faces.add(new Face(rectangle(side, x - w / 2 - 1, z - d / 2 - 1, x + w / 2 + 1, z + d / 2 + 1, .1),
            TileMesh.atlas(preset), TileMesh.SWATCH_U, TileMesh.SWATCH_V, TileMesh.SWATCH_U, TileMesh.SWATCH_V, 0x33000000, true));
    }
    /** Paints a face; {@code aspect} is the face's height over its width, which the engraving's crop follows. */
    private void artwork(Vertex[] vertices, int tile, boolean back, boolean dim, float aspect, TileAppearance.Style style) {
        artwork(vertices, tile, back, dim, aspect, style, false);
    }

    private void artwork(Vertex[] vertices, int tile, boolean back, boolean dim, float aspect, TileAppearance.Style style,
                         boolean mirrored) {
        if (back || tile < 0) {
            faces.add(new Face(vertices, TileRenderTypes.backTexture(style.material(), style.back()),
                0, 0, 1, 1, TileMesh.backColor(style.material(), style.back()), false));
            faces.add(new Face(vertices, TileBackPresets.texture(style.backPreset()), 0, 0, 1, 1, 0xffffffff, false));
            return;
        }
        float[] region = TileMesh.artworkRegion(artworkIndex.applyAsInt(tile), aspect);
        float left = (region[0] + .5f) / TileMesh.ATLAS_WIDTH, right = (region[0] + region[2] - .5f) / TileMesh.ATLAS_WIDTH;
        faces.add(new Face(vertices, TileMesh.atlas(preset),
            mirrored ? right : left, (region[1] + .5f) / TileMesh.ATLAS_HEIGHT,
            mirrored ? left : right, (region[1] + region[3] - .5f) / TileMesh.ATLAS_HEIGHT,
            dim ? 0xffa5afa9 : 0xffffffff, false));
    }
    private static Vertex[] rectangle(int side, double x0, double z0, double x1, double z1, double h) {
        return new Vertex[]{vertex(side, x0, z0, h), vertex(side, x1, z0, h), vertex(side, x1, z1, h), vertex(side, x0, z1, h)};
    }
    static Vertex vertex(int side, double x, double z, double h) {
        return switch (side) {
            case 1 -> new Vertex(z, -x, h);
            case 2 -> new Vertex(-x, -z, h);
            case 3 -> new Vertex(-z, x, h);
            default -> new Vertex(x, z, h);
        };
    }

}
