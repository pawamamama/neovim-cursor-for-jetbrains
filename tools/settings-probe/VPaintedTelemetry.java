import com.github.yyyolo7a79.neovidecursor.core.NeovideConfig;
import com.github.yyyolo7a79.neovidecursor.core.TrailCorner;
import com.github.yyyolo7a79.neovidecursor.settings.NeovideCursorSettings;
import com.github.yyyolo7a79.neovidecursor.ui.CaretTrailPanel;
import com.github.yyyolo7a79.neovidecursor.ui.telemetry.FrameDetailTelemetry;
import com.github.yyyolo7a79.neovidecursor.ui.telemetry.FrameTelemetry;
import com.github.yyyolo7a79.neovidecursor.ui.telemetry.TelemetryDetailBuffers;
import com.github.yyyolo7a79.neovidecursor.ui.telemetry.TelemetryDetailWriter;
import com.sun.management.ThreadMXBean;

import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * V-PAINTED-TELEMETRY —— detail-painted（第七条 detail 流）守门（2026-11-17）。
 *
 * <p><b>它抓什么 bug</b>：0.9.163 起 paint 画的是「paint 时刻外推 / R4 回退」的几何，
 * 而既有 detail-quads 只记 tick 时刻几何 —— 「算到了但没画」「画出去没被擦掉」
 * 两个问题都没有数据可查。本探针守新流：
 * <ul>
 *   <li>P-1 表头 22 列、列名与文档一致；</li>
 *   <li>P-2 关闭零分配（观测钩子本身）；</li>
 *   <li>P-3 生产入口分别构造出 tick / tick(gate=true 不外推) / fallback-old / fixed 四种来源；
 *       gate=true 的完整 paint 坐标 = 同帧 tick 快照、外推时长 0（2026-11-22 N2-zero 契约）；</li>
 *   <li>P-8 gate=false（拖选 / 方向键 / 点击）仍构造出 extrapolated：坐标 ≠ tick 快照、外推时长 &gt; 0；</li>
 *   <li>P-4 paint_seq 与 detail-paints 同号；tick_seq / trail_ordinal 与 detail-quads 对齐；</li>
 *   <li>P-5 辉光开时涂色包围盒严格大于四角包围盒、关时相等；glow_layers 如实；</li>
 *   <li>P-6 写盘 22 列、来源文本正确；</li>
 *   <li>P-7 既有六条流的表头逐字不变。</li>
 * </ul>
 *
 * <p><b>变异测试</b>（REPORT 记录）：删掉 paintQuad 里的记录调用 → P-3a 红；
 * 把 geometry_source 恒写 tick → P-3b 红。
 *
 * <p>探针不复刻算法：几何全部来自生产 {@code SpringTrail.updateClocked} /
 * {@code CaretTrailPanel.paintComponent}；时钟推进用真实 nanoTime + 短 sleep
 * （与 VFirstFrameClock AC-7 同一策略，带重试防机器忙误报）。
 */
public final class VPaintedTelemetry {

    private static int pass;
    private static int fail;

    private static final ThreadMXBean ALLOC_BEAN =
            (ThreadMXBean) ManagementFactory.getThreadMXBean();
    private static final long THREAD_ID = Thread.currentThread().getId();

    private static final double W = 2.0;
    private static final double H = 20.0;
    private static final double NOMINAL_DT = 1.0 / 240;
    private static final double MAX_DT = 1.0 / 30;
    private static final int PAD = 11;
    private static final int PANEL_W = 1600;
    private static final int PANEL_H = 1000;
    private static final int TRACE = 1;

    public static void main(String[] args) throws Exception {
        System.out.println("=== V-PAINTED-TELEMETRY：detail-painted 第七条流守门（P-1..P-7）===");
        p1();
        p2();
        p7();
        // P-3..P-6 依赖真实时间（外推量 = paintStart − clock），带重试。
        boolean done = false;
        for (int attempt = 1; attempt <= 5 && !done; attempt++) {
            done = p3to6();
        }
        if (!done) {
            check("P-3..P-6 时间窗口：5 次尝试外推都被 MAX_DT 钳平，无法可靠判定", false,
                    "tick→paint 间隔持续过长（机器太忙或计时异常）");
        }
        // P-8：gate=false 的纯 R3 外推（2026-11-22 N2-zero 契约变更后的 extrapolated 守门）
        p8();
        finish();
    }

    // ==================== P-1 表头 ====================

    private static void p1() {
        String expected = "schema=2,paint_seq,trail_ordinal,x0,y0,x1,y1,x2,y2,x3,y3,"
                + "geometry_source,extrapolate_dt_ns,glow_layers,glow_width_px,"
                + "painted_min_x,painted_min_y,painted_max_x,painted_max_y,quad_paint_ns,"
                + "tick_seq,data_flags";
        check("P-1a PAINTED_HEADER 22 列且列名与文档一致",
                TelemetryDetailWriter.PAINTED_HEADER.equals(expected)
                        && TelemetryDetailWriter.PAINTED_HEADER.split(",", -1).length == 22,
                "cols=" + TelemetryDetailWriter.PAINTED_HEADER.split(",", -1).length);
    }

    // ==================== P-2 关闭零分配 ====================

    private static void p2() {
        FrameTelemetry.stopForProbe();
        FrameDetailTelemetry.stopForProbe();
        check("P-2a 默认关闭时绘制观测入口为关", !FrameTelemetry.isPaintedTelemetryEnabled(),
                "enabled=" + FrameTelemetry.isPaintedTelemetryEnabled());
        CaretTrailPanel panel = new CaretTrailPanel(config());
        panel.setBounds(0, 0, PANEL_W, PANEL_H);
        panel.beginQuads();
        panel.addQuad(new double[]{100, 102, 102, 100}, new double[]{100, 100, 120, 120}, 1f);
        // 预热（类加载 / JIT 的分配不算）
        for (int i = 0; i < 1_000; i++) {
            FrameDetailTelemetry.quadPainted(0, panel, 1, 2, 3, 4, 5, 6, 7, 8,
                    (byte) 0, 0L, 8, 4f, 0, 0, 10, 10, 100L);
            FrameTelemetry.isPaintedTelemetryEnabled();
        }
        long minHook = Long.MAX_VALUE;
        for (int round = 0; round < 5; round++) {
            long before = ALLOC_BEAN.getThreadAllocatedBytes(THREAD_ID);
            for (int i = 0; i < 100_000; i++) {
                FrameDetailTelemetry.quadPainted(0, panel, 1, 2, 3, 4, 5, 6, 7, 8,
                        (byte) 0, 0L, 8, 4f, 0, 0, 10, 10, 100L);
                FrameTelemetry.isPaintedTelemetryEnabled();
            }
            minHook = Math.min(minHook, ALLOC_BEAN.getThreadAllocatedBytes(THREAD_ID) - before);
        }
        check("P-2b 关闭时 quadPainted 钩子 100,000 次零分配", minHook == 0L,
                "minDelta=" + minHook + " 字节");
    }

    private static void paintOnce(CaretTrailPanel panel, BufferedImage img, Rectangle clip) {
        Graphics2D g = img.createGraphics();
        try {
            if (clip != null) {
                g.setClip(clip);
            }
            panel.paint(g);
        } finally {
            g.dispose();
        }
    }

    // ==================== P-7 既有六条流表头不变 ====================

    private static void p7() {
        check("P-7a TICKS_HEADER 不变", TelemetryDetailWriter.TICKS_HEADER.equals(
                "schema=2,tick_seq,trace_id,start_ns,end_ns,raw_dt_ns,dt_ns,due_ns,posted_ns,"
                        + "dispatch_sleep_ns,dispatch_edt_wait_ns,recovery,recovery_dt_code,"
                        + "target_read_ns,target_changed,trail_count,quad_count_before,"
                        + "quad_count_after,clear_count,clear_mask,spring_tick_count,"
                        + "jump_count,data_flags"), "");
        check("P-7b TRAILS_HEADER 不变", TelemetryDetailWriter.TRAILS_HEADER.equals(
                "schema=2,tick_seq,trail_ordinal,trail_id,current_line,target_cx,target_cy,"
                        + "target_w,target_h,target_changed,x0,y0,x1,y1,x2,y2,x3,y3,area_px2,"
                        + "duration_ms0,duration_ms1,duration_ms2,duration_ms3,"
                        + "length_short_circuit_mask,unresolved_reset_mask,clamp_mask,"
                        + "jump_mask,data_flags"), "");
        check("P-7c QUADS_HEADER 不变", TelemetryDetailWriter.QUADS_HEADER.equals(
                "schema=2,tick_seq,quad_ordinal,x0,y0,x1,y1,x2,y2,x3,y3,glow"), "");
        check("P-7d REPAINTS_HEADER 不变", TelemetryDetailWriter.REPAINTS_HEADER.equals(
                "schema=2,tick_seq,request_seq,trace_id,request_start_ns,request_end_ns,"
                        + "x,y,w,h,area_px2,data_flags"), "");
        check("P-7e PAINTS_HEADER 不变", TelemetryDetailWriter.PAINTS_HEADER.equals(
                "schema=2,paint_seq,trace_id,start_ns,end_ns,clip_x,clip_y,clip_w,clip_h,"
                        + "clip_area_px2,coalesced,earliest_request_seq,earliest_request_ns,"
                        + "union_area_px2,caret_event_seq,caret_event_ns,data_flags"), "");
        check("P-7f EVENTS_HEADER 不变", TelemetryDetailWriter.EVENTS_HEADER.equals(
                "schema=2,event_seq,trace_id,event_ns,event_kind,tick_seq,data_flags"), "");
    }

    // ==================== P-3..P-6 生产链路 ====================

    /**
     * 一整段真实时间序列：跨行 jump → tick → 完整 paint（tick）→ sleep → tick → 完整 paint
     * （gate=true 下仍是 tick，不外推）→ 不完整 paint（fallback-old）→ 旧接口 paint（fixed）。
     * 全程走生产 updateClocked / paintComponent；测量层用 attachForProbe 挂缓冲。
     * gate=false 的 extrapolated 接线由 P-8 单独守门。
     *
     * @return false = 整段耗时超窗（外推可能被 MAX_DT 钳平），需要重试
     */
    private static boolean p3to6() throws Exception {
        NeovideConfig cfg = config();
        Object trail = newTrail(cfg);
        invoke(trail, "setCrossShapeExperiment", new Class<?>[]{boolean.class}, true);
        invoke(trail, "setLeadingSnap", new Class<?>[]{boolean.class}, false);
        setTarget(trail, 400, 300, W, H);
        // 跨行：向下 3 行 + 右移 40px（保证非短跳）
        applyChars(trail, Integer.MAX_VALUE);
        setTarget(trail, 440, 360, W, H);

        CaretTrailPanel panel = new CaretTrailPanel(cfg);
        panel.setBounds(0, 0, PANEL_W, PANEL_H);
        panel.setTraceId(TRACE);
        // setPaintCoverage 是包私有：照 addTrailQuad 用反射（不改生产可见性）。
        Method coverage = CaretTrailPanel.class.getDeclaredMethod("setPaintCoverage",
                int.class, double.class);
        coverage.setAccessible(true);
        coverage.invoke(panel, PAD, MAX_DT);
        BufferedImage img = new BufferedImage(PANEL_W, PANEL_H, BufferedImage.TYPE_INT_ARGB);
        // 预热 Swing 类加载
        panel.beginQuads();
        panel.addQuad(new double[]{1, 3, 3, 1}, new double[]{1, 1, 3, 3}, 0f);
        paintOnce(panel, img, null);

        TelemetryDetailBuffers b = new TelemetryDetailBuffers(1024, 4096);
        FrameTelemetry.startForProbe(1024);
        FrameDetailTelemetry.attachForProbe(b);
        try {
            long t0 = System.nanoTime();
            // ---- tick 1：跨行 jump（R1 步长 = min(dt, nominal)），R2 暂停开始 ----
            FrameTelemetry.beginTick(TRACE, 1, true, true, false, t0, t0, t0, null);
            FrameDetailTelemetry.tickSpringBegin(1, 0);
            TrailCorner[] corners = corners(trail);
            FrameDetailTelemetry.trailBegin(0, 42, 1, 440, 360, W, H, corners, true);
            updateClocked(trail, 0.02, t0, NOMINAL_DT, MAX_DT, false);
            FrameDetailTelemetry.trailEnd();
            double[] tx = new double[4];
            double[] ty = new double[4];
            tickGeometry(trail, tx, ty);
            panel.beginQuads();
            addTrailQuad(panel, trail, tx, ty, 1f);
            FrameDetailTelemetry.quadAdded(0, panel);
            FrameTelemetry.endTick(TRACE, System.nanoTime(), 8_000_000L);

            // ---- paint 1：完整覆盖 → R2 暂停期，delta=0 → tick ----
            long p1 = System.nanoTime();
            FrameTelemetry.onPaintStart(TRACE, graphics(img, null), p1);
            paintOnce(panel, img, null);
            FrameTelemetry.onPaintEnd(TRACE, System.nanoTime());

            // ---- tick 2：非 jump（时钟推进）----
            sleepMs(3);
            long t1 = System.nanoTime();
            FrameTelemetry.beginTick(TRACE, 2, true, true, false, t1, t1, t1, null);
            FrameDetailTelemetry.tickSpringBegin(1, 1);
            FrameDetailTelemetry.trailBegin(0, 42, 1, 440, 360, W, H, corners, false);
            updateClocked(trail, 0.004, t1, NOMINAL_DT, MAX_DT, false);
            FrameDetailTelemetry.trailEnd();
            tickGeometry(trail, tx, ty);
            panel.beginQuads();
            addTrailQuad(panel, trail, tx, ty, 1f);
            FrameDetailTelemetry.quadAdded(0, panel);
            FrameTelemetry.endTick(TRACE, System.nanoTime(), 4_000_000L);

            // ---- paint 2：sleep 后完整覆盖。gate=true（文档行数变化的跨行跳变）：
            //      N2-zero 契约（2026-11-22）下 paintDelta = 0 → 来源 tick，外推时长 0 ----
            // 【2026-11-22 N2-zero 契约变更，非缺陷】旧契约这里会是 extrapolated；
            // gate=false 的 extrapolated 用例移到 P-8，不让本段为了旧断言继续外推。
            sleepMs(3);
            long p2 = System.nanoTime();
            FrameTelemetry.onPaintStart(TRACE, graphics(img, null), p2);
            paintOnce(panel, img, null);
            FrameTelemetry.onPaintEnd(TRACE, System.nanoTime());
            double[] paintedSecond = panel.quadForProbe(0);

            // ---- paint 3：不完整裁剪区 → R4 回退 → fallback-old ----
            sleepMs(2);
            long p3 = System.nanoTime();
            FrameTelemetry.onPaintStart(TRACE, graphics(img, new Rectangle(0, 0, 10, 10)), p3);
            paintOnce(panel, img, new Rectangle(0, 0, 10, 10));
            FrameTelemetry.onPaintEnd(TRACE, System.nanoTime());
            double[] paintedThird = panel.quadForProbe(0);

            // ---- paint 4：旧接口 addQuad（无 trail）→ fixed ----
            panel.beginQuads();
            panel.addQuad(new double[]{50, 52, 52, 50}, new double[]{50, 50, 70, 70}, 1f);
            long p4 = System.nanoTime();
            FrameTelemetry.onPaintStart(TRACE, graphics(img, null), p4);
            paintOnce(panel, img, null);
            FrameTelemetry.onPaintEnd(TRACE, System.nanoTime());

            // ---- paint 5（P-4d，H-1 核心场景）：beginQuads + addTrailQuad 但【不】quadAdded
            //      （模拟非 TARGET tick：几何写入面板但遥测没有 quad 行）→ tick_seq 必须 -1 ----
            panel.beginQuads();
            addTrailQuad(panel, trail, tx, ty, 1f);
            long p5b = System.nanoTime();
            FrameTelemetry.onPaintStart(TRACE, graphics(img, null), p5b);
            paintOnce(panel, img, null);
            FrameTelemetry.onPaintEnd(TRACE, System.nanoTime());

            // 【2026-11-22 N2-zero 契约变更，非缺陷】gate=true 的完整 paint 不再外推，
            // 前四行的来源与耗时无关；仍依赖真实时间的只有 P-8 的 gate=false 外推用例，
            // 它有自己的「外推被 MAX_DT 钳平就重试」守卫。
            if (b.paintedCount() < 4) {
                check("P-3a 四次 paint 各产生一行 painted（共 " + b.paintedCount() + " 行）",
                        false, "paintedCount=" + b.paintedCount());
                return true;
            }
            check("P-3a 五次 paint 各产生一行 painted（含 P-4d 场景）", b.paintedCount() == 5,
                    "rows=" + b.paintedCount());
            check("P-3b 来源序列 = tick / tick / fallback-old / fixed（gate=true 不外推）",
                    b.paintedSource[0] == 0 && b.paintedSource[1] == 0
                            && b.paintedSource[2] == 2 && b.paintedSource[3] == 3,
                    "sources=" + b.paintedSource[0] + "," + b.paintedSource[1] + ","
                            + b.paintedSource[2] + "," + b.paintedSource[3]);
            check("P-3c gate=true 的完整 paint 坐标 = 同帧 tick 几何且外推时长 = 0",
                    !rowDiffersFromQuad(b, 1) && b.paintedExtrapolateDtNs[1] == 0L,
                    "dtNs=" + b.paintedExtrapolateDtNs[1]);
            check("P-3d fallback-old 坐标 = 上一次完整 paint 的几何（逐位）",
                    java.util.Arrays.equals(paintedThird, paintedSecond)
                            && rowEqualsSlot(b, 2, paintedThird),
                    "");
            check("P-3e tick 行外推时长 = 0 且坐标 = 该帧 quad 快照",
                    b.paintedExtrapolateDtNs[0] == 0L && !rowDiffersFromQuad(b, 0), "");
            // 一次 panel.paint(g) 在 Swing 双缓冲下可能触发多次 paintComponent
            //（每层缓冲各一次），detail-paints 与 detail-painted 都会多行 —— 这是
            // 真实生产行为，不是缺陷。断言「严格递增且都能回查到 detail-paints 行」。
            check("P-4a paint_seq 与 detail-paints 同号（递增且可回查）",
                    b.paintedPaintSeq[0] < b.paintedPaintSeq[1]
                            && b.paintedPaintSeq[1] < b.paintedPaintSeq[2]
                            && b.paintedPaintSeq[2] < b.paintedPaintSeq[3]
                            && b.paintedPaintSeq[3] < b.paintCount()
                            && b.paintStartNs[b.paintedPaintSeq[0]] > 0L,
                    "seqs=" + b.paintedPaintSeq[0] + ".." + b.paintedPaintSeq[3]
                            + " paints=" + b.paintCount());
            check("P-4b tick_seq / trail_ordinal 与 detail-quads 对齐",
                    b.paintedTickSeq[0] == b.quadTickSeq[0]
                            && b.paintedTickSeq[1] == b.quadTickSeq[1]
                            && b.paintedTrailOrdinal[0] == 0,
                    "tickSeq=" + b.paintedTickSeq[0] + "/" + b.paintedTickSeq[1]);
            // P-4c（审查 H-1/M-3）：beginQuads 作废映射后的关联契约。
            // paint3（fallback-old）：paint2 之后没有 beginQuads/quadAdded，映射仍指 tick2 行；
            //   画的确是 tick2 写入的几何，关联 tick2 是【正确】语义。
            // paint4（fixed）：beginQuads 已清映射且旧接口不 quadAdded → tick_seq 必须为 -1（空）。
            check("P-4c fallback-old 关联写入该几何的 tick；fixed 行映射已清 → tick_seq=-1",
                    b.paintedTickSeq[2] == b.quadTickSeq[1] && b.paintedTickSeq[3] == -1,
                    "tickSeq2=" + b.paintedTickSeq[2] + " tickSeq3=" + b.paintedTickSeq[3]);
            check("P-4d beginQuads 后无 quadAdded 的 paint → tick_seq=-1（H-1 核心场景）",
                    b.paintedCount() >= 5 && b.paintedTickSeq[4] == -1,
                    "tickSeq4=" + (b.paintedCount() >= 5 ? b.paintedTickSeq[4] : -99));
            // P-4e（santa 第二轮复核 C 守门缺口）：映射按面板归属。
            // ① 面板 A（panel）tick 登记后，面板 B beginQuads 不许清 A 的表：
            //    先重建 A 的 tick+quadAdded，再让 B beginQuads，A paint 必须仍关联。
            // ② B 成为 TARGET 并 quadAdded（归属切换）后，A paint 必须 tick_seq=-1。
            FrameTelemetry.beginTick(TRACE, 3, true, true, false, 0L, 0L,
                    System.nanoTime(), null);
            FrameDetailTelemetry.tickSpringBegin(1, 0);
            FrameDetailTelemetry.trailBegin(0, 42, 1, 440, 360, W, H, corners, false);
            updateClocked(trail, 0.004, System.nanoTime(), NOMINAL_DT, MAX_DT, false);
            FrameDetailTelemetry.trailEnd();
            tickGeometry(trail, tx, ty);
            panel.beginQuads();
            addTrailQuad(panel, trail, tx, ty, 1f);
            FrameDetailTelemetry.quadAdded(0, panel);
            int quadRowA = b.quadCount() - 1;
            FrameTelemetry.endTick(TRACE, System.nanoTime(), 4_000_000L);
            // 面板 B（另一个实例，同 TRACE 也不影响：归属按面板对象判）
            CaretTrailPanel other = new CaretTrailPanel(cfg);
            other.setBounds(0, 0, PANEL_W, PANEL_H);
            other.setTraceId(TRACE);
            other.beginQuads();   // ← 不许清 A 的映射
            other.addQuad(new double[]{1, 3, 3, 1}, new double[]{1, 1, 3, 3}, 0f);
            long p6 = System.nanoTime();
            FrameTelemetry.onPaintStart(TRACE, graphics(img, null), p6);
            paintOnce(panel, img, null);   // A 的 paint：必须仍关联 quadRowA
            FrameTelemetry.onPaintEnd(TRACE, System.nanoTime());
            int rowA = b.paintedCount() - 1;
            check("P-4e① 他面板 beginQuads 不清本面板映射（A paint 仍关联）",
                    b.paintedTickSeq[rowA] == b.quadTickSeq[quadRowA],
                    "tickSeq=" + b.paintedTickSeq[rowA] + " 期望=" + b.quadTickSeq[quadRowA]);
            // ② B 成为 TARGET：tick + quadAdded 切换归属 → A paint 必须 -1
            FrameTelemetry.beginTick(TRACE, 4, true, true, false, 0L, 0L,
                    System.nanoTime(), null);
            FrameDetailTelemetry.tickSpringBegin(1, 0);
            FrameDetailTelemetry.quadAdded(0, other);
            FrameTelemetry.endTick(TRACE, System.nanoTime(), 4_000_000L);
            long p7 = System.nanoTime();
            FrameTelemetry.onPaintStart(TRACE, graphics(img, null), p7);
            paintOnce(panel, img, null);   // A 的 paint：归属已切 B → -1
            FrameTelemetry.onPaintEnd(TRACE, System.nanoTime());
            int rowA2 = b.paintedCount() - 1;
            check("P-4e② 归属切换后旧面板 paint → tick_seq=-1",
                    b.paintedTickSeq[rowA2] == -1,
                    "tickSeq=" + b.paintedTickSeq[rowA2]);
            // P-5：辉光包围盒（config 默认 useShadow=true, glowLayers=8, glowOpacity=0.55）
            double quadMinX = Math.min(Math.min(b.paintedX0[0], b.paintedX1[0]),
                    Math.min(b.paintedX2[0], b.paintedX3[0]));
            check("P-5a 辉光开：涂色包围盒严格大于四角包围盒且层数如实",
                    b.paintedGlowLayers[0] == cfg.glowLayers
                            && b.paintedMinX[0] < quadMinX
                            && b.paintedGlowWidthPx[0] > 0f,
                    "layers=" + b.paintedGlowLayers[0] + " minX=" + b.paintedMinX[0]
                            + " quadMinX=" + quadMinX);
            check("P-5c quad_paint_ns > 0（含辉光耗时）", b.paintedQuadPaintNs[0] > 0L,
                    "ns=" + b.paintedQuadPaintNs[0]);

            // P-5b：辉光关（useShadow=false 的另一面板）→ 包围盒 = 四角包围盒
            NeovideConfig noGlow = config();
            noGlow.useShadow = false;
            CaretTrailPanel dark = new CaretTrailPanel(noGlow);
            dark.setBounds(0, 0, PANEL_W, PANEL_H);
            dark.setTraceId(TRACE);
            dark.beginQuads();
            dark.addQuad(new double[]{50, 52, 52, 50}, new double[]{50, 50, 70, 70}, 1f);
            long p5 = System.nanoTime();
            FrameTelemetry.onPaintStart(TRACE, graphics(img, null), p5);
            paintOnce(dark, img, null);
            FrameTelemetry.onPaintEnd(TRACE, System.nanoTime());
            int last = b.paintedCount() - 1;
            check("P-5b 辉光关：包围盒 = 四角包围盒且 glow_layers=0",
                    b.paintedGlowLayers[last] == 0
                            && b.paintedMinX[last] == 50.0 && b.paintedMaxX[last] == 52.0
                            && b.paintedMinY[last] == 50.0 && b.paintedMaxY[last] == 70.0,
                    "bbox=" + b.paintedMinX[last] + "," + b.paintedMinY[last]
                            + " → " + b.paintedMaxX[last] + "," + b.paintedMaxY[last]);

            // P-6：写盘 + 列数一致（22 列）
            Path dir = Files.createTempDirectory("painted-probe-");
            try {
                TelemetryDetailWriter.DetailWriteResult r =
                        TelemetryDetailWriter.write(b, dir, "probe");
                List<String> lines = Files.readAllLines(r.paths[6], StandardCharsets.UTF_8);
                boolean colsOk = true;
                for (String line : lines) {
                    if (line.split(",", -1).length != 22) {
                        colsOk = false;
                    }
                }
                check("P-6a detail-painted 写盘成功且全部行 22 列",
                        r.ok && r.paths.length == 7 && colsOk && lines.size() >= 5,
                        "ok=" + r.ok + " lines=" + lines.size());
                check("P-6b geometry_source 文本 = tick/tick/fallback-old/fixed"
                                + "（extrapolated 文本见 P-8c）",
                        lines.get(1).contains(",tick,") && lines.get(2).contains(",tick,")
                                && lines.get(3).contains(",fallback-old,")
                                && lines.get(4).contains(",fixed,"),
                        "");
            } finally {
                deleteRecursively(dir);
            }
            return true;
        } finally {
            FrameDetailTelemetry.stopForProbe();
            FrameTelemetry.stopForProbe();
        }
    }

    /** painted 行 i 的四角是否与对应 detail-quads 行不同（任一角差 > 1e-9）。 */
    private static boolean rowDiffersFromQuad(TelemetryDetailBuffers b, int i) {
        int tickSeq = b.paintedTickSeq[i];
        for (int q = 0; q < b.quadCount(); q++) {
            if (b.quadTickSeq[q] == tickSeq && b.quadOrdinal[q] == b.paintedTrailOrdinal[i]) {
                double[] px = {b.paintedX0[i], b.paintedY0[i], b.paintedX1[i], b.paintedY1[i],
                        b.paintedX2[i], b.paintedY2[i], b.paintedX3[i], b.paintedY3[i]};
                double[] qx = {b.quadX0[q], b.quadY0[q], b.quadX1[q], b.quadY1[q],
                        b.quadX2[q], b.quadY2[q], b.quadX3[q], b.quadY3[q]};
                for (int k = 0; k < 8; k++) {
                    if (Math.abs(px[k] - qx[k]) > 1e-9) {
                        return true;
                    }
                }
                return false;
            }
        }
        return true;    // 找不到对应 quad 行本身就是异常
    }

    private static boolean rowEqualsSlot(TelemetryDetailBuffers b, int i, double[] slot) {
        double[] px = {b.paintedX0[i], b.paintedY0[i], b.paintedX1[i], b.paintedY1[i],
                b.paintedX2[i], b.paintedY2[i], b.paintedX3[i], b.paintedY3[i]};
        for (int k = 0; k < 8; k++) {
            if (px[k] != slot[k]) {
                return false;
            }
        }
        return true;
    }

    // ==================== P-8 gate=false 的纯 R3 外推 ====================

    /**
     * 【2026-11-22 N2-zero 契约变更，非缺陷】gate=true 的完整 paint 已不再外推（P-3b），
     * 「外推候选写进槽位 / geometry_source=extrapolated」这条接线改由 gate=false
     * （拖选 / 方向键 / 点击，阶段 D 判据未通过）继续守门。全走生产
     * {@code SpringTrail.updateClocked} 六参版与 {@code CaretTrailPanel.paintComponent}。
     */
    private static void p8() throws Exception {
        boolean done = false;
        for (int attempt = 1; attempt <= 5 && !done; attempt++) {
            done = p8once();
        }
        if (!done) {
            check("P-8 gate=false 面板级纯 R3：5 次尝试外推都被 MAX_DT 钳平", false,
                    "tick→paint 间隔持续过长（机器太忙或计时异常）");
        }
    }

    /** @return false = 外推被 MAX_DT 钳平，本次结果不可信，重试 */
    private static boolean p8once() throws Exception {
        NeovideConfig cfg = config();
        Object trail = newTrail(cfg);
        invoke(trail, "setCrossShapeExperiment", new Class<?>[]{boolean.class}, true);
        invoke(trail, "setLeadingSnap", new Class<?>[]{boolean.class}, false);
        setTarget(trail, 400, 300, W, H);
        applyChars(trail, Integer.MAX_VALUE);
        setTarget(trail, 440, 360, W, H);

        CaretTrailPanel panel = new CaretTrailPanel(cfg);
        panel.setBounds(0, 0, PANEL_W, PANEL_H);
        panel.setTraceId(TRACE);
        Method coverage = CaretTrailPanel.class.getDeclaredMethod("setPaintCoverage",
                int.class, double.class);
        coverage.setAccessible(true);
        coverage.invoke(panel, PAD, MAX_DT);
        BufferedImage img = new BufferedImage(PANEL_W, PANEL_H, BufferedImage.TYPE_INT_ARGB);
        panel.beginQuads();
        panel.addQuad(new double[]{1, 3, 3, 1}, new double[]{1, 1, 3, 3}, 0f);
        paintOnce(panel, img, null);

        TelemetryDetailBuffers b = new TelemetryDetailBuffers(256, 1024);
        FrameTelemetry.startForProbe(256);
        FrameDetailTelemetry.attachForProbe(b);
        try {
            long t0 = System.nanoTime();
            // ---- tick 1：跨行 jump，docLinesChanged=false → gate=false（capDt=0）----
            FrameTelemetry.beginTick(TRACE, 1, true, true, false, t0, t0, t0, null);
            FrameDetailTelemetry.tickSpringBegin(1, 0);
            TrailCorner[] cs = corners(trail);
            FrameDetailTelemetry.trailBegin(0, 42, 1, 440, 360, W, H, cs, true);
            updateClockedGated(trail, 0.02, t0, NOMINAL_DT, MAX_DT, false, false);
            FrameDetailTelemetry.trailEnd();
            double[] tx = new double[4];
            double[] ty = new double[4];
            tickGeometry(trail, tx, ty);
            panel.beginQuads();
            addTrailQuad(panel, trail, tx, ty, 1f);
            FrameDetailTelemetry.quadAdded(0, panel);
            FrameTelemetry.endTick(TRACE, System.nanoTime(), 8_000_000L);

            // ---- paint 1：完整覆盖 → 结束 R2，时钟锚定到这次 paint ----
            long p1 = System.nanoTime();
            FrameTelemetry.onPaintStart(TRACE, graphics(img, null), p1);
            paintOnce(panel, img, null);
            FrameTelemetry.onPaintEnd(TRACE, System.nanoTime());

            // ---- tick 2：非 jump，gate=false → 步长按墙钟差（上限 MAX_DT）----
            sleepMs(3);
            long t1 = System.nanoTime();
            FrameTelemetry.beginTick(TRACE, 2, true, true, false, t1, t1, t1, null);
            FrameDetailTelemetry.tickSpringBegin(1, 1);
            FrameDetailTelemetry.trailBegin(0, 42, 1, 440, 360, W, H, cs, false);
            updateClockedGated(trail, 0.004, t1, NOMINAL_DT, MAX_DT, false, false);
            FrameDetailTelemetry.trailEnd();
            tickGeometry(trail, tx, ty);
            panel.beginQuads();
            addTrailQuad(panel, trail, tx, ty, 1f);
            FrameDetailTelemetry.quadAdded(0, panel);
            FrameTelemetry.endTick(TRACE, System.nanoTime(), 4_000_000L);

            // ---- paint 2：sleep 后完整覆盖 → gate=false 仍按纯 R3 外推 ----
            sleepMs(3);
            long p2 = System.nanoTime();
            FrameTelemetry.onPaintStart(TRACE, graphics(img, null), p2);
            paintOnce(panel, img, null);
            FrameTelemetry.onPaintEnd(TRACE, System.nanoTime());

            if (b.paintedCount() < 2) {
                check("P-8a gate=false 两次完整 paint 各产生一行 painted", false,
                        "rows=" + b.paintedCount());
                return true;
            }
            if (b.paintedExtrapolateDtNs[1] >= Math.round(MAX_DT * 1_000_000_000.0)) {
                return false;   // 外推被钳平，几何差被压平，重试
            }
            check("P-8a gate=false 来源序列 = tick / extrapolated",
                    b.paintedSource[0] == 0 && b.paintedSource[1] == 1,
                    "sources=" + b.paintedSource[0] + "," + b.paintedSource[1]);
            check("P-8b gate=false 外推坐标 ≠ 同帧 tick 几何且外推时长 > 0",
                    rowDiffersFromQuad(b, 1) && b.paintedExtrapolateDtNs[1] > 0L,
                    "dtNs=" + b.paintedExtrapolateDtNs[1]);

            Path dir = Files.createTempDirectory("painted-probe-gf-");
            try {
                TelemetryDetailWriter.DetailWriteResult r =
                        TelemetryDetailWriter.write(b, dir, "probe-gf");
                List<String> lines = Files.readAllLines(r.paths[6], StandardCharsets.UTF_8);
                check("P-8c geometry_source 文本：extrapolated 行写盘正确",
                        r.ok && lines.size() >= 3
                                && lines.get(1).contains(",tick,")
                                && lines.get(2).contains(",extrapolated,"), "");
            } finally {
                deleteRecursively(dir);
            }
            return true;
        } finally {
            FrameDetailTelemetry.stopForProbe();
            FrameTelemetry.stopForProbe();
        }
    }

    // ==================== 生产反射工具（照 E01Replay / VFirstFrameClock） ====================

    private static NeovideConfig config() {
        NeovideConfig cfg = new NeovideConfig();
        cfg.animationLength = 0.1f;
        cfg.shortAnimationLength = 0.13f;
        cfg.trailSize = 1.0f;
        cfg.typingMaxChars = 3f;
        cfg.trailFactors = NeovideCursorSettings.deriveTrailFactors(4.5f, 0f, 0f);
        return cfg;
    }

    private static Object newTrail(NeovideConfig cfg) throws Exception {
        Class<?> st = Class.forName("com.github.yyyolo7a79.neovidecursor.ui.SpringTrail");
        Constructor<?> ctor = st.getDeclaredConstructor(NeovideConfig.class);
        ctor.setAccessible(true);
        return ctor.newInstance(cfg);
    }

    private static void invoke(Object trail, String name, Class<?>[] types, Object... args)
            throws Exception {
        Method m = trail.getClass().getDeclaredMethod(name, types);
        m.setAccessible(true);
        m.invoke(trail, args);
    }

    private static void setTarget(Object trail, double cx, double cy, double w, double h)
            throws Exception {
        invoke(trail, "setTarget",
                new Class<?>[]{double.class, double.class, double.class, double.class},
                cx, cy, w, h);
    }

    private static void applyChars(Object trail, int chars) throws Exception {
        invoke(trail, "applyCharsMoved", new Class<?>[]{int.class}, chars);
    }

    private static void updateClocked(Object trail, double dt, long tickNs, double nominal,
                                      double maxDt, boolean recovery) throws Exception {
        invoke(trail, "updateClocked",
                new Class<?>[]{double.class, long.class, double.class, double.class, boolean.class},
                dt, tickNs, nominal, maxDt, recovery);
    }

    /** 生产 tick 的六参版：显式给出阶段 D 判据（false = 不启用 N1/N2，0.9.165 语义）。 */
    private static void updateClockedGated(Object trail, double dt, long tickNs, double nominal,
                                           double maxDt, boolean recovery,
                                           boolean docLinesChanged) throws Exception {
        invoke(trail, "updateClocked",
                new Class<?>[]{double.class, long.class, double.class, double.class,
                        boolean.class, boolean.class},
                dt, tickNs, nominal, maxDt, recovery, docLinesChanged);
    }

    private static TrailCorner[] corners(Object trail) throws Exception {
        Field f = trail.getClass().getDeclaredField("corners");
        f.setAccessible(true);
        return (TrailCorner[]) f.get(trail);
    }

    private static void tickGeometry(Object trail, double[] outX, double[] outY)
            throws Exception {
        TrailCorner[] c = corners(trail);
        for (int i = 0; i < 4; i++) {
            outX[i] = c[i].getCurrentX();
            outY[i] = c[i].getCurrentY();
        }
    }

    private static void addTrailQuad(CaretTrailPanel panel, Object trail,
                                     double[] x, double[] y, float glow) throws Exception {
        Method m = CaretTrailPanel.class.getDeclaredMethod("addTrailQuad",
                Class.forName("com.github.yyyolo7a79.neovidecursor.ui.SpringTrail"),
                double[].class, double[].class, float.class);
        m.setAccessible(true);
        m.invoke(panel, trail, x, y, glow);
    }

    private static java.awt.Graphics graphics(BufferedImage img, Rectangle clip) {
        Graphics2D g = img.createGraphics();
        if (clip != null) {
            g.setClip(clip);
        }
        return g;
    }

    private static void sleepMs(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("探针被中断", ie);
        }
    }

    private static void deleteRecursively(Path dir) {
        try (var files = Files.walk(dir)) {
            files.sorted((a, b2) -> b2.getNameCount() - a.getNameCount())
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
                "%n=== V-PAINTED-TELEMETRY 结果：PASS %d，FAIL %d ===%n", pass, fail);
        if (fail > 0) {
            System.out.println("V-PAINTED-TELEMETRY RESULT: FAILED");
            System.exit(1);
        }
        System.out.println("V-PAINTED-TELEMETRY RESULT: ALL PASS");
    }
}