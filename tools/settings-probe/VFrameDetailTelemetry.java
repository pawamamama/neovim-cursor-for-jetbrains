import com.github.yyyolo7a79.neovidecursor.core.NeovideConfig;
import com.github.yyyolo7a79.neovidecursor.core.TrailCorner;
import com.github.yyyolo7a79.neovidecursor.settings.SettingsField;
import com.github.yyyolo7a79.neovidecursor.ui.CaretTrailPanel;
import com.github.yyyolo7a79.neovidecursor.ui.telemetry.FrameDetailTelemetry;
import com.github.yyyolo7a79.neovidecursor.ui.telemetry.FrameTelemetry;
import com.github.yyyolo7a79.neovidecursor.ui.telemetry.TelemetryDetailBuffers;
import com.github.yyyolo7a79.neovidecursor.ui.telemetry.TelemetryDetailWriter;
import com.github.yyyolo7a79.neovidecursor.ui.telemetry.TelemetryReportWriter;
import com.sun.management.ThreadMXBean;

import java.lang.management.ManagementFactory;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * V-FRAME-DETAIL-TELEMETRY —— C1.1 detail 层自检（D-1…D-14）。
 *
 * <p>零分配用 {@code com.sun.management.ThreadMXBean#getThreadAllocatedBytes}；
 * 语义用例直接调用生产 {@link FrameDetailTelemetry} 钩子与反射驱动生产
 * {@code SpringTrail}，不复刻弹簧 / rank / jump。
 */
public final class VFrameDetailTelemetry {

    private static int pass;
    private static int fail;
    private static Path root;

    private static final ThreadMXBean ALLOC_BEAN =
            (ThreadMXBean) ManagementFactory.getThreadMXBean();
    private static final long THREAD_ID = Thread.currentThread().getId();
    private static final String TELEMETRY_DIR =
            "src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/";
    private static final String CORE_DIR =
            "src/main/java/com/github/yyyolo7a79/neovidecursor/core/";

    public static void main(String[] args) throws Exception {
        System.out.println("=== V-FRAME-DETAIL-TELEMETRY：C1.1 detail 层自检（D-1..D-14）===");
        root = locateRepoRoot();
        if (root == null) {
            check("D-0 定位仓库根", false, "未找到 CLAUDE.md；请用 -Dneovide.repo=<仓库根>");
            finish();
            return;
        }
        d1();
        d2();
        d3();
        d4();
        d5();
        d6();
        d7();
        d8();
        d9();
        d10();
        d11();
        d12();
        d13();
        d14();
        finish();
    }

    // ==================== D-1 关闭零开销 ====================

    private static void d1() {
        FrameTelemetry.stopForProbe();
        FrameDetailTelemetry.stopForProbe();
        check("D-1a 默认关闭", !FrameDetailTelemetry.isEnabled(),
                "isEnabled=" + FrameDetailTelemetry.isEnabled());
        TrailCorner[] corners = corners();
        CaretTrailPanel panel = panel();
        callDisabled(50_000, corners, panel);
        long min = Long.MAX_VALUE;
        for (int round = 0; round < 5; round++) {
            long before = allocatedBytes();
            callDisabled(100_000, corners, panel);
            min = Math.min(min, allocatedBytes() - before);
        }
        check("D-1b 关闭时 100,000 次 detail 钩子零分配", min == 0L,
                "minDelta=" + min + " 字节");
        FrameTelemetry.startForProbe(1000);
        check("D-1c startForProbe 不创建 detail（C1 探针口径不变）",
                !FrameDetailTelemetry.isEnabled(),
                "detailEnabled=" + FrameDetailTelemetry.isEnabled());
        FrameTelemetry.stopForProbe();
    }

    private static void callDisabled(int n, TrailCorner[] corners, CaretTrailPanel panel) {
        for (int i = 0; i < n; i++) {
            FrameDetailTelemetry.beginTick(1, 0, 0L, 0L, 0L, null);
            FrameDetailTelemetry.beginNonTargetTick();
            FrameDetailTelemetry.tickTiming(1L, 2L, true, 1);
            FrameDetailTelemetry.targetReadStart();
            FrameDetailTelemetry.targetReadEnd(0L, true);
            FrameDetailTelemetry.tickNoGeometry(1, 0);
            FrameDetailTelemetry.tickSpringBegin(1, 0);
            FrameDetailTelemetry.trailBegin(0, 1, 0, 0, 0, 1, 1, corners, false);
            FrameDetailTelemetry.trailEnd();
            FrameDetailTelemetry.quadAdded(0, panel);
            FrameDetailTelemetry.beforeRepaint();
            FrameDetailTelemetry.afterRepaint(0L, 0, 0, 1, 1);
            FrameDetailTelemetry.paintStart(1, 0L, 0, 0, 1, 1, 0, -1, -1L, -1L);
            FrameDetailTelemetry.paintEnd(0L);
            FrameDetailTelemetry.onClear("not-showing");
            FrameDetailTelemetry.onCaretEvent(1, 0L);
            FrameDetailTelemetry.markE01(0L, false);
            FrameDetailTelemetry.endTick(0L);
        }
    }

    // ==================== D-2 开启零分配 ====================

    private static void d2() {
        TrailCorner[] corners = corners();
        CaretTrailPanel panel = panel();
        panel.beginQuads();
        panel.addQuad(new double[]{1, 2, 3, 4}, new double[]{5, 6, 7, 8}, 0.5f);
        long min = Long.MAX_VALUE;
        for (int round = 0; round < 5; round++) {
            TelemetryDetailBuffers b = new TelemetryDetailBuffers(12_000, 24_000);
            FrameDetailTelemetry.attachForProbe(b);
            callEnabled(corners, panel, 2_000);
            long before = allocatedBytes();
            callEnabled(corners, panel, 10_000);
            min = Math.min(min, allocatedBytes() - before);
            FrameDetailTelemetry.stopForProbe();
        }
        check("D-2a detail 开启时 10,000 轮全部钩子零分配", min == 0L,
                "minDelta=" + min + " 字节");
        check("D-2b 源码无热路径字符串/IO/锁",
                !containsAny(readSource(TELEMETRY_DIR + "FrameDetailTelemetry.java"),
                        "StringBuilder", "String.format", "Files.", "synchronized"),
                "见 FrameDetailTelemetry 源码");
    }

    private static void callEnabled(TrailCorner[] corners, CaretTrailPanel panel, int n) {
        for (int i = 0; i < n; i++) {
            FrameDetailTelemetry.beginTick(1, i, i, i, i, null);
            FrameDetailTelemetry.tickTiming(6_944_444L, 6_944_444L, false, 0);
            FrameDetailTelemetry.targetReadStart();
            FrameDetailTelemetry.targetReadEnd(0L, false);
            FrameDetailTelemetry.tickSpringBegin(1, 0);
            FrameDetailTelemetry.trailBegin(0, 42, 0, 100, 100, 8, 20, corners, false);
            FrameDetailTelemetry.trailEnd();
            FrameDetailTelemetry.quadAdded(0, panel);
            long repaintStart = FrameDetailTelemetry.beforeRepaint();
            FrameDetailTelemetry.afterRepaint(repaintStart, 0, 0, 10, 10);
            FrameDetailTelemetry.paintStart(1, i, 0, 0, 10, 10, 0, 0, i, 100L);
            FrameDetailTelemetry.paintEnd(i + 1L);
            FrameDetailTelemetry.onClear("clear-trail");
            FrameDetailTelemetry.onCaretEvent(1, i);
            FrameDetailTelemetry.endTick(i + 1L);
        }
    }

    // ==================== D-3 rawDt / dt / recovery ====================

    private static void d3() {
        TelemetryDetailBuffers b = new TelemetryDetailBuffers(8, 8);
        FrameDetailTelemetry.attachForProbe(b);
        FrameDetailTelemetry.beginTick(7, 0, 1000L, 900L, 950L, null);
        FrameDetailTelemetry.tickTiming(25_000_000L, 8_000_000L, true, 1);
        FrameDetailTelemetry.targetReadEnd(0L, true);
        FrameDetailTelemetry.endTick(2000L);
        check("D-3a 短 recovery：rawDt 原值 / dt=8ms / code=1",
                b.tickRawDtNs[0] == 25_000_000L && b.tickDtNs[0] == 8_000_000L
                        && b.tickRecovery[0] == 1 && b.tickRecoveryCode[0] == 1,
                "raw=" + b.tickRawDtNs[0] + " dt=" + b.tickDtNs[0]
                        + " rec=" + b.tickRecovery[0] + " code=" + b.tickRecoveryCode[0]);
        FrameDetailTelemetry.beginTick(7, 1, 3000L, 2900L, 2950L, null);
        FrameDetailTelemetry.tickTiming(600_000_000L, 600_000_000L, true, 2);
        FrameDetailTelemetry.endTick(4000L);
        check("D-3b 长 recovery：dt=rawDt / code=2",
                b.tickDtNs[1] == 600_000_000L && b.tickRecoveryCode[1] == 2,
                "dt=" + b.tickDtNs[1] + " code=" + b.tickRecoveryCode[1]);
        FrameDetailTelemetry.beginTick(7, 2, 5000L, Long.MIN_VALUE, Long.MIN_VALUE, null);
        FrameDetailTelemetry.tickTiming(6_944_444L, 6_944_444L, false, 0);
        FrameDetailTelemetry.endTick(6000L);
        check("D-3c 无 recovery / 未知 due-posted 保持哨兵",
                b.tickRecoveryCode[2] == 0
                        && b.tickDueNs[2] == Long.MIN_VALUE
                        && b.tickPostedNs[2] == Long.MIN_VALUE,
                "code=" + b.tickRecoveryCode[2] + " due=" + b.tickDueNs[2]);
        FrameDetailTelemetry.stopForProbe();
    }

    // ==================== D-4 只记 TARGET ====================

    private static void d4() {
        TelemetryDetailBuffers b = new TelemetryDetailBuffers(8, 8);
        FrameDetailTelemetry.attachForProbe(b);
        TrailCorner[] corners = corners();
        FrameDetailTelemetry.beginTick(1, 0, 0L, 0L, 0L, null);
        FrameDetailTelemetry.tickSpringBegin(1, 0);
        FrameDetailTelemetry.trailBegin(0, 1, 0, 0, 0, 1, 1, corners, false);
        FrameDetailTelemetry.trailEnd();
        FrameDetailTelemetry.endTick(1L);
        FrameDetailTelemetry.beginNonTargetTick();
        FrameDetailTelemetry.trailBegin(0, 2, 0, 0, 0, 1, 1, corners, false);
        FrameDetailTelemetry.trailEnd();
        FrameDetailTelemetry.endTick(2L);
        FrameDetailTelemetry.beginTick(3, 1, 3L, 3L, 3L, null);
        FrameDetailTelemetry.endTick(4L);
        check("D-4a 只记 TARGET tick 行", b.tickCount() == 2 && b.trailCount() == 1,
                "ticks=" + b.tickCount() + " trails=" + b.trailCount());
        check("D-4b 非 TARGET 不伪造 trail 行", b.trailTickSeq[0] == 0,
                "firstTrailTick=" + b.trailTickSeq[0]);
        FrameDetailTelemetry.stopForProbe();
    }

    // ==================== D-5 多 trail 不串位 ====================

    private static void d5() {
        TelemetryDetailBuffers b = new TelemetryDetailBuffers(8, 16);
        FrameDetailTelemetry.attachForProbe(b);
        TrailCorner[] a = corners();
        TrailCorner[] c = corners();
        a[0].placeAt(10, 20);
        c[0].placeAt(30, 40);
        FrameDetailTelemetry.beginTick(1, 0, 0L, 0L, 0L, null);
        FrameDetailTelemetry.trailBegin(0, 111, 3, 100, 100, 8, 20, a, false);
        FrameDetailTelemetry.trailEnd();
        FrameDetailTelemetry.trailBegin(1, 222, 4, 200, 100, 8, 20, c, false);
        FrameDetailTelemetry.trailEnd();
        FrameDetailTelemetry.endTick(1L);
        check("D-5a 两 trail 的 ordinal/id/line/坐标不串",
                b.trailCount() == 2
                        && b.trailOrdinal[0] == 0 && b.trailOrdinal[1] == 1
                        && b.trailId[0] == 111 && b.trailId[1] == 222
                        && b.trailCurrentLine[0] == 3 && b.trailCurrentLine[1] == 4
                        && b.trailX0[0] == 10.0 && b.trailX0[1] == 30.0,
                "row0=" + b.trailOrdinal[0] + "/" + b.trailId[0] + "/" + b.trailX0[0]
                        + " row1=" + b.trailOrdinal[1] + "/" + b.trailId[1] + "/" + b.trailX0[1]);
        FrameDetailTelemetry.stopForProbe();
    }

    // ==================== D-6 面积 / 角序 / 非有限 ====================

    private static void d6() {
        double rect = TelemetryDetailWriter.quadArea(0, 0, 8, 0, 8, 20, 0, 20);
        double para = TelemetryDetailWriter.quadArea(0, 0, 10, 0, 14, 20, 4, 20);
        check("D-6a 鞋带面积：矩形 160 / 平行四边形 200",
                Math.abs(rect - 160.0) < 1e-9 && Math.abs(para - 200.0) < 1e-9,
                "rect=" + rect + " para=" + para);
        TelemetryDetailBuffers b = new TelemetryDetailBuffers(8, 8);
        FrameDetailTelemetry.attachForProbe(b);
        TrailCorner[] bad = corners();
        bad[0].placeAt(Double.NaN, 1.0);
        FrameDetailTelemetry.beginTick(1, 0, 0L, 0L, 0L, null);
        FrameDetailTelemetry.trailBegin(0, 1, 0, 0, 0, 1, 1, bad, false);
        FrameDetailTelemetry.trailEnd();
        check("D-6b 非有限坐标保留 NaN 并置 data flag",
                Double.isNaN(b.trailX0[0])
                        && (b.trailFlags[0] & TelemetryDetailBuffers.DetailFlags.NON_FINITE) != 0,
                "x0=" + b.trailX0[0] + " flags=" + b.trailFlags[0]);
        FrameDetailTelemetry.stopForProbe();
    }

    // ==================== D-7 短路 / unresolved ====================

    private static void d7() throws Exception {
        Object trail = newSpringTrail();
        stSetTarget(trail, 100, 100, 8, 20);
        stChars(trail, 0);
        stSetTarget(trail, 112, 100, 8, 20);
        TrailCorner[] corners = stCorners(trail);
        TelemetryDetailBuffers b = new TelemetryDetailBuffers(8, 8);
        FrameDetailTelemetry.attachForProbe(b);
        FrameDetailTelemetry.beginTick(1, 0, 0L, 0L, 0L, null);
        FrameDetailTelemetry.tickTiming(500_000_000L, 500_000_000L, false, 0);
        // update 前的目标必须是 SpringTrail 当前的新目标（112），不是旧目标。
        FrameDetailTelemetry.trailBegin(0, 1, 0, 112, 100, 8, 20, corners, true);
        stUpdate(trail, 0.5);
        FrameDetailTelemetry.trailEnd();
        check("D-7a 时长 <= dt 且更新前 X 偏移非零 → X 轴 4 个短路位",
                b.trailLengthShortMask[0] == 0x55,
                "mask=0x" + Integer.toHexString(b.trailLengthShortMask[0]));

        Object still = newSpringTrail();
        stSetTarget(still, 100, 100, 8, 20);
        TrailCorner[] sc = stCorners(still);
        sc[0].placeAt(sc[0].getCurrentX() + 0.0005, sc[0].getCurrentY());
        FrameDetailTelemetry.beginTick(1, 1, 1L, 1L, 1L, null);
        FrameDetailTelemetry.tickTiming(1_000_000L, 1_000_000L, false, 0);
        FrameDetailTelemetry.trailBegin(0, 2, 0, 100, 100, 8, 20, sc, false);
        stUpdate(still, 0.001);
        FrameDetailTelemetry.trailEnd();
        check("D-7b 时长 > dt 的微小偏移归零 → unresolved，不误标时长短路",
                (b.trailUnresolvedMask[1] & 0x1) != 0
                        && (b.trailLengthShortMask[1] & 0x1) == 0,
                "unresolved=0x" + Integer.toHexString(b.trailUnresolvedMask[1])
                        + " short=0x" + Integer.toHexString(b.trailLengthShortMask[1]));
        check("D-7c clamp 无法从 UI 侧区分 → clamp_mask=0 且行带 CLAMP_UNOBSERVABLE",
                b.trailClampMask[0] == 0
                        && (b.trailFlags[0] & TelemetryDetailBuffers.DetailFlags.CLAMP_UNOBSERVABLE) != 0,
                "clamp=" + b.trailClampMask[0] + " flags=" + b.trailFlags[0]);
        FrameDetailTelemetry.stopForProbe();
    }

    // ==================== D-8 quad 快照 / clear ====================

    private static void d8() {
        FrameTelemetry.startForProbe(1000);
        TelemetryDetailBuffers b = new TelemetryDetailBuffers(8, 16);
        FrameDetailTelemetry.attachForProbe(b);
        CaretTrailPanel panel = panel();
        panel.beginQuads();
        panel.addQuad(new double[]{1, 2, 3, 4}, new double[]{5, 6, 7, 8}, 0.5f);
        FrameTelemetry.beginTick(1, 1, true, true, false, 0L, 0L, 0L, null);
        FrameTelemetry.detailQuadAdded(0, panel);
        panel.clearCorners("not-showing");
        FrameTelemetry.endTick(1, 1L, 0L);
        check("D-8a quad 快照读真实面板槽位",
                b.quadCount() == 1 && b.quadX0[0] == 1.0 && b.quadX3[0] == 4.0
                        && Math.abs(b.quadGlow[0] - 0.5f) < 1e-6,
                "x0=" + b.quadX0[0] + " x3=" + b.quadX3[0] + " glow=" + b.quadGlow[0]);
        check("D-8b clearCorners(reason) 记次数与原因位",
                b.tickClearCount[0] == 1 && b.tickClearMask[0] == 1,
                "count=" + b.tickClearCount[0] + " mask=" + b.tickClearMask[0]);
        FrameDetailTelemetry.stopForProbe();
        FrameTelemetry.stopForProbe();
    }

    // ==================== D-9 repaint / paint 配对 ====================

    private static void d9() {
        FrameTelemetry.startForProbe(1000);
        TelemetryDetailBuffers b = new TelemetryDetailBuffers(1000, 2000);
        FrameDetailTelemetry.attachForProbe(b);
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(
                1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics g = image.createGraphics();
        g.setClip(0, 0, 10, 10);
        try {
            // 真实生产顺序：tick 内 repaint 请求 → endTick → Swing 之后才 paint。
            FrameTelemetry.beginTick(1, 1, true, true, false, 0L, 0L, 0L, null);
            repaint3();
            FrameTelemetry.endTick(1, 300L, 8_000_000L);
            FrameTelemetry.onPaintStart(1, g, 400L);
            FrameTelemetry.onPaintEnd(1, 500L);
            FrameTelemetry.beginTick(1, 2, true, true, false, 0L, 0L, 0L, null);
            repaint2();
            FrameTelemetry.endTick(1, 600L, 8_000_000L);
            FrameTelemetry.onPaintStart(1, g, 700L);
            FrameTelemetry.onPaintEnd(1, 800L);
            check("D-9a 3 请求 → 1 paint：coalesced=3 / earliest_seq=0",
                    b.paintCount() == 2 && b.paintCoalesced[0] == 3
                            && b.paintEarliestSeq[0] == 0,
                    "paints=" + b.paintCount() + " coalesced=" + b.paintCoalesced[0]
                            + " earliest=" + b.paintEarliestSeq[0]);
            check("D-9b 两个 tick 共 5 个请求，request_seq 与原始矩形可回溯",
                    b.repaintCount() == 5 && b.repaintSeq[0] == 0 && b.repaintSeq[2] == 2
                            && b.repaintW[1] == 10 && b.repaintH[2] == 10,
                    "repaints=" + b.repaintCount() + " seq2=" + b.repaintSeq[2]);
            check("D-9c 第二 tick 2 请求 → 1 paint，序号可回溯",
                    b.paintCount() == 2 && b.paintCoalesced[1] == 2
                            && b.paintEarliestSeq[1] == 3,
                    "coalesced2=" + b.paintCoalesced[1] + " earliest2=" + b.paintEarliestSeq[1]);
        } finally {
            g.dispose();
            FrameDetailTelemetry.stopForProbe();
            FrameTelemetry.stopForProbe();
        }
    }

    private static void repaint3() {
        repaintOne();
        repaintOne();
        repaintOne();
    }

    private static void repaint2() {
        repaintOne();
        repaintOne();
    }

    /** 真实调用点顺序：调用前取时刻 → repaint → C1 请求 → detail 前后配对。 */
    private static void repaintOne() {
        long start = FrameTelemetry.detailBeforeRepaint();
        FrameTelemetry.onRepaintRequest(1, 0, 0, 10, 10);
        FrameTelemetry.detailAfterRepaint(start, 0, 0, 10, 10);
    }

    // ==================== D-10 事件关联 ====================

    private static void d10() {
        FrameTelemetry.startForProbe(100);
        TelemetryDetailBuffers b = new TelemetryDetailBuffers(16, 16);
        FrameDetailTelemetry.attachForProbe(b);
        // 真实生产顺序：caret 事件发生在上一次 tick 结束后。
        FrameTelemetry.beginTick(1, 1, true, true, false, 0L, 0L, 0L, null);
        FrameTelemetry.endTick(1, 1L, 0L);
        FrameTelemetry.onCaretPositionChanged(1);
        FrameTelemetry.markE01();
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(
                1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics g = image.createGraphics();
        g.setClip(0, 0, 10, 10);
        FrameTelemetry.beginTick(1, 2, true, true, false, 0L, 0L, 0L, null);
        FrameTelemetry.endTick(1, 2L, 0L);
        FrameTelemetry.onPaintStart(1, g, 3L);
        FrameTelemetry.onPaintEnd(1, 4L);
        g.dispose();
        check("D-10a caret 与 manual-e01 都写事件流并带最近 TARGET 关联",
                b.eventCount() == 2 && b.eventKind[0] == 0 && b.eventKind[1] == 1
                        && b.eventTickSeq[0] == 0 && b.eventTickSeq[1] == 0,
                "events=" + b.eventCount() + " kind0=" + b.eventKind[0]
                        + " kind1=" + b.eventKind[1]);
        check("D-10c paint 跨 tick 关联到未消费 caret 事件序号",
                b.paintCount() == 1 && b.paintCaretEventSeq[0] == 0,
                "paintCaretSeq=" + (b.paintCount() > 0 ? b.paintCaretEventSeq[0] : -1));
        String src = readSource(TELEMETRY_DIR + "FrameDetailTelemetry.java");
        check("D-10b 不采集文本/键名/按键内容",
                !containsAny(src, "getDocument", "getText(", "KeyEvent", "Document"),
                "FrameDetailTelemetry 源码");
        FrameDetailTelemetry.stopForProbe();
        FrameTelemetry.stopForProbe();
    }

    // ==================== D-11 schema ====================

    private static void d11() throws Exception {
        check("D-11a schema=1 表头与 C1 逐字一致（14 列）",
                TelemetryReportWriter.CSV_HEADER.equals(
                        "schema=1,tick_seq,trace_id,start_ns,end_ns,due_ns,posted_ns,"
                                + "expected_delay_ns,active,prewarm,tick_cost_ns,"
                                + "dispatch_sleep_ns,dispatch_edt_wait_ns,tick_lateness_ns")
                        && TelemetryReportWriter.CSV_HEADER.split(",", -1).length == 14,
                "cols=" + TelemetryReportWriter.CSV_HEADER.split(",", -1).length);
        Path dir = Files.createTempDirectory("e01-probe-");
        try {
            TelemetryDetailBuffers b = new TelemetryDetailBuffers(8, 16);
            FrameDetailTelemetry.attachForProbe(b);
            TrailCorner[] bad = corners();
            bad[0].placeAt(Double.NaN, 1.0);
            FrameDetailTelemetry.beginTick(1, 0, 0L, 0L, 0L, null);
            FrameDetailTelemetry.tickTiming(1L, 2L, false, 0);
            FrameDetailTelemetry.trailBegin(0, 1, 0, 0, 0, 1, 1, bad, false);
            FrameDetailTelemetry.trailEnd();
            FrameDetailTelemetry.beforeRepaint();
            FrameDetailTelemetry.afterRepaint(1L, 0, 0, 10, 10);
            FrameDetailTelemetry.paintStart(1, 1L, 0, 0, 10, 10, 1, 0, 1L, 100L);
            FrameDetailTelemetry.paintEnd(2L);
            FrameDetailTelemetry.onCaretEvent(1, 1L);
            FrameDetailTelemetry.endTick(3L);
            FrameDetailTelemetry.stopForProbe();
            TelemetryDetailWriter.DetailWriteResult r =
                    TelemetryDetailWriter.write(b, dir, "probe");
            check("D-11b detail 写文件成功且 6 份文件列数一致", r.ok && allColumnsConsistent(r),
                    r.ok ? "ok" : r.error);
            check("D-11c NaN 写为 NaN 文本（不静默变 0）",
                    Files.readString(r.paths[1], StandardCharsets.UTF_8).contains("NaN"),
                    "detail-trails 含 NaN");
            check("D-11d 未知整型写空单元格（不写 0）",
                    emptyCellAt(r.paths[0], 13),
                    "detail-ticks target_read_ns 列为空");
        } finally {
            deleteRecursively(dir);
        }
    }

    /** detail-ticks 第 1 条数据行的第 column 个单元格是否为空。 */
    private static boolean emptyCellAt(Path path, int column) throws Exception {
        List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
        if (lines.size() < 2) {
            return false;
        }
        String[] cells = lines.get(1).split(",", -1);
        return column < cells.length && cells[column].isEmpty();
    }

    private static boolean allColumnsConsistent(TelemetryDetailWriter.DetailWriteResult r)
            throws Exception {
        for (Path path : r.paths) {
            List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
            int expected = lines.get(0).split(",", -1).length;
            for (int k = 1; k < lines.size(); k++) {
                if (lines.get(k).split(",", -1).length != expected) {
                    return false;
                }
            }
        }
        return true;
    }

    // ==================== D-12 有界 / 满即停 ====================

    private static void d12() {
        TelemetryDetailBuffers b = new TelemetryDetailBuffers(2, 2);
        FrameDetailTelemetry.attachForProbe(b);
        FrameDetailTelemetry.beginTick(1, 0, 0L, 0L, 0L, null);
        FrameDetailTelemetry.endTick(1L);
        FrameDetailTelemetry.beginTick(1, 1, 1L, 1L, 1L, null);
        FrameDetailTelemetry.endTick(2L);
        FrameDetailTelemetry.beginTick(1, 2, 2L, 2L, 2L, null);
        FrameDetailTelemetry.endTick(3L);
        check("D-12a tick 满后不回绕（保持 2 行）且 isFull=true",
                b.tickCount() == 2 && b.isFull(),
                "ticks=" + b.tickCount() + " full=" + b.isFull());
        String src = readSource(TELEMETRY_DIR + "FrameTelemetry.java");
        check("D-12b endTick 的停止条件包含 detail 满",
                src.contains("b.isFull() || FrameDetailTelemetry.isFull()"),
                "FrameTelemetry.endTick");
        FrameDetailTelemetry.stopForProbe();
    }

    // ==================== D-13 失败不静默 ====================

    private static void d13() throws Exception {
        TelemetryDetailBuffers b = new TelemetryDetailBuffers(4, 4);
        // 跨平台：先建一个普通文件，再把它当目录用 → createDirectories 必须失败。
        Path file = Files.createTempFile("e01-probe-file-", ".tmp");
        TelemetryDetailWriter.DetailWriteResult r;
        try {
            r = TelemetryDetailWriter.write(b, file.resolve("x"), "probe");
        } finally {
            Files.deleteIfExists(file);
        }
        check("D-13a detail 写文件失败返回错误（不静默）",
                !r.ok && r.error != null && !r.error.isEmpty(),
                "ok=" + r.ok + " error=" + r.error);
        String src = readSource(TELEMETRY_DIR + "FrameDetailTelemetry.java");
        check("D-13b 每个 detail 钩子都有 Throwable 保护（>=10 处）",
                countOccurrences(src, "catch (Throwable") >= 10,
                "catch=" + countOccurrences(src, "catch (Throwable"));
        check("D-13c 失败通知走既有 publish 错误分支",
                readSource(TELEMETRY_DIR + "FrameTelemetry.java")
                        .contains("target.error(\"帧测量报告失败\""),
                "FrameTelemetry.publish");
    }

    // ==================== D-14 边界 ====================

    private static void d14() throws Exception {
        boolean clean = true;
        try (Stream<Path> files = Files.walk(root.resolve(CORE_DIR))) {
            List<Path> list = new ArrayList<>();
            files.filter(p -> p.toString().endsWith(".java")).forEach(list::add);
            for (Path p : list) {
                if (Files.readString(p, StandardCharsets.UTF_8).contains("ui.telemetry")) {
                    clean = false;
                }
            }
        }
        check("D-14a core 不依赖 ui.telemetry", clean, "core 源码扫描");
        String src = readSource(TELEMETRY_DIR + "FrameDetailTelemetry.java");
        check("D-14b detail 层不引用 CursorDiag / RenderScheduler",
                !src.contains("CursorDiag") && !src.contains("RenderScheduler"),
                "FrameDetailTelemetry 源码");
        check("D-14c 没有新增设置字段（SettingsField.FIELDS 仍 29）",
                SettingsField.FIELDS.size() == 29,
                "fields=" + SettingsField.FIELDS.size());
    }

    // ==================== 工具 ====================

    private static TrailCorner[] corners() {
        NeovideConfig cfg = new NeovideConfig();
        return new TrailCorner[]{
                new TrailCorner(-0.5, -0.5, cfg),
                new TrailCorner(0.5, -0.5, cfg),
                new TrailCorner(0.5, 0.5, cfg),
                new TrailCorner(-0.5, 0.5, cfg)
        };
    }

    private static CaretTrailPanel panel() {
        return new CaretTrailPanel(new NeovideConfig());
    }

    private static Object newSpringTrail() throws Exception {
        NeovideConfig cfg = new NeovideConfig();
        cfg.animationLength = 0.1f;
        cfg.shortAnimationLength = 0.11f;
        cfg.trailSize = 1.0f;
        cfg.typingMaxChars = 3f;
        cfg.trailFactors = com.github.yyyolo7a79.neovidecursor.settings
                .NeovideCursorSettings.deriveTrailFactors(4.5f, 0f, 0f);
        Class<?> st = Class.forName(
                "com.github.yyyolo7a79.neovidecursor.ui.SpringTrail");
        Constructor<?> ctor = st.getDeclaredConstructor(NeovideConfig.class);
        ctor.setAccessible(true);
        return ctor.newInstance(cfg);
    }

    private static void stSetTarget(Object trail, double cx, double cy, double w, double h)
            throws Exception {
        Method m = trail.getClass().getDeclaredMethod("setTarget",
                double.class, double.class, double.class, double.class);
        m.setAccessible(true);
        m.invoke(trail, cx, cy, w, h);
    }

    private static void stChars(Object trail, int chars) throws Exception {
        Method m = trail.getClass().getDeclaredMethod("applyCharsMoved", int.class);
        m.setAccessible(true);
        m.invoke(trail, chars);
    }

    private static void stUpdate(Object trail, double dt) throws Exception {
        Method m = trail.getClass().getDeclaredMethod("update", double.class);
        m.setAccessible(true);
        m.invoke(trail, dt);
    }

    private static TrailCorner[] stCorners(Object trail) throws Exception {
        Field f = trail.getClass().getDeclaredField("corners");
        f.setAccessible(true);
        return (TrailCorner[]) f.get(trail);
    }

    private static long allocatedBytes() {
        return ALLOC_BEAN.getThreadAllocatedBytes(THREAD_ID);
    }

    private static Path locateRepoRoot() {
        String p = System.getProperty("neovide.repo");
        if (p != null && Files.isRegularFile(Paths.get(p, "CLAUDE.md"))) {
            return Paths.get(p);
        }
        Path cur = Paths.get("").toAbsolutePath();
        for (int i = 0; i < 6 && cur != null; i++) {
            if (Files.isRegularFile(cur.resolve("CLAUDE.md"))) {
                return cur;
            }
            cur = cur.getParent();
        }
        return null;
    }

    private static String readSource(String rel) {
        try {
            return Files.readString(root.resolve(rel), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    private static boolean containsAny(String src, String... needles) {
        for (String n : needles) {
            if (src.contains(n)) {
                return true;
            }
        }
        return false;
    }

    private static int countOccurrences(String src, String needle) {
        int count = 0;
        int idx = 0;
        while ((idx = src.indexOf(needle, idx)) >= 0) {
            count++;
            idx += needle.length();
        }
        return count;
    }

    private static void deleteRecursively(Path dir) {
        try (Stream<Path> files = Files.walk(dir)) {
            files.sorted((a, b) -> b.getNameCount() - a.getNameCount())
                    .forEach(p -> {
                        try {
                            Files.deleteIfExists(p);
                        } catch (Exception ignored) {
                            // 临时目录清理失败不影响断言
                        }
                    });
        } catch (Exception ignored) {
            // 同上
        }
    }

    private static void check(String name, boolean ok, String detail) {
        if (ok) {
            pass++;
            System.out.println("  PASS  " + name + "   [" + detail + "]");
        } else {
            fail++;
            System.out.println("  FAIL  " + name + "   [" + detail + "]");
        }
    }

    private static void finish() {
        System.out.printf(Locale.ROOT,
                "%n=== V-FRAME-DETAIL-TELEMETRY 结果：PASS %d，FAIL %d ===%n", pass, fail);
        if (fail > 0) {
            System.out.println("V-FRAME-DETAIL-TELEMETRY RESULT: FAILED");
            System.exit(1);
        }
        System.out.println("V-FRAME-DETAIL-TELEMETRY RESULT: ALL PASS");
    }
}
