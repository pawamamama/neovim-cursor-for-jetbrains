import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * V-E01-REPLAY —— 离线重放自检（R-1…R-7）。
 *
 * <p>它直接调用 {@link E01Replay} 的合成重放与实机 CSV 入口；
 * 不启动 IDE、不联网、不读用户文本。断言生产类调用、事件时长、fixed-dt 墙钟、
 * 容差/部分重放标记、面积公式与坏输入显式失败。
 */
public final class VE01Replay {

    private static int pass;
    private static int fail;
    private static Path root;

    public static void main(String[] args) throws Exception {
        System.out.println("=== V-E01-REPLAY：C1.1 离线重放自检（R-1..R-7）===");
        root = locateRepoRoot();
        if (root == null) {
            check("R-0 定位仓库根", false, "未找到 CLAUDE.md；请用 -Dneovide.repo=<仓库根>");
            finish();
            return;
        }
        r1();
        E01Replay.Result result = E01Replay.runSynthetic();
        r2(result);
        r3(result);
        r4(result);
        r5(result);
        r6();
        r7();
        finish();
    }

    // ==================== R-1 调用生产类 ====================

    private static void r1() {
        String src = read("tools/e01-replay/E01Replay.java");
        check("R-1a 通过反射调用生产 SpringTrail（setTarget/applyCharsMoved/update）",
                src.contains("SpringTrail\"")
                        && src.contains("\"setTarget\"")
                        && src.contains("\"applyCharsMoved\"")
                        && src.contains("\"update\""),
                "E01Replay 源码");
        String code = stripComments(src);
        check("R-1b 不复刻弹簧/rank/jump 算法（剥注释后检查）",
                !code.contains("4.0 /") && !code.contains("assignRanks")
                        && !code.contains("insertionSort"),
                "E01Replay 源码（剥注释）");
    }

    /** 去掉 // 行注释与 /* *\/ 块注释；字符串里的 // 不处理（本文件无此情形）。 */
    private static String stripComments(String src) {
        String noBlock = src.replaceAll("(?s)/\\*.*?\\*/", "");
        return noBlock.replaceAll("(?m)//.*$", "");
    }

    // ==================== R-2 合成事件与时长 ====================

    private static void r2(E01Replay.Result r) {
        check("R-2a 合成 E01 有 4 个目标事件", r.events.size() == 4,
                "events=" + r.events.size());
        E01Replay.Step first = firstWithEvent(r.recorded, 0);
        boolean cornersOk = first != null
                && near(first.coords[0], 96.0) && near(first.coords[1], 90.0)
                && near(first.coords[2], 104.0) && near(first.coords[3], 90.0)
                && near(first.coords[4], 104.0) && near(first.coords[5], 110.0)
                && near(first.coords[6], 96.0) && near(first.coords[7], 110.0);
        check("R-2b 首次 setTarget 吸附到目标四角（TL/TR/BR/BL）", cornersOk,
                first == null ? "no step" : coordsText(first.coords));
        E01Replay.Step cross = firstWithEvent(r.recorded, 1);
        check("R-2c Enter 跨行：时长集合 {0,50,100ms}",
                cross != null && near(cross.durationsMs[0] + cross.durationsMs[1]
                        + cross.durationsMs[2] + cross.durationsMs[3], 150.0)
                        && max(cross.durationsMs) > 99.0 && min(cross.durationsMs) < 0.01
                        && countNear(cross.durationsMs, 50.0) == 1,
                cross == null ? "no step" : durText(cross.durationsMs));
        E01Replay.Step shortJump = firstWithEvent(r.recorded, 3);
        boolean shortOk = shortJump != null;
        if (shortOk) {
            for (double d : shortJump.durationsMs) {
                if (!near(d, 94.6) && !near(d, 35.2)) {
                    shortOk = false;
                }
            }
        }
        check("R-2d 单行 12px：短跳时长只取 94.6 / 35.2ms", shortOk,
                shortJump == null ? "no step" : durText(shortJump.durationsMs));
        check("R-2e 目标变化帧标记 jump（事件 1/2/3）",
                cross != null && cross.jumped
                        && firstWithEvent(r.recorded, 2).jumped
                        && shortJump != null && shortJump.jumped,
                "cross=" + (cross != null && cross.jumped));
    }

    // ==================== R-3 fixed-dt 墙钟 ====================

    private static void r3(E01Replay.Result r) {
        long dt120 = Math.round(1.0 / 120.0 * 1e9);
        long dt60 = Math.round(1.0 / 60.0 * 1e9);
        int regular120 = 0;
        for (E01Replay.Step s : r.fixed120) {
            if (s.dtNs == dt120) {
                regular120++;
            }
        }
        int regular60 = 0;
        for (E01Replay.Step s : r.fixed60) {
            if (s.dtNs == dt60) {
                regular60++;
            }
        }
        check("R-3a 1/120 重放大部分步长为 8,333,333ns",
                regular120 > r.fixed120.size() * 0.9,
                "regular=" + regular120 + "/" + r.fixed120.size());
        check("R-3b 1/60 重放大部分步长为 16,666,667ns",
                regular60 > r.fixed60.size() * 0.9,
                "regular=" + regular60 + "/" + r.fixed60.size());
        boolean eventsAligned = true;
        for (int i = 0; i < r.events.size(); i++) {
            E01Replay.Step s120 = firstWithEvent(r.fixed120, i);
            E01Replay.Step s60 = firstWithEvent(r.fixed60, i);
            if (s120 == null || s120.timeNs != r.events.get(i).timeNs
                    || s60 == null || s60.timeNs != r.events.get(i).timeNs) {
                eventsAligned = false;
            }
        }
        check("R-3c 两种 fixed-dt 的事件时刻与 recorded 相同（墙钟不移动）",
                eventsAligned, "events=" + r.events.size());
    }

    // ==================== R-4 对照容差 / 部分重放 ====================

    private static void r4(E01Replay.Result r) {
        check("R-4a 合成对照：comparedRows>0 且超容差 0",
                r.comparedRows > 0 && r.compareFailures == 0
                        && r.maxDiff <= 1e-3,
                "rows=" + r.comparedRows + " maxDiff=" + r.maxDiff
                        + " failures=" + r.compareFailures);
        check("R-4b 合成不是部分重放；实机入口标 partial",
                !r.partial
                        && read("tools/e01-replay/E01Replay.java")
                        .contains("速度历史/隐藏配置/行合并历史不可恢复"),
                "partial=" + r.partial);
    }

    // ==================== R-5 面积 / masks ====================

    private static void r5(E01Replay.Result r) {
        double rect = E01Replay.quadArea(new double[]{0, 0, 8, 0, 8, 20, 0, 20});
        double para = E01Replay.quadArea(new double[]{0, 0, 10, 0, 14, 20, 4, 20});
        check("R-5a 鞋带面积：矩形 160 / 平行四边形 200",
                near(rect, 160.0) && near(para, 200.0),
                "rect=" + rect + " para=" + para);
        E01Replay.Step s = firstWithEvent(r.recorded, 2);
        check("R-5b Backspace 合并事件 jump 位与 area 可导出",
                s != null && s.jumped && E01Replay.quadArea(s.coords) > 0.0,
                s == null ? "no step" : "area=" + E01Replay.quadArea(s.coords));
    }

    // ==================== R-6 坏输入显式失败 ====================

    private static void r6() throws Exception {
        Path dir = Files.createTempDirectory("e01-replay-probe-");
        try {
            String ticks = "tick_seq,start_ns,dt_ns\n0,0,1000\n1,1000,1000\n";
            Files.writeString(dir.resolve("ticks.csv"), ticks, StandardCharsets.UTF_8);
            String header = "tick_seq,trail_ordinal,trail_id,current_line,target_cx,"
                    + "target_cy,target_w,target_h,target_changed,x0,y0,x1,y1,x2,y2,x3,y3,"
                    + "duration_ms0,duration_ms1,duration_ms2,duration_ms3,jump_mask";
            String row0 = "0,0,1,0,100,100,8,20,1,96,90,104,90,104,110,96,110,"
                    + "94.6,94.6,35.2,35.2,0";
            String row1 = "1,0,1,0,100,120,8,20,1,96,90,104,90,104,110,96,110,"
                    + "0,50,0,100,15";
            Files.writeString(dir.resolve("ok.csv"), header + "\n" + row0 + "\n" + row1 + "\n",
                    StandardCharsets.UTF_8);
            boolean okRun;
            try {
                E01Replay.Result ok = E01Replay.runDetail(dir.resolve("ok.csv"),
                        dir.resolve("ticks.csv"), 0);
                okRun = ok.events.size() == 2 && ok.partial;
            } catch (Throwable t) {
                okRun = false;
            }
            check("R-6a 合法 detail CSV 能重放并标 partial", okRun, "runDetail(ok)");

            String missing = header.replace("target_cx,", "") + "\n"
                    + row0.replaceFirst("100,", "") + "\n";
            Files.writeString(dir.resolve("missing.csv"), missing, StandardCharsets.UTF_8);
            String missingMsg = failureOf(dir.resolve("missing.csv"), dir.resolve("ticks.csv"));
            check("R-6b 缺列显式失败",
                    missingMsg != null && missingMsg.contains("缺列"),
                    "msg=" + missingMsg);

            Files.writeString(dir.resolve("unordered.csv"), header + "\n" + row1 + "\n"
                    + row0 + "\n", StandardCharsets.UTF_8);
            String unorderedMsg = failureOf(dir.resolve("unordered.csv"),
                    dir.resolve("ticks.csv"));
            check("R-6c tick_seq 乱序显式失败",
                    unorderedMsg != null && unorderedMsg.contains("乱序"),
                    "msg=" + unorderedMsg);

            String empty = header + "\n" + row0.replaceFirst(",100,100,8,20,",
                    ",,100,8,20,") + "\n";
            Files.writeString(dir.resolve("empty.csv"), empty, StandardCharsets.UTF_8);
            String emptyMsg = failureOf(dir.resolve("empty.csv"), dir.resolve("ticks.csv"));
            check("R-6d 空单元格显式失败（未知不是 0）",
                    emptyMsg != null && emptyMsg.contains("为空"),
                    "msg=" + emptyMsg);
        } finally {
            deleteRecursively(dir);
        }
    }

    /** 返回 runDetail 的异常消息；未抛异常返回 null（便于断言「显式失败」）。 */
    private static String failureOf(Path trails, Path ticks) {
        try {
            E01Replay.runDetail(trails, ticks, 0);
            return null;
        } catch (Throwable t) {
            return String.valueOf(t.getMessage());
        }
    }

    // ==================== R-7 headless / 参数 / 不覆盖 ====================

    private static void r7() {
        String src = read("tools/e01-replay/E01Replay.java");
        check("R-7a 不依赖 IDE / 网络",
                !src.contains("com.intellij") && !src.contains("java.net")
                        && !src.contains("CursorDiag"),
                "E01Replay 源码");
        check("R-7b 输入/输出路径来自参数（不写死）",
                src.contains("Paths.get(require(opts, \"out\"))")
                        && src.contains("require(opts, \"input\")"),
                "E01Replay 参数解析");
        check("R-7c 输出已存在时失败，不覆盖",
                src.contains("输出已存在，不覆盖"),
                "E01Replay.writeOutputs");
    }

    // ==================== 工具 ====================

    private static E01Replay.Step firstWithEvent(List<E01Replay.Step> steps, int event) {
        for (E01Replay.Step s : steps) {
            if (s.eventIndex == event) {
                return s;
            }
        }
        return null;
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 0.05;
    }

    private static double max(double[] a) {
        double m = -Double.MAX_VALUE;
        for (double v : a) {
            m = Math.max(m, v);
        }
        return m;
    }

    private static double min(double[] a) {
        double m = Double.MAX_VALUE;
        for (double v : a) {
            m = Math.min(m, v);
        }
        return m;
    }

    private static int countNear(double[] a, double v) {
        int n = 0;
        for (double x : a) {
            if (near(x, v)) {
                n++;
            }
        }
        return n;
    }

    private static String coordsText(double[] c) {
        StringBuilder sb = new StringBuilder();
        for (double v : c) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(String.format(Locale.ROOT, "%.2f", v));
        }
        return sb.toString();
    }

    private static String durText(double[] d) {
        StringBuilder sb = new StringBuilder();
        for (double v : d) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(String.format(Locale.ROOT, "%.1f", v));
        }
        return sb.toString();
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

    private static String read(String rel) {
        try {
            return Files.readString(root.resolve(rel), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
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
                "%n=== V-E01-REPLAY 结果：PASS %d，FAIL %d ===%n", pass, fail);
        if (fail > 0) {
            System.out.println("V-E01-REPLAY RESULT: FAILED");
            System.exit(1);
        }
        System.out.println("V-E01-REPLAY RESULT: ALL PASS");
    }
}
