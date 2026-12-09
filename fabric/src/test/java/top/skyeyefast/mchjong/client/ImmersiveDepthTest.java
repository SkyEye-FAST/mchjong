package top.skyeyefast.mchjong.client;

import net.minecraft.world.item.DyeColor;
import org.junit.jupiter.api.Test;
import top.skyeyefast.mchjong.item.TileFacePreset;
import top.skyeyefast.mchjong.item.TileMaterial;
import static org.junit.jupiter.api.Assertions.*;

class ImmersiveDepthTest {
    @Test void standingOpponentBacksDrawInFrontOfWhiteBodyLayers() {
        var backTexture = TileRenderTypes.backTexture(TileMaterial.BONE, DyeColor.PURPLE);
        var backPattern = TileBackPresets.texture(TileBackPresets.DEFAULT);
        int backColor = TileMesh.backColor(TileMaterial.BONE, DyeColor.PURPLE);
        for (int side : new int[]{1, 2, 3}) {
            var mesh = new ImmersiveTable(TileDimensions.SMALL);
            mesh.begin(null, TileFacePreset.KANSAI, TileMaterial.BONE, DyeColor.PURPLE, TileBackPresets.DEFAULT, TileMesh::face);
            double width = TableImmersiveTable.dimensions(top.skyeyefast.mchjong.engine.MahjongVariant.RIICHI).width()
                * TableImmersiveTable.WORLD_SCALE;
            double rail = TableImmersiveTable.outerRail(side);
            for (int tile = -6; tile <= 6; tile++) mesh.standing(-1, side, tile * width, rail, width);
            var ordered = ImmersiveTable.orderFaces(mesh.faces,
                v -> TableProjection.project(v.x(), v.z(), v.h()), ImmersiveTable.Face::cameraDepth, true, true);
            int backCount = 0;
            for (int i = 0; i < ordered.size(); i++) {
                var entry = ordered.get(i);
                var face = entry.face();
                if (!face.texture().equals(backTexture) || face.color() != backColor
                    || face.u1() != 1f || face.v1() != 1f) continue;
                backCount++;
                double cx = 0, cy = 0;
                for (var p : entry.points()) { cx += p.x(); cy += p.y(); }
                cx /= 4; cy /= 4;
                boolean sawPattern = false;
                for (int j = i + 1; j < ordered.size(); j++) {
                    var later = ordered.get(j);
                    if (!contains(later.points(), cx, cy)) continue;
                    if (later.face().texture().equals(backPattern)) sawPattern = true;
                    else fail("Tile back center occluded on side " + side + " by " + later.face().texture());
                }
                assertTrue(sawPattern, "Missing back pattern over tile back on side " + side);
            }
            assertEquals(13, backCount, "Expected 13 standing tile backs on side " + side);
        }
    }

    private static boolean contains(TableProjection.Point[] points, double x, double y) {
        boolean pos = false, neg = false;
        for (int i = 0; i < 4; i++) {
            var a = points[i];
            var b = points[(i + 1) & 3];
            double cross = (b.x() - a.x()) * (y - a.y()) - (b.y() - a.y()) * (x - a.x());
            if (cross > 1e-4) pos = true;
            else if (cross < -1e-4) neg = true;
            if (pos && neg) return false;
        }
        return true;
    }
}
