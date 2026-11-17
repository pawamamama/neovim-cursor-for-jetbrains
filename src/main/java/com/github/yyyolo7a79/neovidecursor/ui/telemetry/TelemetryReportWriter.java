package com.github.yyyolo7a79.neovidecursor.ui.telemetry;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * 把一次测量写成 9 个文件（C1 的 2 份 + detail 的 7 份；2026-11-17 起含 detail-painted）。
 *
 * <p><b>不写逐帧文本行到 idea.log</b>：旧 {@code [dlag]} 曾每 tick 一行，
 * 178,089 行里 95.5% 是它，40 分钟撞上总闸后所有诊断一起停。逐帧数据只在内存里，
 * 停止后派生出一份小的 Markdown 汇总、一份 C1 CSV 与 7 份有界的 detail CSV。
 *
 * <p><b>上限</b>：汇总 ≤ 64 KB（超出按行截断并留标记）；CSV 行数 = TARGET tick 数
 * ≤ 缓冲容量（写满会自动停止，所以不会无限长）。
 *
 * <p><b>失败不静默</b>：本方法不抛异常，返回 {@link WriteResult}；调用方必须把失败
 * 变成 {@code LOG.warn} + 错误通知（见 {@code FrameTelemetry.publish}）。
 */
public final class TelemetryReportWriter {

    /**
     * CSV 表头（与 {@code docs/FRAME-TELEMETRY.md} 逐字一致，探针 T-8 守门）。
     *
     * <p>每行一个 TARGET tick。paint / repaint / 光标事件的原始样本只在内存里参与统计，
     * 不导出 —— 否则「行数 ≤ 缓冲容量」无法同时成立。
     */
    public static final String CSV_HEADER =
            "schema=1,tick_seq,trace_id,start_ns,end_ns,due_ns,posted_ns,expected_delay_ns,"
                    + "active,prewarm,tick_cost_ns,dispatch_sleep_ns,dispatch_edt_wait_ns,"
                    + "tick_lateness_ns";

    /** 汇总文件硬上限。 */
    public static final int SUMMARY_MAX_BYTES = 64 * 1024;

    private static final long PREWARM_NS = TelemetrySnapshot.PREWARM_MS * 1_000_000L;

    private TelemetryReportWriter() {
    }

    /** 写出结果。失败时 {@link #error} 非 null，已写出的路径仍保留。 */
    public static final class WriteResult {
        public final boolean ok;
        public final Path summaryPath;
        public final Path csvPath;
        public final long summaryBytes;
        public final long csvBytes;
        /** detail 的七份文件（含 detail-painted）；null = 本次没有 detail。 */
        public final TelemetryDetailWriter.DetailWriteResult detail;
        public final String error;

        WriteResult(boolean ok, Path summaryPath, Path csvPath,
                    long summaryBytes, long csvBytes,
                    TelemetryDetailWriter.DetailWriteResult detail, String error) {
            this.ok = ok;
            this.summaryPath = summaryPath;
            this.csvPath = csvPath;
            this.summaryBytes = summaryBytes;
            this.csvBytes = csvBytes;
            this.detail = detail;
            this.error = error;
        }
    }

    public static WriteResult write(TelemetrySnapshot snap, TelemetryAnalysis analysis, Path dir) {
        Path summaryPath = null;
        Path csvPath = null;
        long summaryBytes = 0L;
        long csvBytes = 0L;
        try {
            Files.createDirectories(dir);
            String stamp = stamp(snap.wallStartMs);
            String base = uniqueBase(dir, stamp + "-" + snap.scenario.id);
            summaryPath = dir.resolve(base + "-summary.md");
            csvPath = dir.resolve(base + "-frames.csv");

            csvBytes = writeCsv(snap, csvPath);
            TelemetryDetailWriter.DetailWriteResult detailResult =
                    TelemetryDetailWriter.write(snap.detail, dir, base);
            String summary = buildStableSummary(snap, analysis, csvBytes, 0L, detailResult);
            if (summary.getBytes(StandardCharsets.UTF_8).length > SUMMARY_MAX_BYTES) {
                // 截断后「本文件 N 字节」必须重新按截断后的长度算，否则报告自报的数字偏大。
                String once = truncateUtf8(summary, SUMMARY_MAX_BYTES);
                long truncatedBytes = once.getBytes(StandardCharsets.UTF_8).length;
                summary = buildStableSummary(snap, analysis, csvBytes, truncatedBytes, detailResult);
            }
            summary = truncateUtf8(summary, SUMMARY_MAX_BYTES);
            Files.writeString(summaryPath, summary, StandardCharsets.UTF_8);
            summaryBytes = Files.size(summaryPath);
            if (!detailResult.ok) {
                return new WriteResult(false, summaryPath, csvPath, summaryBytes, csvBytes,
                        detailResult, "detail: " + detailResult.error);
            }
            return new WriteResult(true, summaryPath, csvPath, summaryBytes, csvBytes,
                    detailResult, null);
        } catch (IOException | RuntimeException e) {
            return new WriteResult(false, summaryPath, csvPath, summaryBytes, csvBytes,
                    null, e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    // ==================== CSV ====================

    private static long writeCsv(TelemetrySnapshot snap, Path path) throws IOException {
        TelemetryBuffers b = snap.buffers;
        long prewarmCutoff = snap.windowStartNs + PREWARM_NS;
        long bytes;
        try (BufferedWriter w = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
            w.write(CSV_HEADER);
            w.newLine();
            for (int i = 0; i < b.tickCount(); i++) {
                long due = b.tickDueNs[i];
                long posted = b.tickPostedNs[i];
                long start = b.tickStartNs[i];
                boolean prewarm = start < prewarmCutoff;
                // 表头第一列是 schema=1；数据行必须也有这一列，否则标准 CSV 解析器整体错位。
                w.write("1,");
                w.write(Integer.toString(i));
                w.write(',');
                w.write(Integer.toString(b.tickTraceId[i]));
                w.write(',');
                w.write(Long.toString(start));
                w.write(',');
                w.write(Long.toString(b.tickEndNs[i]));
                w.write(',');
                writeNullableLong(w, due);
                w.write(',');
                writeNullableLong(w, posted);
                w.write(',');
                w.write(Long.toString(b.tickExpectedNs[i]));
                w.write(',');
                w.write(b.tickActive[i] == 1 ? "1" : "0");
                w.write(',');
                w.write(prewarm ? "1" : "0");
                w.write(',');
                w.write(Long.toString(b.tickEndNs[i] - start));
                w.write(',');
                writeNullableLong(w, due == Long.MIN_VALUE || posted == Long.MIN_VALUE
                        ? Long.MIN_VALUE : posted - due);
                w.write(',');
                writeNullableLong(w, posted == Long.MIN_VALUE
                        ? Long.MIN_VALUE : start - posted);
                w.write(',');
                writeNullableLong(w, due == Long.MIN_VALUE
                        ? Long.MIN_VALUE : start - due);
                w.newLine();
            }
        }
        bytes = Files.size(path);
        return bytes;
    }

    private static void writeNullableLong(BufferedWriter w, long v) throws IOException {
        if (v != Long.MIN_VALUE) {
            w.write(Long.toString(v));
        }
    }

    // ==================== 汇总 ====================

    /**
     * 迭代到「文本里写的自身字节数」等于实际字节数。
     *
     * <p>两处字节数用固定宽度 12 字符，替换不会改变长度，因此最多两轮就稳定。
     */
    private static String buildStableSummary(TelemetrySnapshot snap, TelemetryAnalysis a,
                                             long csvBytes, long initialSummaryBytes,
                                             TelemetryDetailWriter.DetailWriteResult detail) {
        long predicted = Math.max(0L, initialSummaryBytes);
        String text = buildSummary(snap, a, csvBytes, predicted, detail);
        for (int i = 0; i < 4; i++) {
            long actual = text.getBytes(StandardCharsets.UTF_8).length;
            if (actual == predicted) {
                break;
            }
            predicted = actual;
            text = buildSummary(snap, a, csvBytes, predicted, detail);
        }
        return text;
    }

    private static String buildSummary(TelemetrySnapshot snap, TelemetryAnalysis a,
                                       long csvBytes, long summaryBytes,
                                       TelemetryDetailWriter.DetailWriteResult detail) {
        StringBuilder sb = new StringBuilder(8192);
        if (snap.diagLogging) {
            sb.append("> ⚠ 受旧诊断日志干扰，不作结论（diagLogging=true；旧日志开着时 EDT 看门狗也在跑）。\n\n");
        }
        sb.append("# Neovide 光标帧测量报告\n\n");
        sb.append("> 场景：").append(snap.scenario.label).append('\n');
        sb.append("> 停止原因：").append(stopReasonText(snap.stopReason)).append("\n\n");

        appendHeader(sb, snap, a, csvBytes, summaryBytes, detail);
        appendStatement(sb);
        appendTickSection(sb, a);
        appendThresholdSection(sb, a);
        appendIdleSection(sb, a);
        appendPaintSection(sb, a);
        appendNonTargetSection(sb, a);
        appendDetailSection(sb, detail);
        appendSettings(sb, snap);
        appendCannotProve(sb);
        return sb.toString();
    }

    private static void appendHeader(StringBuilder sb, TelemetrySnapshot snap,
                                     TelemetryAnalysis a, long csvBytes, long summaryBytes,
                                     TelemetryDetailWriter.DetailWriteResult detail) {
        sb.append("## 1. 环境与窗口\n\n");
        sb.append("| 项 | 值 |\n|---|---|\n");
        row(sb, "场景", snap.scenario.label);
        row(sb, "插件版本", snap.pluginVersion);
        row(sb, "IDE", snap.ideNameBuild);
        row(sb, "JBR / JDK", snap.javaVersion);
        row(sb, "OS", snap.osName);
        row(sb, "显示器刷新率", snap.displayRefreshHz > 0
                ? snap.displayRefreshHz + " Hz" : "unknown");
        row(sb, "显示器缩放", snap.displayScaleText());
        row(sb, "开始（墙钟）", formatWall(snap.wallStartMs));
        row(sb, "结束（墙钟）", formatWall(snap.wallEndMs));
        row(sb, "时长", seconds(snap.windowDurationNs()));
        row(sb, "停止原因", stopReasonText(snap.stopReason));
        row(sb, "预热排除", "tick " + a.prewarmTicksExcluded + " 条 / paint "
                + a.prewarmPaintsExcluded + " 条（前 " + TelemetrySnapshot.PREWARM_MS + " ms）");
        row(sb, "活动段", a.activeSegments + " 段 / tick " + a.activeTicks
                + " 帧 / " + seconds(a.activeDurationNs));
        row(sb, "测量自身开销估算",
                String.format(Locale.ROOT,
                        "%.3f ms（占活动段 %.4f%%；钩子调用 %d 次，抽样 %d 次 / %.3f ms）",
                        a.estimatedOverheadNs / 1_000_000.0,
                        a.overheadPercentOfActive(), a.hookCalls, a.sampledHookCalls,
                        a.sampledHookNanos / 1_000_000.0));
        row(sb, "缓冲区", "容量 " + snap.buffers.capacity() + " 条/流；估算 "
                + String.format(Locale.ROOT, "%.2f MB", snap.buffers.estimatedBytes() / 1048576.0));
        row(sb, "汇总文件", String.format(Locale.ROOT,
                "本文件 %12d 字节（上限 %d）", summaryBytes, SUMMARY_MAX_BYTES));
        row(sb, "原始数据", String.format(Locale.ROOT,
                "frames.csv %12d 字节（tick %d 行）", csvBytes, snap.buffers.tickCount()));
        if (detail != null) {
            row(sb, "detail 数据", detail.ok
                    ? String.format(Locale.ROOT, "%d 份 CSV，合计 %d 字节",
                            detail.paths.length, detail.totalBytes)
                    : "写文件失败：" + detail.error);
        } else {
            row(sb, "detail 数据", "本次没有 detail 层（旧探针构造的快照）");
        }
        if (snap.detail != null) {
            row(sb, "detail 缓冲", String.format(Locale.ROOT,
                    "容量 tick=%d / row=%d；估算 %.2f MiB；pendingDropped=%d",
                    snap.detail.tickCapacity(), snap.detail.rowCapacity(),
                    snap.detail.estimatedBytes() / 1048576.0,
                    snap.detail.pendingDropped()));
        }
        if (snap.settingsError != null) {
            row(sb, "配置快照", "读取失败：" + snap.settingsError);
        }
        sb.append('\n');
    }

    private static void appendStatement(StringBuilder sb) {
        sb.append("## 2. 指标口径\n\n");
        sb.append("以上是插件内部 tick/paint 频率，不是屏幕呈现帧率；")
                .append("屏幕呈现需要外部采集（PresentMon / 高速录屏），见下一轮 C2。\n\n");
        sb.append("百分位按帧数计算（nearest-rank），不是按时间；")
                .append("时间加权指标单列，用于防止 coordinated omission。\n\n");
    }

    private static void appendTickSection(StringBuilder sb, TelemetryAnalysis a) {
        sb.append("## 3. tick 层（只算 TARGET 活动段）\n\n");
        sb.append("| 指标 | n | min | p50 | p90 | p95 | p99 | p99.9 | max | mean |\n");
        sb.append("|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|\n");
        statsRow(sb, "tick.interval", a.tickInterval, true);
        statsRow(sb, "tick.cost", a.tickCost, true);
        statsRow(sb, "tick.lateness（带符号）", a.tickLateness, true);
        statsRow(sb, "dispatch.sleep（带符号）", a.dispatchSleep, true);
        statsRow(sb, "dispatch.edtWait", a.dispatchEdtWait, true);
        sb.append('\n');
        sb.append(String.format(Locale.ROOT, "- tick/s：%.2f（活动段 %d 帧 ÷ %.3f s）\n",
                a.tickPerSecond, a.activeTicks, a.activeDurationNs / 1_000_000_000.0));
        sb.append(String.format(Locale.ROOT,
                "- 按时间积分的 1%% low：%.3f ms\n", a.onePercentLowNs / 1_000_000.0));
        sb.append(String.format(Locale.ROOT,
                "- 错过的截止次数（按上一帧排定延迟）：%d；按显示器刷新周期：%s\n\n",
                a.missedDeadlinesDelayBased,
                a.missedDeadlinesDisplayBased < 0 ? "unknown"
                        : Long.toString(a.missedDeadlinesDisplayBased)));
    }

    private static void appendThresholdSection(StringBuilder sb, TelemetryAnalysis a) {
        sb.append("### 时间加权（防 coordinated omission）\n\n");
        sb.append("| 阈值 | 个数 | 累计时长 | 占活动段时长 |\n");
        sb.append("|---|---:|---:|---:|\n");
        for (TelemetryAnalysis.ThresholdRow r : a.intervalThresholds) {
            sb.append("| ").append(r.label).append(" | ").append(r.count).append(" | ")
                    .append(ms(r.durationNs)).append(" | ")
                    .append(String.format(Locale.ROOT, "%.3f%%", r.durationPercent))
                    .append(" |\n");
        }
        sb.append('\n');
    }

    private static void appendIdleSection(StringBuilder sb, TelemetryAnalysis a) {
        sb.append("### 空闲帧节奏（TARGET 但没有动画，不混进活动段）\n\n");
        sb.append("| 指标 | n | min | p50 | p90 | p95 | p99 | p99.9 | max | mean |\n");
        sb.append("|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|\n");
        statsRow(sb, "idle tick.interval", a.idleTickInterval, true);
        sb.append('\n');
    }

    private static void appendPaintSection(StringBuilder sb, TelemetryAnalysis a) {
        sb.append("## 4. repaint / paint 层（TARGET 面板）\n\n");
        sb.append("| 指标 | n | min | p50 | p90 | p95 | p99 | p99.9 | max | mean |\n");
        sb.append("|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|\n");
        statsRow(sb, "paint.interval", a.paintInterval, true);
        statsRow(sb, "paint.cost", a.paintCost, true);
        statsRow(sb, "repaint.toPaint", a.repaintToPaint, true);
        statsRow(sb, "caret.toPaint", a.caretToPaint, true);
        statsRow(sb, "repaint.request.area", a.repaintRequestArea, false);
        statsRow(sb, "paint.unionArea", a.paintUnionArea, false);
        statsRow(sb, "caret.event.interval", a.caretEventInterval, true);
        sb.append('\n');
        sb.append("- paint/s：").append(String.format(Locale.ROOT, "%.2f", a.paintPerSecond))
                .append('\n');
        sb.append("- repaint.request 总数：").append(a.totalRepaintRequests)
                .append("；被 paint 覆盖的请求累计：").append(a.totalCoalesced).append('\n');
        sb.append("- caret 事件数：").append(a.caretEventCount)
                .append("；未消费请求被丢弃：").append(a.pendingDropped)
                .append("；非 TARGET 条目溢出：").append(a.nonTargetDropped).append('\n');
        TelemetryAnalysis.Stats ext = a.regionExtensionMilli;
        if (ext.n > 0) {
            sb.append(String.format(Locale.ROOT,
                    "- paint.regionExtension（裁剪区 ÷ 请求并集）：p50=%.3f p99=%.3f max=%.3f（n=%d）\n\n",
                    ext.p50 / 1000.0, ext.p99 / 1000.0, ext.max / 1000.0, ext.n));
        } else {
            sb.append("- paint.regionExtension：n=0（没有可配对的 repaint 请求）\n\n");
        }
    }

    private static void appendDetailSection(StringBuilder sb,
                                            TelemetryDetailWriter.DetailWriteResult detail) {
        sb.append("## 6. C1.1 detail 文件（schema=2；只测不改）\n\n");
        if (detail == null) {
            sb.append("（本次没有 detail 层）\n\n");
            return;
        }
        if (!detail.ok) {
            sb.append("**写文件失败**：").append(detail.error).append("\n\n");
        }
        String[] names = {"detail-ticks", "detail-trails", "detail-quads",
                "detail-repaints", "detail-paints", "detail-events", "detail-painted"};
        for (int i = 0; i < detail.paths.length; i++) {
            sb.append("- ").append(names[i]).append(".csv：")
                    .append(detail.rowCounts[i]).append(" 行 / ")
                    .append(detail.bytes[i]).append(" 字节（")
                    .append(detail.paths[i].getFileName()).append("）\n");
        }
        sb.append('\n');
        sb.append("口径：`detail-ticks` 每 TARGET tick 一行；`detail-trails` 每 spring tick")
                .append("每个 active trail 一行；`detail-quads` 读真实 `CaretTrailPanel.quads`；")
                .append("`detail-repaints` 记录 `panel.repaint(...)` 调用前后时刻；")
                .append("`detail-paints` 记录裁剪区与请求配对；")
                .append("`detail-painted` 记录 paint 实际画出的四角与含辉光涂色包围盒。")
                .append("字段定义见 docs/E01-FRAME-EVIDENCE.md。\n\n");
        sb.append("**这些是插件内部几何与请求记录，不是屏幕呈现证据；**")
                .append("断带是否可见只能由用户录屏裁决。\n\n");
    }

    private static void appendNonTargetSection(StringBuilder sb, TelemetryAnalysis a) {
        sb.append("## 5. 非 TARGET animator 汇总（只计次数与耗时，不进任何分布）\n\n");
        if (a.nonTargets.isEmpty()) {
            sb.append("（无）\n\n");
            return;
        }
        sb.append("| animator | 编辑器种类 | 类别 | tick 数 | tick 总耗时 | paint 数 | paint 总耗时 |\n");
        sb.append("|---:|---|---|---:|---:|---:|---:|\n");
        for (TelemetryAnalysis.NonTargetRow r : a.nonTargets) {
            sb.append("| ").append(r.traceId).append(" | ").append(r.editorKind).append(" | ")
                    .append(r.category).append(" | ").append(r.tickCount).append(" | ")
                    .append(ms(r.tickTotalNs)).append(" | ").append(r.paintCount).append(" | ")
                    .append(ms(r.paintTotalNs)).append(" |\n");
        }
        sb.append('\n');
    }

    private static void appendSettings(StringBuilder sb, TelemetrySnapshot snap) {
        sb.append("## 7. 配置快照（全部 SettingsField.FIELDS）\n\n");
        if (!snap.settingsAvailable) {
            sb.append("读取失败：").append(snap.settingsError == null ? "unknown" : snap.settingsError)
                    .append("\n\n");
            return;
        }
        sb.append("```text\n");
        sb.append(snap.settingsDump);
        if (!snap.settingsDump.endsWith("\n")) {
            sb.append('\n');
        }
        sb.append("```\n\n");
    }

    private static void appendCannotProve(StringBuilder sb) {
        sb.append("## 8. 这份报告不能证明什么\n\n");
        sb.append("- 屏幕呈现帧率（需要 PresentMon / 高速录屏，见下一轮 C2）；\n");
        sb.append("- `RepaintManager` 的双缓冲复制耗时；\n");
        sb.append("- 透明覆盖层导致的父组件绘制耗时；\n");
        sb.append("- EDT 被谁占住（C1 不抓线程栈）；\n");
        sb.append("- 手感好坏（只能由用户实机裁决）。\n");
    }

    private static void statsRow(StringBuilder sb, String name,
                                  TelemetryAnalysis.Stats s, boolean nanos) {
        if (s.n == 0) {
            sb.append("| ").append(name).append(" | 0 | - | - | - | - | - | - | - | - |\n");
            return;
        }
        sb.append("| ").append(name).append(" | ").append(s.n).append(" | ");
        if (nanos) {
            sb.append(ms(s.min)).append(" | ").append(ms(s.p50)).append(" | ")
                    .append(ms(s.p90)).append(" | ").append(ms(s.p95)).append(" | ")
                    .append(ms(s.p99)).append(" | ").append(ms(s.p999)).append(" | ")
                    .append(ms(s.max)).append(" | ")
                    .append(ms((long) s.mean));
        } else {
            sb.append(s.min).append(" | ").append(s.p50).append(" | ")
                    .append(s.p90).append(" | ").append(s.p95).append(" | ")
                    .append(s.p99).append(" | ").append(s.p999).append(" | ")
                    .append(s.max).append(" | ")
                    .append(String.format(Locale.ROOT, "%.2f", s.mean));
        }
        sb.append(" |\n");
    }

    private static void row(StringBuilder sb, String key, String value) {
        sb.append("| ").append(key).append(" | ").append(value == null ? "unknown" : value)
                .append(" |\n");
    }

    private static String ms(long ns) {
        return String.format(Locale.ROOT, "%.3f ms", ns / 1_000_000.0);
    }

    private static String seconds(long ns) {
        return String.format(Locale.ROOT, "%.3f s", ns / 1_000_000_000.0);
    }

    private static String stopReasonText(String reason) {
        if ("auto-120s".equals(reason)) {
            return "auto-120s（达到 120 秒上限）";
        }
        if ("buffer-full".equals(reason)) {
            return "buffer-full（缓冲区写满）";
        }
        if ("dispose".equals(reason)) {
            return "dispose（插件收尾，尽力写出）";
        }
        return "manual（用户停止）";
    }

    /** 同一秒内同名文件已存在时追加 -2、-3…，绝不静默覆盖上一份报告。 */
    private static String uniqueBase(Path dir, String base) {
        String candidate = base;
        int suffix = 2;
        while (Files.exists(dir.resolve(candidate + "-summary.md"))
                || Files.exists(dir.resolve(candidate + "-frames.csv"))) {
            candidate = base + "-" + suffix;
            suffix++;
        }
        return candidate;
    }

    private static String stamp(long wallStartMs) {
        LocalDateTime t = LocalDateTime.ofInstant(
                Instant.ofEpochMilli(wallStartMs), ZoneId.systemDefault());
        return DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT).format(t);
    }

    private static String formatWall(long ms) {
        LocalDateTime t = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault());
        return DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(t);
    }

    /** 按 UTF-8 字节上限截断，保留完整 char（文本只含 BMP 字符）。 */
    static String truncateUtf8(String text, int maxBytes) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= maxBytes) {
            return text;
        }
        String marker = "\n\n[汇总超过 " + maxBytes + " 字节，已截断；原始 tick 数据见 frames.csv]\n";
        int markerBytes = marker.getBytes(StandardCharsets.UTF_8).length;
        int budget = maxBytes - markerBytes;
        int i = 0;
        int used = 0;
        while (i < text.length()) {
            int cp = text.codePointAt(i);
            int charCount = Character.charCount(cp);
            int b = utf8Length(cp);
            if (used + b > budget) {
                break;
            }
            used += b;
            i += charCount;
        }
        return text.substring(0, i) + marker;
    }

    private static int utf8Length(int cp) {
        if (cp < 0x80) {
            return 1;
        }
        if (cp < 0x800) {
            return 2;
        }
        if (cp < 0x10000) {
            return 3;
        }
        return 4;
    }
}
