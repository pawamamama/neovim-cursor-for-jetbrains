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
 * <p><b>为什么用夹具而不是随手造数据</b>：数字（4/1/2/4 → 5/5/8/7）来自实机遥测的
 * 逐帧复算（见 PROMPT 附录 A / §1.3），夹具与录制对不上时 AC-2 当场红，说明夹具错了而不是生产错了。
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
            "0.93@2 0.67@15 0.50@25 0.45@28 0.41@31 0.32@38 0.26@45 0.20@52 0.16@59 0.13@66"),
        new Ev("关#2", false, 910.0, 797.5, 166.0, 852.5, new double[]{0, 100, 50, 0},
            "0.000/23.684 18.572/18.572 30.270/11.699 33.024/2.752 37.342/4.318 44.292/6.954 "
                + "51.256/6.962 58.183/6.925 65.135/6.952 72.063/6.928 79.048/6.991 85.987/6.935 "
                + "92.930/6.946 99.855/6.922",
            "7.843 23.595 30.869 33.283 37.813 44.706 51.608 58.456 65.413 72.342 79.583 "
                + "86.423 93.409",
            "0.93@8 0.62@24 0.49@31 0.45@33 0.39@38 0.31@45 0.25@52 0.20@58 0.16@65 0.12@72"),
        new Ev("开#1", true, 910.0, 797.5, 166.0, 852.5, new double[]{20, 100, 72, 20},
            "0.000/28.549 24.706/24.705 36.659/11.954 38.733/2.073 43.714/4.982 50.654/6.942 "
                + "57.598/6.943 64.544/6.946 75.390/10.845 84.515/9.127 85.735/1.218 92.327/6.595 "
                + "99.265/6.935 106.234/6.971",
            "13.390 30.541 37.044 38.963 43.965 51.048 57.883 64.776 74.084*(1446,202,29,29) "
                + "78.649 84.976 85.953 92.650 99.500",
            "0.54@13 0.96@31 0.84@37 0.81@39 0.71@44 0.57@51 0.46@58 0.37@65 0.24@79 0.19@85 "
                + "0.18@86 0.15@93"),
        new Ev("开#2", true, 166.0, 852.5, 910.0, 797.5, new double[]{72, 20, 20, 100},
            "0.000/12.725 28.831/28.832 41.133/12.302 42.938/1.804 48.191/5.254 55.132/6.939 "
                + "62.091/6.960 69.059/6.968 75.974/6.914 82.916/6.942 89.861/6.945 96.814/6.954 "
                + "103.749/6.933 110.696/6.948",
            "8.636 24.497*(0,660,1093,495) 34.656 41.803 43.169 48.555 55.588 62.495 69.438 "
                + "76.303 83.224 90.166 97.177",
            "0.54@9 0.97@24 0.81@35 0.66@42 0.63@43 0.54@49 0.43@56 0.34@62 0.27@69 0.22@76 "
                + "0.17@83 0.14@90"),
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
        System.out.println("=== V-FIRST-FRAME-CLOCK：E01 首帧时钟（提交 1：R1 + R2）===");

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

        // R1 + R2（本提交的行为）
        int[] r12Expected = {4, 5, 8, 6};
        for (int i = 0; i < EVENTS.length; i++) {
            Ev e = EVENTS[i];
            double peak = peakArea(e);
            Stats s = stats(replay(e, MODE_CLOCKED_TICK_GEOMETRY, peak));
            System.out.println("PRINT R1R2 " + e.name + " big=" + s.big
                    + " maxDrop=" + String.format(Locale.ROOT, "%.2f", s.maxDrop)
                    + " seq=" + seqText(s));
            check("AC-1(R1+R2) " + e.name + " 大变形帧 ≥ " + r12Expected[i],
                    s.big >= r12Expected[i], "got=" + s.big);
        }

        r6();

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

        // R2 兜底：50ms 内没有完整 paint → 恢复推进
        Object f = newJumpedTrail(e);
        FirstFrameClockProbe.clockedTick(f, NOMINAL_DT, BASE_NS, NOMINAL_DT, MAX_DT, false);
        long late = BASE_NS + FirstFrameClockProbe.fallbackNanos() + 1;
        FirstFrameClockProbe.clockedTick(f, 0.0069, late, NOMINAL_DT, MAX_DT, false);
        check("AC-4e R2 兜底：50ms 仍无完整 paint → 恢复推进",
                !FirstFrameClockProbe.clockAwaiting(f), "");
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
