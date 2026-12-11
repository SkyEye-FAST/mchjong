package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.engine.VariantApi;

/** Shared ordering and geometry for the table mesh, HUD and action previews. */
@VariantApi
public record MeldLayout(List<Part> parts, double width, TileDimensions dimensions) {
    public record Part(int tile, double x, double z, boolean sideways, boolean back) {}

    /** The same arrangement for tiles enlarged by {@code factor}, as the immersive table draws them. */
    MeldLayout scaled(double factor) {
        return new MeldLayout(parts.stream().map(part -> new Part(part.tile(), part.x() * factor, part.z() * factor, part.sideways(), part.back())).toList(),
            width * factor, new TileDimensions((float) (dimensions.width() * factor), (float) (dimensions.height() * factor), (float) (dimensions.depth() * factor)));
    }
    public MeldLayout { parts = List.copyOf(parts); }

    public static MeldLayout of(Meld meld, int owner, MahjongVariant variant, boolean reveal) {
        return ClientVariantDefinitions.get(variant).meldLayout(meld, owner, reveal);
    }
    static MeldLayout onBoard(Meld meld, int owner, int viewer, int players, MahjongVariant variant, boolean reveal) {
        if (players == 4 || meld.closed()) return of(meld, owner, variant, reveal);
        int ownerSide = TableBoard.side(owner, viewer, players);
        int sourceSide = meld.fromSeat() >= 0 ? TableBoard.side(meld.fromSeat(), viewer, players) : meld.fromSeat();
        return of(new Meld(meld.type(), meld.tiles(), sourceSide, meld.calledTile()), ownerSide, variant, reveal);
    }
    public static MeldLayout of(Meld meld, int owner) {
        return nativeMeld(meld, owner, TileDimensions.SMALL, false);
    }

    public static MeldLayout chinese(Meld meld, int owner, boolean reveal, TileDimensions dimensions) {
        var layout = ChineseMeldLayout.of(meld, owner, reveal, dimensions);
        return new MeldLayout(layout.parts().stream().map(p -> new Part(p.tile(), p.x(), p.z(), p.sideways(), p.back())).toList(),
            layout.width(), dimensions);
    }

    static MeldLayout nativeMeld(Meld meld, int owner, TileDimensions dimensions, boolean reveal) {
        var tiles = new ArrayList<>(meld.tiles());
        Integer added = meld.type() == Meld.Type.ADDED_QUAD ? tiles.remove(tiles.size() - 1) : null;
        if (!meld.closed()) tiles.remove(Integer.valueOf(meld.calledTile()));
        if (!meld.closed()) tiles.sort(Tile.ORDER);
        int called = -1;
        if (!meld.closed()) {
            int relative = Math.floorMod(meld.fromSeat() - owner, 4);
            called = Math.min(relative == 3 ? 0 : relative == 2 ? 1 : 2, tiles.size());
            tiles.add(called, meld.calledTile());
        }
        var parts = new ArrayList<Part>();
        double x = 0;
        for (int i = 0; i < tiles.size(); i++) {
            boolean sideways = i == called;
            double width = sideways ? dimensions.height() : dimensions.width();
            double z = sideways ? ((double) dimensions.height() - dimensions.width()) / 2 : 0;
            parts.add(new Part(tiles.get(i), x + width / 2, z, sideways,
                !reveal && meld.closed() && (i == 0 || i == tiles.size() - 1)));
            x += width;
        }
        if (added != null) {
            Part original = parts.get(called);
            parts.add(new Part(added, original.x(), original.z() - dimensions.width(), true, false));
        }
        return new MeldLayout(parts, x, dimensions);
    }

    /**
     * Lays out any free play meld of two to four tiles without validating combinations. The first original tile with a
     * source seat (or, if none has one, the first added tile with a source seat) joins the base group and lies sideways
     * on the side of that seat; the remaining added tiles stack on that called tile or sit beside the group when there
     * is none; face-down tiles show their backs unless {@code reveal} is true.
     */
    static MeldLayout freePlay(top.skyeyefast.mchjong.engine.FreePlayView.Meld meld, int owner,
                               boolean reveal, TileDimensions dimensions) {
        return freePlay(meld, owner, reveal, dimensions, IntUnaryOperator.identity());
    }

    static MeldLayout freePlay(top.skyeyefast.mchjong.engine.FreePlayView.Meld meld, int owner,
                               boolean reveal, TileDimensions dimensions, IntUnaryOperator seatSide) {
        var base = new ArrayList<top.skyeyefast.mchjong.engine.FreePlayView.MeldTile>();
        var added = new ArrayList<top.skyeyefast.mchjong.engine.FreePlayView.MeldTile>();
        for (var tile : meld.tiles()) {
            if (tile.added()) added.add(tile);
            else base.add(tile);
        }
        if (base.isEmpty()) {
            base.addAll(added);
            added.clear();
        }
        int calledIndex = -1;
        top.skyeyefast.mchjong.engine.FreePlayView.MeldTile calledTile = null;
        for (int i = 0; i < base.size(); i++) {
            var candidate = base.get(i);
            if (candidate.sourceSeat() >= 0 && candidate.sourceSeat() != owner) {
                calledTile = base.remove(i);
                break;
            }
        }
        if (calledTile == null) {
            for (int i = 0; i < added.size(); i++) {
                var candidate = added.get(i);
                if (candidate.sourceSeat() >= 0 && candidate.sourceSeat() != owner) {
                    calledTile = added.remove(i);
                    break;
                }
            }
        }
        if (calledTile != null) {
            int relative = Math.floorMod(seatSide.applyAsInt(calledTile.sourceSeat()) - seatSide.applyAsInt(owner), 4);
            calledIndex = relative == 3 ? 0 : relative == 2 ? Math.min(1, base.size()) : base.size();
            base.add(calledIndex, calledTile);
        }
        var parts = new ArrayList<Part>(meld.tiles().size());
        double x = 0;
        Part stackAnchor = null;
        for (int i = 0; i < base.size(); i++) {
            var tile = base.get(i);
            boolean sideways = i == calledIndex || (tile.sourceSeat() >= 0 && tile.sourceSeat() != owner);
            double width = sideways ? dimensions.height() : dimensions.width();
            double z = sideways ? ((double) dimensions.height() - dimensions.width()) / 2 : 0;
            boolean back = !reveal && !tile.faceUp();
            var part = new Part(tile.tile(), x + width / 2, z, sideways, back);
            parts.add(part);
            if (i == calledIndex) stackAnchor = part;
            x += width;
        }
        for (int i = 0; i < added.size(); i++) {
            var tile = added.get(i);
            boolean back = !reveal && !tile.faceUp();
            if (stackAnchor != null) {
                parts.add(new Part(tile.tile(), stackAnchor.x(),
                    stackAnchor.z() - (i + 1) * dimensions.width(), true, back));
            } else {
                parts.add(new Part(tile.tile(), x + dimensions.width() / 2, 0, false, back));
                x += dimensions.width();
            }
        }
        return new MeldLayout(parts, x, dimensions);
    }
}
