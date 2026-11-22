import com.github.yyyolo7a79.neovidecursor.core.NeovideConfig;
import com.github.yyyolo7a79.neovidecursor.settings.NeovideCursorSettings;
import com.github.yyyolo7a79.neovidecursor.ui.FirstFrameClockProbe;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * V-FIRST-FRAME-CLOCK —— E01 跨行动画「首帧时钟」守门（2026-11-16）。
 *
 * <p><b>它抓什么 bug</b>：跨行时 IDE 在按键前后卡一下，旧逻辑把「含目标变化之前时间」的 dt
 * 原样喂给弹簧 → 新文字第一次上屏时缎带已缩掉一大截，前缘 20ms 角首帧即被短路归位。
 * 本探针用四次真实 E01 的录制时间戳（tick 的 dt、paint 开始时刻、不完整 paint 的裁剪区）
 * 驱动<b>生产</b> {@code SpringTrail}，数「大变形帧」。
 *
 * <p><b>为什么用夹具而不是随手造数据</b>：旧语义的数字（4/1/2/4）来自实机遥测的逐帧复算
 * （见 PROMPT 附录 A / §1.3）；M7 的 7/6/9/10 是 **N1/N2 契约**（2026-11-21）下用本探针
 * （`NOMINAL_DT = 1/144`）重放得到的金表，不是实机遥测。夹具与录制对不上时 AC-2 当场红，
 * 说明夹具错了而不是生产错了。
 *
 * <p><b>探针不复刻算法</b>：弹簧、rank、跳变分配、时钟规则全部走生产类
 * （{@code FirstFrameClockProbe} 只是一行转发）；探针自己只做面积 / 计数 / 比对。
 */
public final class VFirstFrameClock {

    private static int pass;
    private static int fail;

    private static final double W = 2.0;
    private static final double H = 55.0;
    private static final double NOMINAL_DT = 1.0 / 144;
    private static final double MAX_DT = 1.0 / 30;
    private static final int PAD = 11;
    private static final long BASE_NS = 5_000_000_000_000L;

    /** 一个 E01 事件（附录 A）。 */
    private static final class Ev {
        final String name;
        final boolean crossShapeExperiment;
        final double ox, oy, nx, ny;
        final String ticks;
        final String paints;
        final double[] durations;
        final String m7;

        Ev(String name, boolean exp, double ox, double oy, double nx, double ny,
           double[] durations, String ticks, String paints, String m7) {
            this.name = name;
            this.crossShapeExperiment = exp;
            this.ox = ox;
            this.oy = oy;
            this.nx = nx;
            this.ny = ny;
            this.durations = durations;
            this.ticks = ticks;
            this.paints = paints;
            this.m7 = m7;
        }
    }

    private static final Ev[] EVENTS = {
        new Ev("关#1", false, 187.0, 357.5, 910.0, 797.5, new double[]{100, 0, 0, 50},
            "0.000/7.977 23.752/23.753 27.687/3.933 30.770/3.083 37.712/6.942 44.671/6.960 "
                + "51.595/6.923 58.548/6.953 65.900/7.352 73.981/8.083 79.410/5.428 86.320/6.909 "
                + "93.271/6.952 100.281/7.009",
            "2.370 15.388*(0,220,1478,935) 24.742 28.105 31.159 38.146 45.186 52.051 58.934 "
                + "66.233 74.462 79.772 86.647 93.619",
            // 【2026-11-22 N2-zero 契约变更，非缺陷】gate=true 的完整 paint 不再外推，
            // 重放序列随之变化（少掉「paint 比 tick 多走一个标称帧」的帧）；下面是本轮实测序列。
            "0.93@2 0.80@25 0.71@28 0.65@31 0.53@38 0.42@45 0.33@52 0.27@59 0.21@66 "
                + "0.17@74 0.14@80"),
        new Ev("关#2", false, 910.0, 797.5, 166.0, 852.5, new double[]{0, 100, 50, 0},
            "0.000/23.684 18.572/18.572 30.270/11.699 33.024/2.752 37.342/4.318 44.292/6.954 "
                + "51.256/6.962 58.183/6.925 65.135/6.952 72.063/6.928 79.048/6.991 85.987/6.935 "
                + "92.930/6.946 99.855/6.922",
            "7.843 23.595 30.869 33.283 37.813 44.706 51.608 58.456 65.413 72.342 79.583 "
                + "86.423 93.409",
            // 【2026-11-22 N2-zero 契约变更，非缺陷】同上，金表按不外推的完整 paint 重测。
            "0.93@8 0.79@24 0.65@31 0.60@33 0.52@38 0.42@45 0.33@52 0.26@58 0.21@65 0.17@72 "
                + "0.13@80"),
        new Ev("开#1", true, 910.0, 797.5, 166.0, 852.5, new double[]{20, 100, 72, 20},
            "0.000/28.549 24.706/24.705 36.659/11.954 38.733/2.073 43.714/4.982 50.654/6.942 "
                + "57.598/6.943 64.544/6.946 75.390/10.845 84.515/9.127 85.735/1.218 92.327/6.595 "
                + "99.265/6.935 106.234/6.971",
            "13.390 30.541 37.044 38.963 43.965 51.048 57.883 64.776 74.084*(1446,202,29,29) "
                + "78.649 84.976 85.953 92.650 99.500",
            // 【2026-11-22 N2-zero 契约变更，非缺陷】同上，金表按不外推的完整 paint 重测。
            "0.54@13 0.94@31 0.99@37 0.97@39 0.90@44 0.76@51 0.62@58 0.51@65 0.41@79 0.32@85 "
                + "0.31@86 0.25@93 0.20@100"),
        new Ev("开#2", true, 166.0, 852.5, 910.0, 797.5, new double[]{72, 20, 20, 100},
            "0.000/12.725 28.831/28.832 41.133/12.302 42.938/1.804 48.191/5.254 55.132/6.939 "
                + "62.091/6.960 69.059/6.968 75.974/6.914 82.916/6.942 89.861/6.945 96.814/6.954 "
                + "103.749/6.933 110.696/6.948",
            "8.636 24.497*(0,660,1093,495) 34.656 41.803 43.169 48.555 55.588 62.495 69.438 "
                + "76.303 83.224 90.166 97.177",
            // 【2026-11-22 N2-zero 契约变更，非缺陷】同上，金表按不外推的完整 paint 重测。
            "0.54@9 0.94@35 0.99@42 0.98@43 0.90@49 0.76@56 0.62@62 0.51@69 0.41@76 0.32@83 "
                + "0.26@90 0.20@97"),
    };

    // ==================== 解析 ====================

    private static double[][] parseTicks(String s) {
        String[] parts = s.trim().split("\\s+");
        double[][] out = new double[parts.length][2];
        for (int i = 0; i < parts.length; i++) {
            String[] kv = parts[i].split("/");
            out[i][0] = Double.parseDouble(kv[0]);
            out[i][1] = Double.parseDouble(kv[1]);
        }
        return out;
    }

    /** 每行 {tMs, full?(1/0), clipX, clipY, clipW, clipH}；full=1 表示我们自己请求的 paint。 */
    private static double[][] parsePaints(String s) {
        String[] parts = s.trim().split("\\s+");
        double[][] out = new double[parts.length][6];
        for (int i = 0; i < parts.length; i++) {
            String p = parts[i];
            int star = p.indexOf('*');
            if (star < 0) {
                out[i][0] = Double.parseDouble(p);
                out[i][1] = 1;
            } else {
                out[i][0] = Double.parseDouble(p.substring(0, star));
                out[i][1] = 0;
                String[] c = p.substring(star + 2, p.length() - 1).split(",");
                for (int k = 0; k < 4; k++) {
                    out[i][2 + k] = Double.parseDouble(c[k]);
                }
            }
        }
        return out;
    }

    // ==================== 夹具 ====================

    private static NeovideConfig config() {
        NeovideConfig cfg = new NeovideConfig();
        cfg.animationLength = 0.1f;
        cfg.shortAnimationLength = 0.11f;
        cfg.trailSize = 1.0f;
        cfg.typingMaxChars = 3f;
        cfg.trailFactors = NeovideCursorSettings.deriveTrailFactors(4.5f, 0f, 0f);
        return cfg;
    }

    /** 建 trail：静止在旧位置，然后发出一次跨行目标变化（尚未 tick）。 */
    private static Object newJumpedTrail(Ev e) {
        Object trail = FirstFrameClockProbe.newTrail(config());
        FirstFrameClockProbe.setCrossShapeExperiment(trail, e.crossShapeExperiment);
        FirstFrameClockProbe.place(trail, e.ox, e.oy, W, H);
        FirstFrameClockProbe.moveTo(trail, Integer.MAX_VALUE, e.nx, e.ny, W, H);
        return trail;
    }

    private static double area(double[] x, double[] y) {
        double a = 0;
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            a += x[i] * y[j] - x[j] * y[i];
        }
        return Math.abs(a) / 2.0;
    }

    /** 动画峰值面积：用 0.1ms 细步长跑同一组四角时长（旧语义，不经首帧时钟）。 */
    private static double peakArea(Ev e) {
        Object trail = newJumpedTrail(e);
        double[] x = new double[4];
        double[] y = new double[4];
        double peak = 0;
        for (int i = 0; i < 3000; i++) {
            FirstFrameClockProbe.legacyTick(trail, 0.0001);
            FirstFrameClockProbe.tickGeometry(trail, x, y);
            peak = Math.max(peak, area(x, y));
        }
        return peak;
    }

    // ==================== 重放 ====================

    /** 一次 paint 画出的状态。 */
    private static final class Frame {
        final double tMs;
        final double ratio;
        final double[] x;
        final double[] y;

        Frame(double tMs, double ratio, double[] x, double[] y) {
            this.tMs = tMs;
            this.ratio = ratio;
            this.x = x;
            this.y = y;
        }
    }

    private static final int MODE_LEGACY = 0;
    /** 生产 tick（R1+R2）+ paint 显示 tick 几何；paint 的「完整覆盖」由探针按裁剪区判定。 */
    private static final int MODE_CLOCKED_TICK_GEOMETRY = 1;
    /** 生产 tick（R1+R2）+ 生产 paint 取几何（R3+R4，由 SpringTrail.resolvePaintGeometry 判定覆盖）。 */
    private static final int MODE_FULL = 2;

    /** 面板尺寸：只影响「包围盒 ∩ 面板」的求交；录制里的裁剪区都远小于它或不依赖它。 */
    private static final int PANEL_W = 1920;
    private static final int PANEL_H = 1200;
    private static final java.awt.Rectangle PAINTABLE = new java.awt.Rectangle(0, 0, PANEL_W, PANEL_H);

    private static List<Frame> replay(Ev e, int mode, double peak) {
        double[][] ticks = parseTicks(e.ticks);
        double[][] paints = parsePaints(e.paints);
        Object trail = newJumpedTrail(e);
        double[] x = new double[4];
        double[] y = new double[4];

        List<Frame> frames = new ArrayList<>();
        int ti = 0;
        int pi = 0;
        boolean ticked = false;
        while (ti < ticks.length || pi < paints.length) {
            boolean takeTick = ti < ticks.length
                    && (pi >= paints.length || ticks[ti][0] <= paints[pi][0]);   // 同刻 tick 先于 paint
            if (takeTick) {
                long tickNs = BASE_NS + Math.round(ticks[ti][0] * 1e6);
                double dt = ticks[ti][1] / 1000.0;
                if (mode == MODE_LEGACY) {
                    FirstFrameClockProbe.legacyTick(trail, dt);
                } else {
                    FirstFrameClockProbe.clockedTick(trail, dt, tickNs, NOMINAL_DT, MAX_DT, false);
                }
                ticked = true;
                ti++;
            } else {
                double[] p = paints[pi++];
                if (!ticked) {
                    continue;
                }
                if (mode == MODE_FULL) {
                    // 我们自己请求的 paint：裁剪区 ⊇ 请求区（视为完整覆盖，传 null）；
                    // 非请求的 paint：录制里的真实裁剪区，覆盖与否由生产类判定。
                    java.awt.Rectangle clip = p[1] == 1 ? null
                            : new java.awt.Rectangle((int) p[2], (int) p[3], (int) p[4], (int) p[5]);
                    long paintNs = BASE_NS + Math.round(p[0] * 1e6);
                    boolean fullPaint = FirstFrameClockProbe.resolvePaintGeometry(trail, paintNs,
                            MAX_DT, PAD, clip, PAINTABLE, x, y);
                    if (fullPaint) {
                        frames.add(new Frame(p[0], area(x, y) / peak, x.clone(), y.clone()));
                    }
                    continue;
                }
                FirstFrameClockProbe.tickGeometry(trail, x, y);
                boolean full = p[1] == 1 || coversClip(x, y, p);
                if (!full) {
                    continue;
                }
                if (mode != MODE_LEGACY) {
                    FirstFrameClockProbe.markFullPaint(trail, BASE_NS + Math.round(p[0] * 1e6));
                }
                frames.add(new Frame(p[0], area(x, y) / peak, x.clone(), y.clone()));
            }
        }
        return frames;
    }

    /** 探针里的临时判据：裁剪区 ⊇ 四角包围盒 ± PAD（提交 2 起由生产类判定）。 */
    private static boolean coversClip(double[] x, double[] y, double[] p) {
        double minX = Math.min(Math.min(x[0], x[1]), Math.min(x[2], x[3])) - PAD;
        double maxX = Math.max(Math.max(x[0], x[1]), Math.max(x[2], x[3])) + PAD;
        double minY = Math.min(Math.min(y[0], y[1]), Math.min(y[2], y[3])) - PAD;
        double maxY = Math.max(Math.max(y[0], y[1]), Math.max(y[2], y[3])) + PAD;
        return p[2] <= minX && p[3] <= minY && p[2] + p[4] >= maxX && p[3] + p[5] >= maxY;
    }

    // ==================== 统计（附录 B）====================

    private static final class Stats {
        final List<Frame> seq = new ArrayList<>();
        int big;
        double maxDrop;
    }

    private static Stats stats(List<Frame> frames) {
        Stats s = new Stats();
        // 只计不同的状态；到「峰值之后第一次 < 12%」为止（不含该帧）
        double maxSoFar = 0;
        for (Frame f : frames) {
            if (!s.seq.isEmpty() && same(s.seq.get(s.seq.size() - 1), f)) {
                continue;
            }
            if (f.ratio > maxSoFar) {
                maxSoFar = f.ratio;
            }
            if (maxSoFar >= 0.5 && f.ratio < 0.12 && f.ratio < maxSoFar) {
                break;
            }
            s.seq.add(f);
        }
        int peakIdx = 0;
        for (int i = 0; i < s.seq.size(); i++) {
            if (s.seq.get(i).ratio > s.seq.get(peakIdx).ratio) {
                peakIdx = i;
            }
            if (s.seq.get(i).ratio >= 0.35) {
                s.big++;
            }
        }
        for (int i = peakIdx + 1; i < s.seq.size(); i++) {
            s.maxDrop = Math.max(s.maxDrop, s.seq.get(i - 1).ratio - s.seq.get(i).ratio);
        }
        return s;
    }

    private static boolean same(Frame a, Frame b) {
        for (int i = 0; i < 4; i++) {
            if (a.x[i] != b.x[i] || a.y[i] != b.y[i]) {
                return false;
            }
        }
        return true;
    }

    private static String seqText(Stats s) {
        StringBuilder sb = new StringBuilder();
        for (Frame f : s.seq) {
            sb.append(String.format(Locale.ROOT, "%.2f@%d ", f.ratio, Math.round(f.tMs)));
        }
        return sb.toString().trim();
    }

    // ==================== main ====================

    public static void main(String[] args) {
        System.out.println("=== V-FIRST-FRAME-CLOCK：E01 首帧时钟（R1 + R2 + R3 + R4）===");

        // AC-2：旧语义复现 M0（证明夹具与录制一致）
        int[] m0Expected = {4, 1, 2, 4};
        // AC-3：生产跳变分配的四角时长
        for (int i = 0; i < EVENTS.length; i++) {
            Ev e = EVENTS[i];
            double peak = peakArea(e);
            Object t = newJumpedTrail(e);
            FirstFrameClockProbe.legacyTick(t, 0.0);
            double[] d = new double[4];
            FirstFrameClockProbe.durationsMs(t, d);
            check("AC-3 " + e.name + " 四角时长 = " + fmt(e.durations),
                    near(d, e.durations), "got=" + fmt(d));

            Stats legacy = stats(replay(e, MODE_LEGACY, peak));
            System.out.println("PRINT M0 " + e.name + " big=" + legacy.big
                    + " maxDrop=" + String.format(Locale.ROOT, "%.2f", legacy.maxDrop)
                    + " seq=" + seqText(legacy));
            check("AC-2 " + e.name + " 旧语义大变形帧 = " + m0Expected[i],
                    legacy.big == m0Expected[i], "got=" + legacy.big);
        }

        // R1 + R2（不含 R3/R4：paint 仍显示 tick 几何）
        int[] r12Expected = {4, 5, 8, 6};
        for (int i = 0; i < EVENTS.length; i++) {
            Ev e = EVENTS[i];
            double peak = peakArea(e);
            Stats s = stats(replay(e, MODE_CLOCKED_TICK_GEOMETRY, peak));
            System.out.println("PRINT R1R2 " + e.name + " big=" + s.big
                    + " maxDrop=" + String.format(Locale.ROOT, "%.2f", s.maxDrop)
                    + " seq=" + seqText(s));
            check("AC-1a(R1+R2) " + e.name + " 大变形帧 ≥ " + r12Expected[i],
                    s.big >= r12Expected[i], "got=" + s.big);
        }

        // R1 + R2 + R3 + R4（最终口径）：大变形帧 ≥ 5/5/8/7（下限沿用旧契约；N1/N2 实测 7/6/9/10），
        // 逐帧比例与 EVENTS 的 m7 金表差 ≤ 0.02。
        // 【2026-11-21 N1/N2 契约变更，非缺陷】金表已从「墙钟步长」时代更新为
        // 「每拍最多一个标称帧、欠账不补」下的重放序列；旧金表见 git 历史。
        // N1/N2 契约本身由 VNominalStep 守门（含变异测试）。
        // 【2026-11-22 N2-zero 契约变更，非缺陷】gate=true 的完整 paint 不再额外外推，
        // EVENTS 的 m7 金表按此重测（少掉「paint 比 tick 多走一个标称帧」的帧）。
        int[] m7Expected = {5, 5, 8, 7};
        for (int i = 0; i < EVENTS.length; i++) {
            Ev e = EVENTS[i];
            double peak = peakArea(e);
            Stats s = stats(replay(e, MODE_FULL, peak));
            System.out.println("PRINT M7 " + e.name + " big=" + s.big
                    + " maxDrop=" + String.format(Locale.ROOT, "%.2f", s.maxDrop)
                    + " seq=" + seqText(s));
            System.out.println("PRINT M7-expected " + e.name + " " + e.m7);
            check("AC-1 " + e.name + " 大变形帧 ≥ " + m7Expected[i],
                    s.big >= m7Expected[i], "got=" + s.big);
            String diff = compareToM7(s, e.m7);
            check("AC-1 " + e.name + " 逐帧比例与 M7 序列差 ≤ 0.02", diff == null,
                    diff == null ? "" : diff);
        }

        r6();
        r5();
        r7();

        System.out.println();
        System.out.printf("=== V-FIRST-FRAME-CLOCK 结果：PASS %d，FAIL %d ===%n", pass, fail);
        if (fail > 0) {
            System.out.println("V-FIRST-FRAME-CLOCK RESULT: FAILED");
            System.exit(1);
        }
        System.out.println("V-FIRST-FRAME-CLOCK RESULT: ALL PASS");
    }

    // ==================== AC-4：正常时序等价 + 短跳逐位不变 ====================

    private static void r6() {
        // 跨行：跳变 tick 的 dt = 标称帧长，首次 paint 在 tick 后 0.3ms
        Ev e = EVENTS[0];
        Object clocked = newJumpedTrail(e);
        Object legacy = newJumpedTrail(e);
        FirstFrameClockProbe.clockedTick(clocked, NOMINAL_DT, BASE_NS, NOMINAL_DT, MAX_DT, false);
        FirstFrameClockProbe.legacyTick(legacy, NOMINAL_DT);
        check("AC-4a 正常时序：跳变 tick 的 R1 不触发（几何与旧语义逐位相同）",
                sameGeometry(clocked, legacy), "");
        long paintNs = BASE_NS + 300_000L;
        check("AC-4b 跳变后进入 R2 暂停", FirstFrameClockProbe.clockAwaiting(clocked), "");
        FirstFrameClockProbe.markFullPaint(clocked, paintNs);
        check("AC-4c 首次完整 paint 在 0.3ms 后：R2 暂停 ≤ 1ms 且已结束",
                !FirstFrameClockProbe.clockAwaiting(clocked) && (paintNs - BASE_NS) <= 1_000_000L,
                "");

        // 短跳：打字 / 删除路径逐位不变（updateClocked ≡ update）
        Object a = FirstFrameClockProbe.newTrail(config());
        Object b = FirstFrameClockProbe.newTrail(config());
        FirstFrameClockProbe.place(a, 100, 100, W, H);
        FirstFrameClockProbe.place(b, 100, 100, W, H);
        FirstFrameClockProbe.moveTo(a, 0, 112, 100, W, H);
        FirstFrameClockProbe.moveTo(b, 0, 112, 100, W, H);
        boolean identical = true;
        long t = BASE_NS;
        double[] dts = {0.024, 0.0069, 0.0069, 0.0123, 0.0069, 0.0069, 0.0069, 0.0069};
        for (double dt : dts) {
            t += Math.round(dt * 1e9);
            FirstFrameClockProbe.clockedTick(a, dt, t, NOMINAL_DT, MAX_DT, false);
            FirstFrameClockProbe.legacyTick(b, dt);
            identical &= sameGeometry(a, b);
        }
        check("AC-4d 短跳：带时钟的 tick 与旧 update 逐位相同，且时钟从未激活",
                identical && !FirstFrameClockProbe.clockActive(a), "");

        // R2：暂停期间 tick 的 dt = 0 → 几何不动（跳变后 23.7ms 才来的下一个 tick）
        Object p = newJumpedTrail(e);
        FirstFrameClockProbe.clockedTick(p, 0.00798, BASE_NS, NOMINAL_DT, MAX_DT, false);
        double[] x0 = new double[4], y0 = new double[4], x1 = new double[4], y1 = new double[4];
        FirstFrameClockProbe.tickGeometry(p, x0, y0);
        FirstFrameClockProbe.clockedTick(p, 0.02375, BASE_NS + 23_752_000L, NOMINAL_DT, MAX_DT, false);
        FirstFrameClockProbe.tickGeometry(p, x1, y1);
        check("AC-4f R2：首次完整 paint 之前，下一个 tick（dt=23.7ms）不推进弹簧",
                near8(x0, y0, x1, y1, 0.0) && FirstFrameClockProbe.clockAwaiting(p), "");

        // R2 兜底：50ms 内没有完整 paint → 恢复推进
        Object f = newJumpedTrail(e);
        FirstFrameClockProbe.clockedTick(f, NOMINAL_DT, BASE_NS, NOMINAL_DT, MAX_DT, false);
        long late = BASE_NS + FirstFrameClockProbe.fallbackNanos() + 1;
        FirstFrameClockProbe.clockedTick(f, 0.0069, late, NOMINAL_DT, MAX_DT, false);
        check("AC-4e R2 兜底：50ms 仍无完整 paint → 恢复推进",
                !FirstFrameClockProbe.clockAwaiting(f), "");
    }

    // ==================== AC-1：与 §1.3 M7 序列逐帧对比 ====================

    /** 返回 null = 一致；否则返回第一处差异的说明。比例差 ≤ 0.02，时刻差 ≤ 1ms（取整）。 */
    private static String compareToM7(Stats s, String m7) {
        String[] tok = m7.trim().split("\\s+");
        if (tok.length != s.seq.size()) {
            return "帧数不同：期望 " + tok.length + " 实得 " + s.seq.size() + " seq=" + seqText(s);
        }
        for (int i = 0; i < tok.length; i++) {
            String[] kv = tok[i].split("@");
            double ratio = Double.parseDouble(kv[0]);
            double ms = Double.parseDouble(kv[1]);
            Frame f = s.seq.get(i);
            if (Math.abs(f.ratio - ratio) > 0.02 || Math.abs(f.tMs - ms) > 1.0) {
                return String.format(Locale.ROOT, "第%d帧：期望 %.2f@%.0f 实得 %.2f@%.1f",
                        i + 1, ratio, ms, f.ratio, f.tMs);
            }
        }
        return null;
    }

    // ==================== AC-5：R3 外推 / R4 局部重绘 ====================

    private static final double EPS = 1e-6;

    private static void r5() {
        Ev e = EVENTS[0];
        double[] gx = new double[4], gy = new double[4], cx = new double[4], cy = new double[4];

        // ---- 5a：gate=true 的完整 paint 不外推；gate=false 仍走纯 R3 外推 ----
        // 【2026-11-22 N2-zero 契约变更，非缺陷】gate=true 时 paintDelta 直接返回 0，
        // 所以「paint 外推 5ms ≡ 弹簧真实多推进 5ms」必须改用 gate=false 的夹具验证。
        Object t = newJumpedTrail(e);
        Object ctl = newJumpedTrail(e);
        FirstFrameClockProbe.clockedTick(t, 0.00798, BASE_NS, NOMINAL_DT, MAX_DT, false);
        FirstFrameClockProbe.legacyTick(ctl, NOMINAL_DT);              // R1：跳变帧 = 一个标称帧
        long t1 = BASE_NS + 2_370_000L;
        FirstFrameClockProbe.resolvePaintGeometry(t, t1, MAX_DT, PAD, null, PAINTABLE, gx, gy);
        FirstFrameClockProbe.tickGeometry(ctl, cx, cy);
        check("AC-5a 首次完整 paint（Δ=0）画的是 tick 几何", near8(gx, gy, cx, cy, EPS), "");
        long t2 = t1 + 5_000_000L;
        boolean full2 = FirstFrameClockProbe.resolvePaintGeometry(t, t2, MAX_DT, PAD, null,
                PAINTABLE, gx, gy);
        // gate=true：5ms 后仍画最近 tick 的几何，不额外外推。
        check("AC-5a gate=true paint 5ms 后仍 = 最近 tick 几何（外推量 0）",
                full2 && near8(gx, gy, cx, cy, EPS), "");
        Object ctlAdv = newJumpedTrail(e);
        FirstFrameClockProbe.legacyTick(ctlAdv, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(ctlAdv, 0.005);
        FirstFrameClockProbe.tickGeometry(ctlAdv, cx, cy);
        check("AC-5a' gate=true paint 5ms 后 ≠ 弹簧真实多推进 5ms（证明没有外推）",
                !near8(gx, gy, cx, cy, EPS), "");

        // gate=false（拖选 / 方向键 / 点击）：纯 R3 外推必须原样保留。
        Object tf = newJumpedTrail(e);
        Object ctlf = newJumpedTrail(e);
        FirstFrameClockProbe.clockedTickGated(tf, 0.00798, BASE_NS,
                NOMINAL_DT, MAX_DT, false, false);
        FirstFrameClockProbe.legacyTick(ctlf, NOMINAL_DT);
        FirstFrameClockProbe.resolvePaintGeometry(tf, t1, MAX_DT, PAD, null, PAINTABLE, gx, gy);
        boolean fullF = FirstFrameClockProbe.resolvePaintGeometry(tf, t2, MAX_DT, PAD, null,
                PAINTABLE, gx, gy);
        FirstFrameClockProbe.legacyTick(ctlf, 0.005);
        FirstFrameClockProbe.tickGeometry(ctlf, cx, cy);
        check("AC-5a'' gate=false paint 外推 5ms 的几何 ≡ 弹簧真实多推进 5ms（差 ≤ 1e-6 px）",
                fullF && near8(gx, gy, cx, cy, EPS), "");

        // ---- 5b：外推是纯函数，不修改弹簧状态（gate=false 的纯 R3 路径）----
        Object b1 = newJumpedTrail(e);
        Object b2 = newJumpedTrail(e);
        FirstFrameClockProbe.clockedTickGated(b1, 0.00798, BASE_NS,
                NOMINAL_DT, MAX_DT, false, false);
        FirstFrameClockProbe.clockedTickGated(b2, 0.00798, BASE_NS,
                NOMINAL_DT, MAX_DT, false, false);
        FirstFrameClockProbe.markFullPaint(b1, t1);
        FirstFrameClockProbe.markFullPaint(b2, t1);
        // b1 在 t2 做一次外推 resolve（gate=false：Δ=5ms > 0），b2 不做。
        // 两者之后的 tick 几何必须逐位相同，才证明 resolve 没有写回弹簧 / 角点。
        FirstFrameClockProbe.resolvePaintGeometry(b1, t2, MAX_DT, PAD, null, PAINTABLE, gx, gy);
        long tk = t2 + 6_000_000L;
        FirstFrameClockProbe.clockedTickGated(b1, 0.0069, tk, NOMINAL_DT, MAX_DT, false, false);
        FirstFrameClockProbe.clockedTickGated(b2, 0.0069, tk, NOMINAL_DT, MAX_DT, false, false);
        // 注意 b1 在 t2 多做过一次 resolve，b2 没有：下一个 tick 的几何必须逐位相同
        check("AC-5b paint 外推不改弹簧：之后的 tick 与「从不外推」的对照逐位相同",
                sameGeometry(b1, b2), "");
        // 同一个 trail：resolve（外推）之前取的 tick 几何 = 之后再取的 tick 几何
        double[] pre1x = new double[4], pre1y = new double[4];
        double[] post1x = new double[4], post1y = new double[4];
        FirstFrameClockProbe.tickGeometry(b1, pre1x, pre1y);
        FirstFrameClockProbe.resolvePaintGeometry(b1, tk + 3_000_000L, MAX_DT, PAD, null,
                PAINTABLE, gx, gy);
        FirstFrameClockProbe.tickGeometry(b1, post1x, post1y);
        check("AC-5b resolve 前后 tick 几何逐位相同（外推没写回弹簧 / 角点）",
                near8(pre1x, pre1y, post1x, post1y, 0.0) && !near8(gx, gy, post1x, post1y, 0.0), "");

        // ---- 5c：外推几何（Δ ∈ [0, 1/30]）的包围盒 ⊆ 重绘请求区 ----
        // 【2026-11-22 N2-zero 契约变更，非缺陷】gate=true 时 paintDelta 恒为 0，
        // 这组「外推包围盒」检查必须走 gate=false 的纯 R3 路径，否则会被 0 外推变成空转。
        int samples = 0;
        int violations = 0;
        String firstViolation = "";
        for (Ev ev : EVENTS) {
            double[][] ticks = parseTicks(ev.ticks);
            double[][] paints = parsePaints(ev.paints);
            Object tr = newJumpedTrail(ev);
            int pi = 0;
            double[] ox = new double[4], oy = new double[4];
            for (double[] tick : ticks) {
                long tickNs = BASE_NS + Math.round(tick[0] * 1e6);
                // 先处理这个 tick 之前到来的 paint（让首次完整 paint 结束 R2 暂停）
                while (pi < paints.length && paints[pi][0] < tick[0]) {
                    double[] p = paints[pi++];
                    java.awt.Rectangle clip = p[1] == 1 ? null
                            : new java.awt.Rectangle((int) p[2], (int) p[3], (int) p[4], (int) p[5]);
                    if (pi > 0 && FirstFrameClockProbe.clockActive(tr)) {
                        FirstFrameClockProbe.resolvePaintGeometry(tr, BASE_NS + Math.round(p[0] * 1e6),
                                MAX_DT, PAD, clip, PAINTABLE, ox, oy);
                    }
                }
                FirstFrameClockProbe.clockedTickGated(tr, tick[1] / 1000.0, tickNs,
                        NOMINAL_DT, MAX_DT, false, false);
                if (!FirstFrameClockProbe.clockActive(tr) || FirstFrameClockProbe.clockAwaiting(tr)) {
                    continue;
                }
                double[] acc = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
                FirstFrameClockProbe.accumulateRepaintBounds(tr, MAX_DT, acc);
                for (double dMs : new double[]{0, 1, 3, 7, 12, 20, 30, 33.3, 50}) {
                    FirstFrameClockProbe.resolvePaintGeometry(tr, tickNs + Math.round(dMs * 1e6),
                            MAX_DT, PAD, null, PAINTABLE, ox, oy);
                    for (int i = 0; i < 4; i++) {
                        samples++;
                        if (ox[i] < acc[0] - EPS || ox[i] > acc[2] + EPS
                                || oy[i] < acc[1] - EPS || oy[i] > acc[3] + EPS) {
                            violations++;
                            if (firstViolation.isEmpty()) {
                                firstViolation = ev.name + " Δ=" + dMs + "ms 角" + i + " ("
                                        + ox[i] + "," + oy[i] + ") 不在 " + java.util.Arrays.toString(acc);
                            }
                        }
                    }
                }
            }
        }
        check("AC-5c 外推几何（Δ∈[0,1/30]）的包围盒 ⊆ 重绘请求区（样本 " + samples + "）",
                samples > 100 && violations == 0, firstViolation);

        // ---- 5d：R4 —— 裁剪区不完整的 paint 画「上一次完整画出的几何」----
        Object u = newJumpedTrail(e);
        FirstFrameClockProbe.clockedTick(u, 0.00798, BASE_NS, NOMINAL_DT, MAX_DT, false);
        long u1 = BASE_NS + 2_370_000L;
        FirstFrameClockProbe.resolvePaintGeometry(u, u1, MAX_DT, PAD, null, PAINTABLE, gx, gy);
        long u2 = u1 + 4_000_000L;
        FirstFrameClockProbe.resolvePaintGeometry(u, u2, MAX_DT, PAD, null, PAINTABLE, gx, gy);
        double[] lastX = gx.clone(), lastY = gy.clone();
        // 先来一拍 tick：让候选几何与「上一次完整几何」不同，R4 断言才不空转。
        FirstFrameClockProbe.clockedTick(u, 0.0069, u2 + 1_000_000L,
                NOMINAL_DT, MAX_DT, false);
        long u3 = u2 + 2_000_000L;
        boolean partial = FirstFrameClockProbe.resolvePaintGeometry(u, u3, MAX_DT, PAD,
                new java.awt.Rectangle(0, 0, 10, 10), PAINTABLE, gx, gy);
        check("AC-5d 裁剪区不完整：返回「非完整」且画上一次完整几何（逐位相同）",
                !partial && sameArr(gx, lastX) && sameArr(gy, lastY), "");
        // 再来一拍 tick，之后的完整 paint 画出新的 tick 几何（gate=true 不外推）。
        FirstFrameClockProbe.clockedTick(u, 0.0069, u3 + 1_000_000L,
                NOMINAL_DT, MAX_DT, false);
        long u4 = u3 + 2_000_000L;
        boolean full4 = FirstFrameClockProbe.resolvePaintGeometry(u, u4, MAX_DT, PAD, null,
                PAINTABLE, gx, gy);
        check("AC-5d 之后一次完整覆盖的 paint 画出新的 tick 几何",
                full4 && !sameArr(gx, lastX), "");
        // 不完整的 paint 不能结束 R2 暂停
        Object w = newJumpedTrail(e);
        FirstFrameClockProbe.clockedTick(w, 0.00798, BASE_NS, NOMINAL_DT, MAX_DT, false);
        FirstFrameClockProbe.resolvePaintGeometry(w, BASE_NS + 1_000_000L, MAX_DT, PAD,
                new java.awt.Rectangle(0, 0, 10, 10), PAINTABLE, gx, gy);
        check("AC-5d 不完整的 paint 不结束 R2 暂停", FirstFrameClockProbe.clockAwaiting(w), "");

        // ---- 5e：光标贴面板边缘时，包围盒伸出面板外不应让覆盖永远判不完整 ----
        Object edge = FirstFrameClockProbe.newTrail(config());
        FirstFrameClockProbe.place(edge, 1.0, 100.0, W, H);
        FirstFrameClockProbe.moveTo(edge, Integer.MAX_VALUE, 1.0, 160.0, W, H);
        FirstFrameClockProbe.clockedTick(edge, 0.0069, BASE_NS, NOMINAL_DT, MAX_DT, false);
        boolean edgeCovered = FirstFrameClockProbe.resolvePaintGeometry(edge, BASE_NS + 300_000L,
                MAX_DT, PAD, new java.awt.Rectangle(0, 0, 60, 400), new java.awt.Rectangle(0, 0, 400, 400), gx, gy);
        check("AC-5e 光标贴面板左边缘：裁剪区覆盖面板内可见部分即算完整", edgeCovered, "");
        Object edge2 = FirstFrameClockProbe.newTrail(config());
        FirstFrameClockProbe.place(edge2, 1.0, 100.0, W, H);
        FirstFrameClockProbe.moveTo(edge2, Integer.MAX_VALUE, 1.0, 160.0, W, H);
        FirstFrameClockProbe.clockedTick(edge2, 0.0069, BASE_NS, NOMINAL_DT, MAX_DT, false);
        boolean edgeNot = FirstFrameClockProbe.resolvePaintGeometry(edge2, BASE_NS + 300_000L,
                MAX_DT, PAD, new java.awt.Rectangle(5, 0, 60, 400), new java.awt.Rectangle(0, 0, 400, 400), gx, gy);
        check("AC-5e 裁剪区漏掉面板内可见部分：判不完整", !edgeNot, "");

        // ---- 5f（审查 H1）：裁剪区被视口截断。面板挂在 JViewport 里，Swing 传来的裁剪区
        //      只有视口可见范围；光标贴着可视区上沿时「包围盒 ± pad」伸出视口，
        //      必须与「可画范围 = 视口」求交，否则永远判不完整。
        java.awt.Rectangle viewport = new java.awt.Rectangle(0, 100, 1000, 300);
        Object vp = FirstFrameClockProbe.newTrail(config());
        FirstFrameClockProbe.place(vp, 300.0, 110.0, W, H);
        FirstFrameClockProbe.moveTo(vp, Integer.MAX_VALUE, 300.0, 165.0, W, H);
        FirstFrameClockProbe.clockedTick(vp, 0.0069, BASE_NS, NOMINAL_DT, MAX_DT, false);
        boolean vpFull = FirstFrameClockProbe.resolvePaintGeometry(vp, BASE_NS + 300_000L, MAX_DT, PAD,
                new java.awt.Rectangle(viewport), viewport, gx, gy);
        check("AC-5f 光标贴视口上沿、裁剪区 = 视口：判完整（不被视口截断卡死）", vpFull, "");
        Object vp2 = FirstFrameClockProbe.newTrail(config());
        FirstFrameClockProbe.place(vp2, 300.0, 110.0, W, H);
        FirstFrameClockProbe.moveTo(vp2, Integer.MAX_VALUE, 300.0, 165.0, W, H);
        FirstFrameClockProbe.clockedTick(vp2, 0.0069, BASE_NS, NOMINAL_DT, MAX_DT, false);
        boolean vpNot = FirstFrameClockProbe.resolvePaintGeometry(vp2, BASE_NS + 300_000L, MAX_DT, PAD,
                new java.awt.Rectangle(0, 120, 1000, 280), viewport, gx, gy);
        check("AC-5f 裁剪区漏掉视口上缘 20px：判不完整", !vpNot, "");

        // ---- 5g（审查 M1）：带小数的光标坐标下，「我们自己请求的重绘区」一定被判完整。
        //      请求区右 / 下边 = floor(min)+ceil(max−min)+pad，需求区 = ceil(max)+pad，
        //      最多差 1px；判定带 1px 容差。样本覆盖小数部分 0 ~ 0.99 的多种组合。
        int coverSamples = 0;
        int coverFails = 0;
        String coverFirstFail = "";
        double[] fracs = {0.0, 0.13, 0.37, 0.5, 0.77, 0.99};
        for (double fx : fracs) {
            for (double fy : fracs) {
                Object c = FirstFrameClockProbe.newTrail(config());
                FirstFrameClockProbe.place(c, 100.0 + fx, 200.0 + fy, W, H);
                FirstFrameClockProbe.moveTo(c, Integer.MAX_VALUE, 100.0 + fx, 260.0 + fy, W, H);
                long base = BASE_NS;
                FirstFrameClockProbe.clockedTick(c, 0.0069, base, NOMINAL_DT, MAX_DT, false);
                // 用生产公式算出「我们请求的重绘区」，裁剪区 = 它 ∩ 可画范围
                java.awt.Rectangle req = FirstFrameClockProbe.repaintRectFor(c, MAX_DT, PAD)
                        .intersection(PAINTABLE);
                for (double dMs : new double[]{0, 2, 5, 10, 20}) {
                    boolean ok = FirstFrameClockProbe.resolvePaintGeometry(c, base + Math.round(dMs * 1e6),
                            MAX_DT, PAD, req, PAINTABLE, gx, gy);
                    coverSamples++;
                    if (!ok) {
                        coverFails++;
                        if (coverFirstFail.isEmpty()) {
                            coverFirstFail = "fx=" + fx + " fy=" + fy + " Δ=" + dMs + "ms req=" + req;
                        }
                    }
                }
            }
        }
        check("AC-5g 小数坐标下，生产请求的重绘区一律被判完整（样本 " + coverSamples + "）",
                coverSamples > 100 && coverFails == 0, coverFirstFail);
    }

    // ==================== AC-7：经过真实 CaretTrailPanel.paintComponent ====================

    /**
     * 前面的断言都直接驱动 SpringTrail；这一组让真实的 {@code paintComponent} 走一遍，
     * 证明「面板接线」本身：登记了来源的四边形在 paint 时被外推并写回槽位、
     * 裁剪区不完整时画上一次的几何、旧 {@code addQuad} 接口一概不外推。
     * 面板在 headless 下直接构造，画到内存里的 BufferedImage，不显示任何窗口。
     */
    /** AC-7 整段序列允许的最长真实耗时（毫秒）：必须明显小于 MAX_DT（33.3ms），否则外推量被钳平。 */
    private static final long R7_WINDOW_MS = 25;
    private static final int R7_ATTEMPTS = 5;

    /**
     * AC-7 依赖<b>真实时间</b>（paintComponent 内部用 System.nanoTime()，外推量上限是 MAX_DT）。
     * 第一次画面板要加载 Swing / AWT 类，可能耗掉几十毫秒，使两次 paint 的外推量都被钳到
     * MAX_DT、几何逐位相同 —— 这会让「不应相同」的断言偶发误报。
     * 所以：先预热一次；整段序列耗时 &lt; {@link #R7_WINDOW_MS} 才判定，否则重试；
     * {@link #R7_ATTEMPTS} 次都超时就明确 FAIL，<b>不静默放过</b>。
     */
    private static void r7() {
        NeovideConfig cfg = config();
        warmUpPanel(cfg);
        for (int attempt = 1; attempt <= R7_ATTEMPTS; attempt++) {
            if (r7Attempt(cfg)) {
                return;
            }
        }
        check("AC-7 时间窗口：" + R7_ATTEMPTS + " 次尝试整段都超过 " + R7_WINDOW_MS + "ms，无法可靠判定",
                false, "机器太忙或 AWT 初始化异常慢");
    }

    private static void warmUpPanel(NeovideConfig cfg) {
        Object w = newJumpedTrail(EVENTS[0]);
        FirstFrameClockProbe.clockedTick(w, 0.00798, System.nanoTime(), NOMINAL_DT, MAX_DT, false);
        double[] x = new double[4], y = new double[4], out = new double[8];
        FirstFrameClockProbe.tickGeometry(w, x, y);
        FirstFrameClockProbe.paintThroughPanel(cfg, w, x, y, PAD, MAX_DT, null, PANEL_W, PANEL_H, out);
        FirstFrameClockProbe.paintAfterClear(cfg, w, x, y, PAD, MAX_DT, PANEL_W, PANEL_H, out);
        FirstFrameClockProbe.paintThroughPanel(cfg, null, x, y, PAD, MAX_DT, null, PANEL_W, PANEL_H, out);
    }

    /** @return true = 这次尝试在时间窗口内、断言已记录；false = 超时，调用方应重试 */
    private static boolean r7Attempt(NeovideConfig cfg) {
        Ev e = EVENTS[0];
        Object trail = newJumpedTrail(e);
        long tick = System.nanoTime();
        FirstFrameClockProbe.clockedTick(trail, 0.00798, tick, NOMINAL_DT, MAX_DT, false);
        double[] tx = new double[4], ty = new double[4];
        FirstFrameClockProbe.tickGeometry(trail, tx, ty);
        double[] slot = new double[8];

        FirstFrameClockProbe.paintThroughPanel(cfg, trail, tx, ty, PAD, MAX_DT, null,
                PANEL_W, PANEL_H, slot);
        boolean a = slotEquals(slot, tx, ty) && !FirstFrameClockProbe.clockAwaiting(trail);

        sleepMs(4);
        double[] second = new double[8];
        FirstFrameClockProbe.paintThroughPanel(cfg, trail, tx, ty, PAD, MAX_DT, null,
                PANEL_W, PANEL_H, second);
        // 【2026-11-22 N2-zero 契约变更，非缺陷】gate=true 的完整 paint 不再外推：
        // 第二帧仍写回最近 tick 的几何（旧契约这里是「槽位被写成外推几何」）。
        boolean b = slotEquals(second, tx, ty);

        double[] third = new double[8];
        FirstFrameClockProbe.paintThroughPanel(cfg, trail, tx, ty, PAD, MAX_DT,
                new java.awt.Rectangle(0, 0, 10, 10), PANEL_W, PANEL_H, third);
        boolean c = java.util.Arrays.equals(third, second);

        double[] legacy = new double[8];
        FirstFrameClockProbe.paintThroughPanel(cfg, null, tx, ty, PAD, MAX_DT, null,
                PANEL_W, PANEL_H, legacy);
        boolean d = slotEquals(legacy, tx, ty);

        // ---- gate=false（拖选 / 方向键 / 点击）的面板级纯 R3 外推 ----
        // 【2026-11-22 N2-zero 契约变更，非缺陷】gate=true 的面板不再外推（AC-7b），
        // 「resolve 把外推几何写回槽位」这条接线改用 gate=false 夹具继续守门。
        // 第一次 paint 结束 R2 并锚定时钟；sleep 后的第二次 paint 必须写出与 tick 不同的几何。
        Object legacyTrail = newJumpedTrail(e);
        long legacyTickNs = System.nanoTime();
        FirstFrameClockProbe.clockedTickGated(legacyTrail, 0.00798, legacyTickNs,
                NOMINAL_DT, MAX_DT, false, false);
        double[] ltx = new double[4], lty = new double[4];
        FirstFrameClockProbe.tickGeometry(legacyTrail, ltx, lty);
        double[] legacyFirst = new double[8];
        FirstFrameClockProbe.paintThroughPanel(cfg, legacyTrail, ltx, lty, PAD, MAX_DT, null,
                PANEL_W, PANEL_H, legacyFirst);
        sleepMs(4);
        double[] legacySecond = new double[8];
        FirstFrameClockProbe.paintThroughPanel(cfg, legacyTrail, ltx, lty, PAD, MAX_DT, null,
                PANEL_W, PANEL_H, legacySecond);
        boolean e2 = !slotEquals(legacySecond, ltx, lty);

        // 审查 L1（2026-11-21 改为机制断言）：面板 clearCorners 必须让 trail 忘掉
        // 上一次完整画出的几何。旧断言「清空后的候选几何 ≠ 清空前画过的几何」在 N2 下
        // 不稳定：两次 paint 的外推都可能被标称帧钳平，合法的候选可以与第二帧逐位相同
        // （实测慢机器整段耗时 20ms 时 AC-7e 红）。改为直接读 hasPainted：
        // 把 clearCorners → forgetPainted 删掉时它仍为 true，本断言必红。
        sleepMs(4);
        double[] afterClear = new double[8];
        FirstFrameClockProbe.paintAfterClear(cfg, trail, tx, ty, PAD, MAX_DT, PANEL_W, PANEL_H, afterClear);
        boolean f = !FirstFrameClockProbe.hasPainted(trail);

        long elapsedMs = (System.nanoTime() - tick) / 1_000_000L;
        // 【2026-11-22】原来这里判「整段 < 25ms，防止外推被 MAX_DT 钳平」。
        // gate=true 已不外推，AC-7a/b/c 与耗时无关；仍依赖真实时间的只剩 gate=false 的
        // 面板外推（e2）—— 只要它有推进就成立，不需要限窗。没推进则重试一次。
        if (!e2) {
            return false;
        }
        check("AC-7a 首次完整 paint 经面板：槽位 = tick 几何（Δ=0），并结束 R2 暂停", a, "");
        check("AC-7b gate=true 之后的完整 paint 经面板：槽位仍 = 最近 tick 几何（不外推）", b, "");
        check("AC-7b' gate=false 的面板级纯 R3：第二次 paint 写出外推几何（≠ tick 几何）",
                e2, "");
        check("AC-7c 裁剪区不完整经面板：槽位 = 上一次完整画出的几何（逐位相同）", c, "");
        check("AC-7d 旧 addQuad 接口经面板：槽位 = 存入的坐标，不外推", d, "");
        check("AC-7e 面板 clearCorners 后 trail 忘掉上一次完整几何（L1 机制）", f,
                "hasPainted=" + FirstFrameClockProbe.hasPainted(trail)
                        + " 整段耗时 " + elapsedMs + "ms");

        // AC-7e2（2026-11-21 双审 M-1）：机制断言单独存在时，「R4 忽略 hasPainted」
        // （把 SpringTrail 的 `clocked && hasPainted` 改成 `clocked`）会让所有探针仍绿。
        // 这里做端到端确定性验证：清空前完整画旧几何 → 推进一个标称帧 → clear →
        // 不完整 paint。正确实现画新候选；忽略 hasPainted 则画旧几何（两者必然不同）。
        Object l1 = newJumpedTrail(EVENTS[0]);
        FirstFrameClockProbe.clockedTick(l1, NOMINAL_DT, System.nanoTime(),
                NOMINAL_DT, MAX_DT, false);
        double[] lx = new double[4];
        double[] ly = new double[4];
        FirstFrameClockProbe.tickGeometry(l1, lx, ly);
        double[] oldSlot = new double[8];
        double[] partialSlot = new double[8];
        FirstFrameClockProbe.paintAdvanceClearThenPartial(cfg, l1, lx, ly, NOMINAL_DT, MAX_DT,
                PAD, PANEL_W, PANEL_H, oldSlot, partialSlot);
        boolean l1Ok = !java.util.Arrays.equals(partialSlot, oldSlot)
                && !FirstFrameClockProbe.hasPainted(l1);
        check("AC-7e2 clearCorners 后第一次不完整 paint 画新候选（L1 端到端）", l1Ok,
                "old=" + java.util.Arrays.toString(oldSlot)
                        + " partial=" + java.util.Arrays.toString(partialSlot));
        return true;
    }

    private static void sleepMs(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("探针被中断", ie);
        }
    }

    private static boolean slotEquals(double[] slot, double[] x, double[] y) {
        for (int i = 0; i < 4; i++) {
            if (slot[i * 2] != x[i] || slot[i * 2 + 1] != y[i]) {
                return false;
            }
        }
        return true;
    }

    private static boolean near8(double[] x1, double[] y1, double[] x2, double[] y2, double eps) {
        for (int i = 0; i < 4; i++) {
            if (Math.abs(x1[i] - x2[i]) > eps || Math.abs(y1[i] - y2[i]) > eps) {
                return false;
            }
        }
        return true;
    }

    private static boolean sameArr(double[] a, double[] b) {
        for (int i = 0; i < a.length; i++) {
            if (a[i] != b[i]) {
                return false;
            }
        }
        return true;
    }

    private static boolean sameGeometry(Object p, Object q) {
        double[] x1 = new double[4], y1 = new double[4], x2 = new double[4], y2 = new double[4];
        FirstFrameClockProbe.tickGeometry(p, x1, y1);
        FirstFrameClockProbe.tickGeometry(q, x2, y2);
        for (int i = 0; i < 4; i++) {
            if (x1[i] != x2[i] || y1[i] != y2[i]) {
                return false;
            }
        }
        return true;
    }

    // ==================== 工具 ====================

    private static boolean near(double[] a, double[] b) {
        for (int i = 0; i < 4; i++) {
            if (Math.abs(a[i] - b[i]) > 0.05) {
                return false;
            }
        }
        return true;
    }

    private static String fmt(double[] a) {
        return String.format(Locale.ROOT, "%.0f/%.0f/%.0f/%.0f", a[0], a[1], a[2], a[3]);
    }

    private static void check(String name, boolean ok, String detail) {
        if (ok) {
            pass++;
            System.out.println("PASS " + name);
        } else {
            fail++;
            System.out.println("FAIL " + name + (detail.isEmpty() ? "" : "  [" + detail + "]"));
        }
    }
}
