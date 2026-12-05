package top.skyeyefast.mchjong.client;

import net.minecraft.util.Util;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.SettlementTiming;

/** Runs the same local page sequence on both table screens. */
final class SettlementPresentation {
    private final ResultReadout readout;
    private final boolean draw;
    private final long started;
    private TableResults.Page page;
    private long pageStarted;
    private boolean selected;
    private boolean acknowledged;
    private boolean standings;

    SettlementPresentation(ResultReadout readout, boolean draw, long now) {
        this.readout = readout;
        this.draw = draw;
        started = pageStarted = now;
        page = draw ? TableResults.Page.POINTS : TableResults.Page.HAND;
    }

    ResultReadout readout() { return readout; }
    TableResults.Page page() { return page; }
    long pageStarted() { return pageStarted; }
    long started() { return started; }

    private void show(TableResults.Page next, long now) {
        if (page == next) return;
        page = next;
        pageStarted = now;
    }

    private void acknowledge(Runnable send) {
        if (acknowledged) return;
        acknowledged = true;
        send.run();
    }

    void select(TableResults.Page next, Runnable send) {
        RiichiAudio.finishResult(readout);
        selected = true;
        show(next, Util.getMillis());
        if (next == TableResults.Page.POINTS) acknowledge(send);
    }

    void showDraw(long now) { pageStarted = now; }

    boolean tick(SettlementTiming.View server, boolean revealing, Runnable send) {
        if (server == null || revealing) return false;
        long now = Util.getMillis();
        var before = page;
        if (server.standings() && !standings) {
            standings = true;
            if (!selected) show(TableResults.Page.MATCH, now);
        } else if (!acknowledged && (draw || readout.complete()
            && now - readout.pointsAt() >= SettlementTiming.DETAILS_HOLD_TICKS * 50L)) {
            if (!selected) show(TableResults.Page.POINTS, now);
            acknowledge(send);
        }
        return before != page;
    }

    void skip(Runnable send, Runnable vote) {
        if (standings || page == TableResults.Page.POINTS && acknowledged) {
            vote.run();
        } else if (!readout.complete()) {
            RiichiAudio.finishResult(readout);
        } else {
            selected = false;
            show(TableResults.Page.POINTS, Util.getMillis());
            acknowledge(send);
        }
    }

    static Component action(SettlementTiming.View server, boolean finished, boolean skipped) {
        if (skipped) return Component.translatable("ui.mchjong.confirmed");
        if (server == null || server.stage() == SettlementTiming.Stage.PRESENTATION)
            return Component.translatable("action.mchjong.skip_settlement");
        String key = server.standings() ? "ui.mchjong.lobby" : finished ? "ui.mchjong.final_scores" : "ui.mchjong.next_hand";
        return Component.translatable(key, (server.ticks() + 19) / 20);
    }
}
