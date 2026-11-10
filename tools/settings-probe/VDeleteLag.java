import com.github.yyyolo7a79.neovidecursor.core.NeovideConfig;
import com.github.yyyolo7a79.neovidecursor.ui.CaretAnimator;
import com.github.yyyolo7a79.neovidecursor.ui.NeovideCaretManager;
import com.intellij.openapi.editor.Caret;
import com.intellij.openapi.editor.CaretModel;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.editor.EditorKind;
import com.intellij.openapi.editor.InlayModel;
import com.intellij.openapi.editor.SelectionModel;
import com.intellij.openapi.editor.VisualPosition;

import javax.swing.JComponent;
import java.awt.Point;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;

/**
 * V-DELETELAG：D2a「删除时拖尾跟不上」取证日志的守门探针。
 *
 * <h2>它守的是什么</h2>
 * <p>PROMPT §6 要求给 {@code CaretAnimator.refreshTarget} 加一条门控在
 * {@code diagLogging} 下的 {@code [dlag]} 行，用来数「按键后第几帧
 * {@code visualPositionToXY} 才更新」。本探针守四条契约，防止这段诊断
 * 要么变成常驻噪音、要么把快速路径的零昂贵调用契约破坏掉：
 * <ul>
 *   <li><b>DL-1</b> {@code diagLogging=false} 时零 {@code [dlag]} 输出；</li>
 *   <li><b>DL-2</b> 快速路径帧也产出一行，且 {@code fast=1}；</li>
 *   <li><b>DL-3</b> 快速路径帧的 {@code [dlag]} 不做任何昂贵调用
 *       （{@code getOffset} / {@code visualPositionToXY} / {@code offsetToXY} 计数为 0）；</li>
 *   <li><b>DL-4</b> 文档戳变化后，{@code recheck=1} 出现在<b>下一帧</b>
 *       （复现现有 {@code recheckNextFrame} 的既有行为，证明本轮没改判据）。</li>
 * </ul>
 *
 * <h2>为什么用离线 Editor 桩</h2>
 * <p>与 {@code VReadAction} 同一套做法：用 {@code Proxy} 造最小可用的
 * Editor / CaretModel / Caret / Document，驱动<b>生产代码本身</b>的
 * {@code refreshTarget} / {@code runTick}。桩只做平台对象的最小应答，
 * 没有复制任何生产算法（纪律四-G）。
 */
public final class VDeleteLag {
    private static int pass = 0, fail = 0;

    private static VisualPosition vp = new VisualPosition(9, 4);
    /** 文档戳：可改，用来模拟一次删除。 */
    private static long stamp = 1000L;
    private static final int BASE_Y = 120;
    private static final int LINE_HEIGHT = 19;
    private static final int CARET_OFFSET = 40;

    /** 昂贵调用计数（DL-3）。 */
    private static int vpToXYCalls;
    private static int offsetToXYCalls;
    private static int caretOffsetCalls;
    private static int modelOffsetCalls;

    private static CaretAnimator animator;
    private static Method refreshTarget;
    private static Method runTick;
    private static Field fileWriterField;
    private static Field fileTriedField;
    private static PrintWriter writer;
    private static StringWriter sink;

    public static void main(String[] args) throws Exception {
        System.setProperty("neovide.cursor.diag.sample", "15");
        V0Env.install();
        System.out.println("=== V-DELETELAG：删除时拖尾跟不上 · [dlag] 诊断契约 ===");

        Class<?> diag = Class.forName(
                "com.github.yyyolo7a79.neovidecursor.ui.CursorDiag");
        fileWriterField = diag.getDeclaredField("fileWriter");
        fileWriterField.setAccessible(true);
        fileTriedField = diag.getDeclaredField("fileTried");
        fileTriedField.setAccessible(true);

        buildAnimator();

        // ---------------- DL-1：diagLogging=false 零输出 ----------------
        resetSinkAndDisable();
        vp = new VisualPosition(10, 2);   // 制造一帧慢路径
        refreshTarget.invoke(animator);
        String off = sinkAfter(0);
        check("DL-1 diagLogging=false 时不产生任何 [dlag] 输出",
                !off.contains("[dlag]"), "输出=" + oneLine(off));

        // ---------------- 打开诊断，安装内存 sink ----------------
        resetSinkAndEnable();

        // ---------------- DL-2：快速路径帧也出一行 fast=1 ----------------
        //
        // 【2026-11-10 契约变更，非缺陷】[dlag] 新增了状态判重门控（见 DL-5/DL-6）：
        // 完全相同状态的连续帧不再逐帧写。旧写法「连跑两帧同状态、断言第二帧」会
        // 落到被去重的那一帧上，于是必然取不到输出 —— 那是新契约的正确表现。
        // 这里改成断言**真正会写的那一帧**：先换 vp 走慢路径（写出 fast=0），
        // 再同状态跑一帧走快速路径 —— 这一帧的 fast 标志与上一条不同，必定写出。
        // 断言方向不变：快速路径帧必须留一行、且带 fast=1。
        vp = new VisualPosition(11, 0);     // 换位置 → 本帧必走慢路径
        refreshTarget.invoke(animator);
        long markFast = sinkAfterCurrent();
        vpToXYCalls = offsetToXYCalls = caretOffsetCalls = modelOffsetCalls = 0;
        refreshTarget.invoke(animator);     // 同 vp/stamp → 快速路径，fast 标志翻转 → 必写
        String fast = sinkAfter(markFast);
        check("DL-2 快速路径帧产出一行且 fast=1",
                fast.contains("[dlag]") && fast.contains("fast=1"),
                "输出=" + oneLine(fast));

        // ---------------- DL-3：快速路径帧零昂贵调用 ----------------
        check("DL-3 快速路径帧不新增昂贵调用（计数为 0）",
                vpToXYCalls == 0 && offsetToXYCalls == 0
                        && caretOffsetCalls == 0 && modelOffsetCalls == 0,
                "visualPositionToXY=" + vpToXYCalls
                        + " offsetToXY=" + offsetToXYCalls
                        + " Caret.getOffset=" + caretOffsetCalls
                        + " CaretModel.getOffset=" + modelOffsetCalls);

        // ---------------- DL-4：文档戳变化 → 下一帧 recheck=1 ----------------
        long markEdit = sinkAfterCurrent();
        stamp = 2000L;                     // 模拟删除：文档戳变化，vp 不变
        refreshTarget.invoke(animator);    // 帧 A：慢路径，登记 recheckNextFrame
        String edit = sinkAfter(markEdit);
        check("DL-4a 戳变化当帧走慢路径且 recheck=0",
                edit.contains("[dlag]") && edit.contains("fast=0")
                        && edit.contains("recheck=0"),
                "输出=" + oneLine(edit));

        // 帧 B：模拟真实删除时 caret 事件置 forceResync，然后由 tick() 把
        // recheckNextFrame 搬进 recheckThisFrame —— 这是生产里的真实顺序。
        setField(animator, "forceResync", true);
        long markNext = sinkAfterCurrent();
        try {
            runTick.invoke(animator);
        } catch (Throwable t) {
            // runTick 后半段的绘制链依赖更多平台对象；[dlag] 在 refreshTarget
            // 里已经写出，异常不影响本断言（但把原因留给人看）。
            System.out.println("  note: runTick 后半段异常（不影响 [dlag] 断言）："
                    + t.getClass().getSimpleName());
        }
        String next = sinkAfter(markNext);
        check("DL-4b 下一帧 recheck=1（recheckNextFrame 行为未被本轮改动）",
                next.contains("[dlag]") && next.contains("recheck=1"),
                "输出=" + oneLine(next));

        // ---------------- DL-5 / DL-6：2026-11-10 新增的状态判重门控 ----------------
        //
        // 背景：这条日志原先每 tick 一行，实测 40 分钟吃掉 95.5% 的诊断预算，
        // 把同一份文件里 [xshape] / [branch] 的证据全部挤掉（用户 2026-11-10 取证
        // 就是这么丢的）。改成「状态变化才写 + 定时心跳」后必须证明两件事：
        //   DL-5 完全相同的状态不会每帧写一行（否则等于没改）；
        //   DL-6 但也不会彻底静音 —— 心跳保证能区分「没变化」与「日志停了」。
        int heartbeat = Integer.getInteger("neovide.cursor.diag.dlag.heartbeat", 60);
        long markBurst = sinkAfterCurrent();
        int burst = heartbeat * 2 + 5;
        for (int i = 0; i < burst; i++) {
            refreshTarget.invoke(animator);      // vp / stamp 都不变
        }
        int burstLines = countLines(sinkAfter(markBurst), "[dlag]");
        check("DL-5 " + burst + " 个完全相同状态的帧不会逐帧写（判重生效）",
                burstLines < burst,
                "写了 " + burstLines + " 行 / 共 " + burst + " 帧");

        check("DL-6 心跳保证不静音（" + burst + " 帧里至少写 2 行）",
                burstLines >= 2,
                "写了 " + burstLines + " 行；heartbeat=" + heartbeat);

        finish();
    }

    private static int countLines(String text, String needle) {
        int n = 0;
        for (String line : text.split("\\R")) {
            if (line.contains(needle)) {
                n++;
            }
        }
        return n;
    }

    // ---------------------------------------------------------------- 断言

    /** 关闭诊断、清空 sink。 */
    private static void resetSinkAndDisable() throws Exception {
        V0Env.svc.getState().diagLogging = false;
        Class<?> diag = Class.forName("com.github.yyyolo7a79.neovidecursor.ui.CursorDiag");
        diag.getMethod("invalidateEnabled").invoke(null);
        diag.getMethod("resetFileForProbe").invoke(null);
        installSink();
    }

    /** 打开诊断、清空 sink。 */
    private static void resetSinkAndEnable() throws Exception {
        V0Env.svc.getState().diagLogging = true;
        Class<?> diag = Class.forName("com.github.yyyolo7a79.neovidecursor.ui.CursorDiag");
        diag.getMethod("invalidateEnabled").invoke(null);
        diag.getMethod("resetFileForProbe").invoke(null);
        installSink();
    }

    private static void installSink() throws Exception {
        sink = new StringWriter();
        writer = new PrintWriter(sink, true);
        fileTriedField.setBoolean(null, true);
        fileWriterField.set(null, writer);
    }

    private static long sinkAfterCurrent() {
        return sink.getBuffer().length();
    }

    private static String sinkAfter(long mark) {
        String all = sink.getBuffer().toString();
        return all.substring((int) Math.min(mark, all.length()));
    }

    /** 只取 [dlag] 行，且只留第一条用于报错详情。 */
    private static String oneLine(String text) {
        for (String line : text.split("\\R")) {
            if (line.contains("[dlag]")) {
                return line;
            }
        }
        return text.isEmpty() ? "(空)" : text.split("\\R")[0];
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
        System.out.println("=== V-DELETELAG 结果：PASS " + pass + "，FAIL " + fail
                + " === | V-DELETELAG RESULT: " + (fail == 0 ? "ALL PASS" : "FAILED"));
        System.exit(fail == 0 ? 0 : 1);
    }

    // ---------------------------------------------------------------- 脚手架

    private static void buildAnimator() throws Exception {
        Caret primaryCaret = (Caret) Proxy.newProxyInstance(
                VDeleteLag.class.getClassLoader(),
                new Class<?>[]{Caret.class},
                (p, m, a) -> {
                    switch (m.getName()) {
                        case "getVisualPosition":
                            return vp;
                        case "getOffset":
                            caretOffsetCalls++;
                            return CARET_OFFSET;
                        case "getLogicalPosition":
                            return new com.intellij.openapi.editor.LogicalPosition(
                                    vp.line, vp.column);
                        case "hasSelection":
                            return false;
                        case "getLeadSelectionPosition":
                            return vp;
                        case "getLeadSelectionOffset":
                            return CARET_OFFSET;
                        case "toString":
                            return "FakeCaret";
                        case "hashCode":
                            return 99;
                        case "equals":
                            return p == a[0];
                        default:
                            return defaultValue(m.getReturnType());
                    }
                });

        java.util.List<Caret> carets = new ArrayList<>();
        carets.add(primaryCaret);

        CaretModel model = (CaretModel) Proxy.newProxyInstance(
                VDeleteLag.class.getClassLoader(),
                new Class<?>[]{CaretModel.class},
                (p, m, a) -> {
                    switch (m.getName()) {
                        case "getVisualPosition":
                            return vp;
                        case "getOffset":
                            modelOffsetCalls++;
                            return CARET_OFFSET;
                        case "getPrimaryCaret":
                            return primaryCaret;
                        case "getAllCarets":
                            return carets;
                        case "addCaretListener":
                        case "removeCaretListener":
                            return null;
                        default:
                            return defaultValue(m.getReturnType());
                    }
                });

        JComponent content = new JComponent() {
            @Override
            public boolean isShowing() {
                return true;
            }
        };
        content.setSize(900, 700);

        Document doc = (Document) Proxy.newProxyInstance(
                VDeleteLag.class.getClassLoader(),
                new Class<?>[]{Document.class},
                (p, m, a) -> {
                    switch (m.getName()) {
                        case "getLineNumber":
                            return vp.line;
                        case "getLineStartOffset":
                            return 0;
                        case "getLineEndOffset":
                            return 100000;
                        case "getTextLength":
                            return 100000;
                        case "getModificationStamp":
                            return stamp;
                        default:
                            return defaultValue(m.getReturnType());
                    }
                });

        InlayModel inlayModel = (InlayModel) Proxy.newProxyInstance(
                VDeleteLag.class.getClassLoader(),
                new Class<?>[]{InlayModel.class},
                (p, m, a) -> {
                    switch (m.getName()) {
                        case "addListener":
                            return null;
                        case "hasBlockElements":
                            return false;
                        case "getBlockElementsInRange":
                            return new ArrayList<>();
                        default:
                            return defaultValue(m.getReturnType());
                    }
                });

        Editor editor = (Editor) Proxy.newProxyInstance(
                VDeleteLag.class.getClassLoader(),
                new Class<?>[]{Editor.class},
                (p, m, a) -> {
                    switch (m.getName()) {
                        case "getCaretModel":
                            return model;
                        case "visualPositionToXY":
                            vpToXYCalls++;
                            return new Point(200, BASE_Y + vp.line * LINE_HEIGHT);
                        case "offsetToXY":
                            offsetToXYCalls++;
                            return new Point(200, BASE_Y + vp.line * LINE_HEIGHT);
                        case "offsetToVisualPosition":
                            return vp;
                        case "getDocument":
                            return doc;
                        case "getSelectionModel":
                            return selectionModel();
                        case "getInlayModel":
                            return inlayModel;
                        case "getLineHeight":
                            return LINE_HEIGHT;
                        case "getContentComponent":
                            return content;
                        case "getEditorKind":
                            return EditorKind.MAIN_EDITOR;
                        case "isDisposed":
                            return false;
                        case "getProject":
                            return null;
                        case "toString":
                            return "FakeEditor";
                        case "hashCode":
                            return 7;
                        case "equals":
                            return p == a[0];
                        default:
                            return defaultValue(m.getReturnType());
                    }
                });

        Constructor<?> ctor = CaretAnimator.class.getDeclaredConstructor(
                Editor.class, NeovideConfig.class);
        ctor.setAccessible(true);
        animator = (CaretAnimator) ctor.newInstance(editor, NeovideCaretManager.getConfig());

        refreshTarget = CaretAnimator.class.getDeclaredMethod("refreshTarget");
        refreshTarget.setAccessible(true);
        runTick = CaretAnimator.class.getDeclaredMethod("runTick");
        runTick.setAccessible(true);

        detachFromScheduler();
    }

    private static SelectionModel selectionModel() {
        return (SelectionModel) Proxy.newProxyInstance(
                VDeleteLag.class.getClassLoader(),
                new Class<?>[]{SelectionModel.class},
                (p, m, a) -> {
                    switch (m.getName()) {
                        case "getBlockSelectionStarts":
                        case "getBlockSelectionEnds":
                            return new int[0];
                        case "hasSelection":
                            return false;
                        default:
                            return defaultValue(m.getReturnType());
                    }
                });
    }

    /** 摘掉共享调度线程，避免它并发投递 runTick 干扰计数（同 VReadAction）。 */
    private static void detachFromScheduler() throws Exception {
        Class<?> rs = Class.forName(
                "com.github.yyyolo7a79.neovidecursor.ui.RenderScheduler");
        Method unreg = rs.getDeclaredMethod("unregister", CaretAnimator.class);
        unreg.setAccessible(true);
        unreg.invoke(null, animator);
        Field tf = rs.getDeclaredField("thread");
        tf.setAccessible(true);
        Object t = tf.get(null);
        if (t instanceof Thread th) {
            th.join(1000);
        }
        javax.swing.SwingUtilities.invokeAndWait(() -> { });
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, value);
    }

    private static Object defaultValue(Class<?> type) {
        if (type == void.class || !type.isPrimitive()) return null;
        if (type == boolean.class) return false;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == double.class) return 0.0;
        if (type == float.class) return 0.0f;
        if (type == short.class) return (short) 0;
        if (type == byte.class) return (byte) 0;
        if (type == char.class) return (char) 0;
        return null;
    }
}
