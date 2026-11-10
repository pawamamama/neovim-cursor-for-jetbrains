import com.github.yyyolo7a79.neovidecursor.core.NeovideConfig;
import com.github.yyyolo7a79.neovidecursor.core.TrailCorner;
import com.github.yyyolo7a79.neovidecursor.settings.NeovideCursorSettings;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * V-SHAPE-GOLDEN —— 形状金表：防止「形状被静默改动、门禁仍 ALL PASS」。
 *
 * <p><b>它补的窟窿</b>：本项目 123 个既有探针守字段链路、控件下标、文档行格式，
 * <b>零个守形状数字</b> —— 四角的 rank 分配与动画时长从未被断言过。
 * 2026-11-06～11-08 形状被静默改动 5 次，门禁次次 {@code ALL PASS}，
 * 用户只能靠肉眼发现「越改越差」。本探针把 0.9.160（{@code MAX_DT=1/30}）
 * 这一版的五组典型动作钉成金表，下一次有人动了 rank 分配或时长公式，
 * 这里会红。
 *
 * <p><b>为什么同时录 rank 与 duration，缺一不可</b>：rank 分配翻了而四个时长值
 * 的<b>集合</b>不变时，只录 duration 会完全漏掉「上下反」这类回归
 * （真实案例见 {@code docs/sessions/2026-11-10-rank-tiebreak}）。
 *
 * <p><b>为什么用反射驱动生产 {@code SpringTrail}，不复刻排序算法</b>：
 * {@code SpringTrail} 是包私有 {@code final} 类，与 {@code VPreviewRank} /
 * {@code VMulti} 的做法一致 —— 只调用它的既有方法
 * （{@code setTarget} / {@code applyCharsMoved} / {@code update}）、
 * 只读它的既有字段（{@code idxScratch} 存着 {@code assignRanks()} 排序后的
 * {@code order[k] = 角点下标}，{@code k} 就是该角的 rank）。
 * 探针自己写一份排序，就是「拿第三份实现验前两份」——两边都错时还会一起绿
 * （CLAUDE.md 陷阱 3）。
 *
 * <p><b>金表数字的来源（AC-8：不许手写）</b>：全部来自本探针自己打印的
 * {@code PRINT=} 调试行 —— 先用全 0 占位跑一次门禁，把打印出来的真实值
 * 原样抄进 {@link #GOLDEN}，再跑一次确认 {@code ALL PASS}。连跑 3 次数字
 * 完全一致才落值（见 REPORT §4）。公式推导（可人工复核，但不是数字来源）：
 * <pre>
 *   短跳（SG-1/2/5）：duration[rank] = shortAnimationLength(0.11) × trailFactors[rank]
 *                     trailFactors = deriveTrailFactors(stretchRatioK=4.5, typingSmoothness=0, slopeTicks=0)
 *                                  = [0.86, 0.86, 0.32, 0.32]（NeovideCursorSettings javadoc 已记录）
 *   跨行（SG-3/4）：   leading = animationLength × (1 - trailSize) = 0.1 × (1-1.0) = 0
 *                     trailing = animationLength = 0.1
 *                     rank≥2 → 0 / rank=1 → 0.05 / rank=0 → 0.1
 * </pre>
 * <b>MAX_DT 不出现在上面任何一条公式里</b>——它只影响
 * {@code CaretAnimator.physicsStepSeconds()} 里 {@code dt} 的单帧钳制，
 * 不影响 {@code TrailCorner.jump()} 给弹簧设的 {@code animationLength} 目标值。
 * 本探针与 {@code MAX_DT} 的具体取值（1/30 或 1/60）无关；按任务书要求在
 * 改完 {@code MAX_DT} 之后取数，只是流程顺序，不是数值依赖。
 */
public final class VShapeGolden {

    private static int pass = 0, fail = 0;

    /** 光标几何（与 {@code VPreviewRank} 同一套惯例，数值本身不影响 rank/duration 的比例关系）。 */
    private static final double W = 8.0, H = 20.0;
    private static final double X0 = 100.0, Y0 = 100.0;

    /** 一次典型单行移动的像素量（与 {@code VLeadingSnap.DX} 一致）。 */
    private static final double DX = 12.0;

    private static final double EPS = 1e-6;

    /** 金表：场景名 → "rank0,rank1,rank2,rank3|dur0,dur1,dur2,dur3"（角序 TL,TR,BR,BL；秒）。 */
    private static final Map<String, String> GOLDEN = new LinkedHashMap<>();

    static {
        // 【2026-11-10】基准取自本机实测（直接在 main 上用生产 SpringTrail 驱动，
        // 见 REPORT-0.9.160.md §4 的三次重复输出）；MAX_DT 已改为 1/30 之后取数
        // （见类注释：数值与 MAX_DT 无关，仅顺序要求）。
        // 角序固定为 TL, TR, BR, BL（与 SpringTrail.CORNER_RELATIVE 一致）。
        GOLDEN.put("SG-1 单行右移（输入）", "0,2,3,1|0.094600,0.035200,0.035200,0.094600");
        GOLDEN.put("SG-2 单行左移（删除）", "2,0,1,3|0.035200,0.094600,0.094600,0.035200");
        GOLDEN.put("SG-3 跨行向上", "1,3,2,0|0.050000,0.000000,0.000000,0.100000");
        GOLDEN.put("SG-4 跨行向下", "2,0,1,3|0.000000,0.100000,0.050000,0.000000");
        // 斜跳：dx=6,dy=9（纵向分量大于横向，仍在同行阈值 H*0.5=10 内），
        // 刻意选「dy > dx」是为了让四角对齐度的排序结构与 SG-1（dy=0）不同
        // （dy<dx 时排序结构恒与纯水平移动相同，见 REPORT §3 的推导）。
        GOLDEN.put("SG-5 斜跳（单行、纵向分量 > 横向）", "0,1,3,2|0.094600,0.094600,0.035200,0.035200");
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== V-SHAPE-GOLDEN：形状金表（rank + duration，五组典型动作）===");

        scenario("SG-1 单行右移（输入）", DX, 0.0, 0);
        scenario("SG-2 单行左移（删除）", -DX, 0.0, 0);
        scenario("SG-3 跨行向上", 40.0, -H, Integer.MAX_VALUE);
        scenario("SG-4 跨行向下", -40.0, H, Integer.MAX_VALUE);
        scenario("SG-5 斜跳（单行、纵向分量 > 横向）", 6.0, 9.0, 0);

        System.out.println();
        System.out.printf("=== V-SHAPE-GOLDEN 结果：PASS %d，FAIL %d ===%n", pass, fail);
        if (fail > 0) {
            System.out.println("V-SHAPE-GOLDEN RESULT: FAILED");
            System.exit(1);
        }
        System.out.println("V-SHAPE-GOLDEN RESULT: ALL PASS");
    }

    /**
     * 跑一组场景：构造生产 {@code NeovideConfig} + 反射驱动生产 {@code SpringTrail}，
     * 取真实 rank[4] 与 duration[4]（角序 TL,TR,BR,BL），与 {@link #GOLDEN} 比对。
     */
    private static void scenario(String name, double dx, double dy, int charsMoved) throws Exception {
        NeovideConfig cfg = new NeovideConfig();
        // 【AC-5：逐项显式写出，不依赖默认值】即使哪天 NeovideConfig / State 的默认值改了，
        // 本探针的输入不会跟着静默漂移。
        cfg.animationLength = 0.1f;
        cfg.shortAnimationLength = 0.11f;
        cfg.trailSize = 1.0f;
        cfg.typingMaxChars = 3f;
        cfg.trailFactors = NeovideCursorSettings.deriveTrailFactors(4.5f, 0f, 0f);

        Class<?> st = Class.forName("com.github.yyyolo7a79.neovidecursor.ui.SpringTrail");
        Constructor<?> ctor = st.getDeclaredConstructor(NeovideConfig.class);
        ctor.setAccessible(true);
        Object trail = ctor.newInstance(cfg);

        Method setTarget = st.getDeclaredMethod("setTarget",
                double.class, double.class, double.class, double.class);
        setTarget.setAccessible(true);
        Method applyCharsMoved = st.getDeclaredMethod("applyCharsMoved", int.class);
        applyCharsMoved.setAccessible(true);
        Method update = st.getDeclaredMethod("update", double.class);
        update.setAccessible(true);

        // 首次 setTarget：直接吸附，落定 previousDest；不触发 jump()。
        setTarget.invoke(trail, X0, Y0, W, H);
        // 真正的一次移动：setTarget 标记 jumped=true，update() 里触发 assignRanks() → jump()。
        applyCharsMoved.invoke(trail, charsMoved);
        setTarget.invoke(trail, X0 + dx, Y0 + dy, W, H);
        update.invoke(trail, 0.0);

        Field idxField = st.getDeclaredField("idxScratch");
        idxField.setAccessible(true);
        Integer[] order = (Integer[]) idxField.get(trail);

        Field cornersField = st.getDeclaredField("corners");
        cornersField.setAccessible(true);
        TrailCorner[] corners = (TrailCorner[]) cornersField.get(trail);

        int n = corners.length;
        int[] rank = new int[n];
        for (int k = 0; k < n; k++) {
            rank[order[k]] = k;
        }
        double[] dur = new double[n];
        for (int i = 0; i < n; i++) {
            dur[i] = corners[i].animationLengthForProbe();
        }

        String actual = formatRank(rank) + "|" + formatDur(dur);
        System.out.println("  PRINT  " + name + "  实测=" + actual);

        String golden = GOLDEN.get(name);
        boolean ok = golden != null && nearGolden(actual, golden);
        check(name + "：rank+duration 与金表一致", ok,
                "金表=" + golden + " 实测=" + actual);
    }

    private static String formatRank(int[] rank) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < rank.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(rank[i]);
        }
        return sb.toString();
    }

    private static String formatDur(double[] dur) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < dur.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(String.format(Locale.ROOT, "%.6f", dur[i]));
        }
        return sb.toString();
    }

    /**
     * rank 部分必须逐位相等（整数、无容差）；duration 部分用容差比较
     * （{@link #EPS}，float→double 链路上的舍入抖动，不是「允许形状漂移」）。
     */
    private static boolean nearGolden(String actual, String golden) {
        String[] a = actual.split("\\|");
        String[] g = golden.split("\\|");
        if (!a[0].equals(g[0])) {
            return false;
        }
        String[] ad = a[1].split(",");
        String[] gd = g[1].split(",");
        if (ad.length != gd.length) {
            return false;
        }
        for (int i = 0; i < ad.length; i++) {
            if (Math.abs(Double.parseDouble(ad[i]) - Double.parseDouble(gd[i])) > EPS) {
                return false;
            }
        }
        return true;
    }

    private static void check(String n, boolean ok, String d) {
        if (ok) {
            pass++;
            System.out.println("  PASS  " + n + "   [" + d + "]");
        } else {
            fail++;
            System.out.println("  FAIL  " + n + "   [" + d + "]");
        }
    }
}
