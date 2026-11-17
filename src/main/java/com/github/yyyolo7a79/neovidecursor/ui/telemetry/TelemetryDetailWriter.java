package com.github.yyyolo7a79.neovidecursor.ui.telemetry;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 把 C1.1 的 detail 六条流写成 CSV（schema=2）。
 *
 * <p>只在停止后的后台线程运行：这里的字符串拼接、{@code Double.toString} 都不在热路径。
 * 行数由定长缓冲区容量封顶（写满会自动停止），所以文件大小有界；报告写实际字节数。
 *
 * <p><b>数字约定</b>：坐标/面积/时长用 {@code Double.toString}（最短往返表示、
 * 不受 Locale 影响；NaN/Infinity 原样写出并带 data flag）；未知的整型哨兵写空单元格，
 * 不写 0。
 */
public final class TelemetryDetailWriter {

    public static final String TICKS_HEADER =
            "schema=2,tick_seq,trace_id,start_ns,end_ns,raw_dt_ns,dt_ns,due_ns,posted_ns,"
                    + "dispatch_sleep_ns,dispatch_edt_wait_ns,recovery,recovery_dt_code,"
                    + "target_read_ns,target_changed,trail_count,quad_count_before,"
                    + "quad_count_after,clear_count,clear_mask,spring_tick_count,"
                    + "jump_count,data_flags";

    public static final String TRAILS_HEADER =
            "schema=2,tick_seq,trail_ordinal,trail_id,current_line,target_cx,target_cy,"
                    + "target_w,target_h,target_changed,x0,y0,x1,y1,x2,y2,x3,y3,area_px2,"
                    + "duration_ms0,duration_ms1,duration_ms2,duration_ms3,"
                    + "length_short_circuit_mask,unresolved_reset_mask,clamp_mask,"
                    + "jump_mask,data_flags";

    public static final String QUADS_HEADER =
            "schema=2,tick_seq,quad_ordinal,x0,y0,x1,y1,x2,y2,x3,y3,glow";

    public static final String REPAINTS_HEADER =
            "schema=2,tick_seq,request_seq,trace_id,request_start_ns,request_end_ns,"
                    + "x,y,w,h,area_px2,data_flags";

    public static final String PAINTS_HEADER =
            "schema=2,paint_seq,trace_id,start_ns,end_ns,clip_x,clip_y,clip_w,clip_h,"
                    + "clip_area_px2,coalesced,earliest_request_seq,earliest_request_ns,"
                    + "union_area_px2,caret_event_seq,caret_event_ns,data_flags";

    public static final String EVENTS_HEADER =
            "schema=2,event_seq,trace_id,event_ns,event_kind,tick_seq,data_flags";

    /** 2026-11-17 第七条流：paint 实际画出的几何。字段定义见 docs/E01-FRAME-EVIDENCE.md §4.7。 */
    public static final String PAINTED_HEADER =
            "schema=2,paint_seq,trail_ordinal,x0,y0,x1,y1,x2,y2,x3,y3,geometry_source,"
                    + "extrapolate_dt_ns,glow_layers,glow_width_px,painted_min_x,painted_min_y,"
                    + "painted_max_x,painted_max_y,quad_paint_ns,tick_seq,data_flags";

    private TelemetryDetailWriter() {
    }

    /** 六份文件的写出结果；失败时 {@link #error} 非 null，已写出的路径仍保留。 */
    public static final class DetailWriteResult {
        public final boolean ok;
        public final Path[] paths;
        public final long[] bytes;
        public final int[] rowCounts;
        public final long totalBytes;
        public final String error;

        DetailWriteResult(boolean ok, Path[] paths, long[] bytes, int[] rowCounts,
                          long totalBytes, String error) {
            this.ok = ok;
            this.paths = paths;
            this.bytes = bytes;
            this.rowCounts = rowCounts;
            this.totalBytes = totalBytes;
            this.error = error;
        }
    }

    /**
     * 写七个 detail 文件（2026-11-17 起含 detail-painted）。
     * 任一文件失败都会停止后续写入并返回错误（不静默）。
     */
    public static DetailWriteResult write(TelemetryDetailBuffers b, Path dir, String base) {
        Path[] paths = new Path[7];
        long[] bytes = new long[7];
        int[] rows = new int[7];
        String[] suffixes = {"detail-ticks", "detail-trails", "detail-quads",
                "detail-repaints", "detail-paints", "detail-events", "detail-painted"};
        for (int i = 0; i < paths.length; i++) {
            paths[i] = dir.resolve(base + "-" + suffixes[i] + ".csv");
        }
        if (b == null) {
            return new DetailWriteResult(true, paths, bytes, rows, 0L, null);
        }
        try {
            Files.createDirectories(dir);
            rows[0] = writeTicks(b, paths[0]);
            rows[1] = writeTrails(b, paths[1]);
            rows[2] = writeQuads(b, paths[2]);
            rows[3] = writeRepaints(b, paths[3]);
            rows[4] = writePaints(b, paths[4]);
            rows[5] = writeEvents(b, paths[5]);
            rows[6] = writePainted(b, paths[6]);
            long total = 0L;
            for (int i = 0; i < paths.length; i++) {
                bytes[i] = Files.size(paths[i]);
                total += bytes[i];
            }
            return new DetailWriteResult(true, paths, bytes, rows, total, null);
        } catch (IOException | RuntimeException e) {
            long total = 0L;
            for (int i = 0; i < paths.length; i++) {
                try {
                    if (Files.exists(paths[i])) {
                        bytes[i] = Files.size(paths[i]);
                        total += bytes[i];
                    }
                } catch (IOException ignored) {
                    // 取不到大小就保持 0；错误本身已由下面的 error 返回
                }
            }
            return new DetailWriteResult(false, paths, bytes, rows, total,
                    e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    // ==================== detail-ticks ====================

    private static int writeTicks(TelemetryDetailBuffers b, Path path) throws IOException {
        try (BufferedWriter w = new BufferedWriter(Files.newBufferedWriter(path, StandardCharsets.UTF_8))) {
            w.write(TICKS_HEADER);
            w.newLine();
            for (int i = 0; i < b.tickCount(); i++) {
                writeTickRow(w, b, i);
            }
        }
        return b.tickCount();
    }

    private static void writeTickRow(BufferedWriter w, TelemetryDetailBuffers b, int i)
            throws IOException {
        long due = b.tickDueNs[i];
        long posted = b.tickPostedNs[i];
        long start = b.tickStartNs[i];
        w.write("2,");
        w.write(Integer.toString(i));
        w.write(',');
        w.write(Integer.toString(b.tickTraceId[i]));
        w.write(',');
        w.write(Long.toString(start));
        w.write(',');
        w.write(Long.toString(b.tickEndNs[i]));
        w.write(',');
        w.write(Long.toString(b.tickRawDtNs[i]));
        w.write(',');
        w.write(Long.toString(b.tickDtNs[i]));
        w.write(',');
        writeNullableLong(w, due);
        w.write(',');
        writeNullableLong(w, posted);
        w.write(',');
        writeNullableLong(w, due == Long.MIN_VALUE || posted == Long.MIN_VALUE
                ? Long.MIN_VALUE : posted - due);
        w.write(',');
        writeNullableLong(w, posted == Long.MIN_VALUE
                ? Long.MIN_VALUE : start - posted);
        w.write(',');
        w.write(b.tickRecovery[i] == 1 ? "1" : "0");
        w.write(',');
        w.write(Integer.toString(b.tickRecoveryCode[i]));
        w.write(',');
        if (b.tickTargetReadNs[i] >= 0L) {
            w.write(Long.toString(b.tickTargetReadNs[i]));
        }
        w.write(',');
        w.write(b.tickTargetChanged[i] == 1 ? "1" : "0");
        w.write(',');
        w.write(Integer.toString(b.tickTrailCount[i]));
        w.write(',');
        w.write(Integer.toString(b.tickQuadBefore[i]));
        w.write(',');
        w.write(Integer.toString(b.tickQuadAfter[i]));
        w.write(',');
        w.write(Integer.toString(b.tickClearCount[i]));
        w.write(',');
        w.write(Integer.toString(b.tickClearMask[i]));
        w.write(',');
        w.write(Integer.toString(b.tickSpringTicks[i]));
        w.write(',');
        w.write(Integer.toString(b.tickJumpCount[i]));
        w.write(',');
        w.write(Integer.toString(b.tickFlags[i]));
        w.newLine();
    }

    // ==================== detail-trails ====================

    private static int writeTrails(TelemetryDetailBuffers b, Path path) throws IOException {
        try (BufferedWriter w = new BufferedWriter(Files.newBufferedWriter(path, StandardCharsets.UTF_8))) {
            w.write(TRAILS_HEADER);
            w.newLine();
            for (int i = 0; i < b.trailCount(); i++) {
                writeTrailRow(w, b, i);
            }
        }
        return b.trailCount();
    }

    private static void writeTrailRow(BufferedWriter w, TelemetryDetailBuffers b, int i)
            throws IOException {
        w.write("2,");
        w.write(Integer.toString(b.trailTickSeq[i]));
        w.write(',');
        w.write(Integer.toString(b.trailOrdinal[i]));
        w.write(',');
        w.write(Integer.toString(b.trailId[i]));
        w.write(',');
        w.write(Integer.toString(b.trailCurrentLine[i]));
        w.write(',');
        writeDouble(w, b.trailTargetCx[i]);
        w.write(',');
        writeDouble(w, b.trailTargetCy[i]);
        w.write(',');
        writeDouble(w, b.trailTargetW[i]);
        w.write(',');
        writeDouble(w, b.trailTargetH[i]);
        w.write(',');
        w.write(b.trailTargetChanged[i] == 1 ? "1" : "0");
        w.write(',');
        writeDouble(w, b.trailX0[i]);
        w.write(',');
        writeDouble(w, b.trailY0[i]);
        w.write(',');
        writeDouble(w, b.trailX1[i]);
        w.write(',');
        writeDouble(w, b.trailY1[i]);
        w.write(',');
        writeDouble(w, b.trailX2[i]);
        w.write(',');
        writeDouble(w, b.trailY2[i]);
        w.write(',');
        writeDouble(w, b.trailX3[i]);
        w.write(',');
        writeDouble(w, b.trailY3[i]);
        w.write(',');
        writeDouble(w, quadArea(b.trailX0[i], b.trailY0[i], b.trailX1[i], b.trailY1[i],
                b.trailX2[i], b.trailY2[i], b.trailX3[i], b.trailY3[i]));
        w.write(',');
        writeDouble(w, b.trailDurationMs0[i]);
        w.write(',');
        writeDouble(w, b.trailDurationMs1[i]);
        w.write(',');
        writeDouble(w, b.trailDurationMs2[i]);
        w.write(',');
        writeDouble(w, b.trailDurationMs3[i]);
        w.write(',');
        w.write(Integer.toString(b.trailLengthShortMask[i]));
        w.write(',');
        w.write(Integer.toString(b.trailUnresolvedMask[i]));
        w.write(',');
        w.write(Integer.toString(b.trailClampMask[i]));
        w.write(',');
        w.write(Integer.toString(b.trailJumpMask[i]));
        w.write(',');
        w.write(Integer.toString(b.trailFlags[i]));
        w.newLine();
    }

    // ==================== detail-quads ====================

    private static int writeQuads(TelemetryDetailBuffers b, Path path) throws IOException {
        try (BufferedWriter w = new BufferedWriter(Files.newBufferedWriter(path, StandardCharsets.UTF_8))) {
            w.write(QUADS_HEADER);
            w.newLine();
            for (int i = 0; i < b.quadCount(); i++) {
                w.write("2,");
                w.write(Integer.toString(b.quadTickSeq[i]));
                w.write(',');
                w.write(Integer.toString(b.quadOrdinal[i]));
                w.write(',');
                writeDouble(w, b.quadX0[i]);
                w.write(',');
                writeDouble(w, b.quadY0[i]);
                w.write(',');
                writeDouble(w, b.quadX1[i]);
                w.write(',');
                writeDouble(w, b.quadY1[i]);
                w.write(',');
                writeDouble(w, b.quadX2[i]);
                w.write(',');
                writeDouble(w, b.quadY2[i]);
                w.write(',');
                writeDouble(w, b.quadX3[i]);
                w.write(',');
                writeDouble(w, b.quadY3[i]);
                w.write(',');
                w.write(Float.toString(b.quadGlow[i]));
                w.newLine();
            }
        }
        return b.quadCount();
    }

    // ==================== detail-repaints ====================

    private static int writeRepaints(TelemetryDetailBuffers b, Path path) throws IOException {
        try (BufferedWriter w = new BufferedWriter(Files.newBufferedWriter(path, StandardCharsets.UTF_8))) {
            w.write(REPAINTS_HEADER);
            w.newLine();
            for (int i = 0; i < b.repaintCount(); i++) {
                w.write("2,");
                w.write(Integer.toString(b.repaintTickSeq[i]));
                w.write(',');
                w.write(Integer.toString(b.repaintSeq[i]));
                w.write(',');
                w.write(Integer.toString(b.repaintTraceId[i]));
                w.write(',');
                w.write(Long.toString(b.repaintStartNs[i]));
                w.write(',');
                w.write(Long.toString(b.repaintEndNs[i]));
                w.write(',');
                w.write(Integer.toString(b.repaintX[i]));
                w.write(',');
                w.write(Integer.toString(b.repaintY[i]));
                w.write(',');
                w.write(Integer.toString(b.repaintW[i]));
                w.write(',');
                w.write(Integer.toString(b.repaintH[i]));
                w.write(',');
                w.write(Integer.toString(b.repaintW[i] * b.repaintH[i]));
                w.write(',');
                w.write(Integer.toString(b.repaintFlags[i]));
                w.newLine();
            }
        }
        return b.repaintCount();
    }

    // ==================== detail-paints ====================

    private static int writePaints(TelemetryDetailBuffers b, Path path) throws IOException {
        try (BufferedWriter w = new BufferedWriter(Files.newBufferedWriter(path, StandardCharsets.UTF_8))) {
            w.write(PAINTS_HEADER);
            w.newLine();
            for (int i = 0; i < b.paintCount(); i++) {
                w.write("2,");
                w.write(Integer.toString(b.paintSeq[i]));
                w.write(',');
                w.write(Integer.toString(b.paintTraceId[i]));
                w.write(',');
                w.write(Long.toString(b.paintStartNs[i]));
                w.write(',');
                w.write(Long.toString(b.paintEndNs[i]));
                w.write(',');
                w.write(Integer.toString(b.paintClipX[i]));
                w.write(',');
                w.write(Integer.toString(b.paintClipY[i]));
                w.write(',');
                w.write(Integer.toString(b.paintClipW[i]));
                w.write(',');
                w.write(Integer.toString(b.paintClipH[i]));
                w.write(',');
                w.write(Integer.toString(b.paintClipW[i] * b.paintClipH[i]));
                w.write(',');
                w.write(Integer.toString(b.paintCoalesced[i]));
                w.write(',');
                if (b.paintEarliestSeq[i] < 0) {
                    // 未知：空单元格
                } else {
                    w.write(Integer.toString(b.paintEarliestSeq[i]));
                }
                w.write(',');
                // -1 = 无配对；空单元格而不是把 -1 当真实时间戳。
                writeNullableLong(w, b.paintEarliestNs[i] < 0L
                        ? Long.MIN_VALUE : b.paintEarliestNs[i]);
                w.write(',');
                writeNullableLong(w, b.paintUnionArea[i] < 0L ? Long.MIN_VALUE : b.paintUnionArea[i]);
                w.write(',');
                if (b.paintCaretEventSeq[i] < 0) {
                    // 未知：空单元格
                } else {
                    w.write(Integer.toString(b.paintCaretEventSeq[i]));
                }
                w.write(',');
                // nanoTime 可以为负/零；0 是「没有待处理事件」的哨兵（与 C1 同口径）。
                writeNullableLong(w, b.paintCaretEventNs[i] == 0L
                        ? Long.MIN_VALUE : b.paintCaretEventNs[i]);
                w.write(',');
                w.write(Integer.toString(b.paintFlags[i]));
                w.newLine();
            }
        }
        return b.paintCount();
    }

    // ==================== detail-events ====================

    private static int writeEvents(TelemetryDetailBuffers b, Path path) throws IOException {
        try (BufferedWriter w = new BufferedWriter(Files.newBufferedWriter(path, StandardCharsets.UTF_8))) {
            w.write(EVENTS_HEADER);
            w.newLine();
            for (int i = 0; i < b.eventCount(); i++) {
                w.write("2,");
                w.write(Integer.toString(b.eventSeq[i]));
                w.write(',');
                w.write(Integer.toString(b.eventTraceId[i]));
                w.write(',');
                w.write(Long.toString(b.eventNs[i]));
                w.write(',');
                w.write(b.eventKind[i] == 0 ? "caret" : "manual-e01");
                w.write(',');
                w.write(Integer.toString(b.eventTickSeq[i]));
                w.write(',');
                w.write(Integer.toString(b.eventFlags[i]));
                w.newLine();
            }
        }
        return b.eventCount();
    }

    // ==================== detail-painted（2026-11-17） ====================

    private static int writePainted(TelemetryDetailBuffers b, Path path) throws IOException {
        try (BufferedWriter w = new BufferedWriter(Files.newBufferedWriter(path, StandardCharsets.UTF_8))) {
            w.write(PAINTED_HEADER);
            w.newLine();
            for (int i = 0; i < b.paintedCount(); i++) {
                w.write("2,");
                w.write(Integer.toString(b.paintedPaintSeq[i]));
                w.write(',');
                w.write(Integer.toString(b.paintedTrailOrdinal[i]));
                w.write(',');
                writeDouble(w, b.paintedX0[i]);
                w.write(',');
                writeDouble(w, b.paintedY0[i]);
                w.write(',');
                writeDouble(w, b.paintedX1[i]);
                w.write(',');
                writeDouble(w, b.paintedY1[i]);
                w.write(',');
                writeDouble(w, b.paintedX2[i]);
                w.write(',');
                writeDouble(w, b.paintedY2[i]);
                w.write(',');
                writeDouble(w, b.paintedX3[i]);
                w.write(',');
                writeDouble(w, b.paintedY3[i]);
                w.write(',');
                w.write(sourceName(b.paintedSource[i]));
                w.write(',');
                w.write(Long.toString(b.paintedExtrapolateDtNs[i]));
                w.write(',');
                w.write(Integer.toString(b.paintedGlowLayers[i]));
                w.write(',');
                w.write(Float.toString(b.paintedGlowWidthPx[i]));
                w.write(',');
                writeDouble(w, b.paintedMinX[i]);
                w.write(',');
                writeDouble(w, b.paintedMinY[i]);
                w.write(',');
                writeDouble(w, b.paintedMaxX[i]);
                w.write(',');
                writeDouble(w, b.paintedMaxY[i]);
                w.write(',');
                w.write(Long.toString(b.paintedQuadPaintNs[i]));
                w.write(',');
                if (b.paintedTickSeq[i] < 0) {
                    // 没有可关联的 quad 行（如测量中途开启）：空单元格，不伪造 0。
                } else {
                    w.write(Integer.toString(b.paintedTickSeq[i]));
                }
                w.write(',');
                w.write(Integer.toString(b.paintedFlags[i]));
                w.newLine();
            }
        }
        return b.paintedCount();
    }

    private static String sourceName(byte source) {
        switch (source) {
            case 0: return "tick";
            case 1: return "extrapolated";
            case 2: return "fallback-old";
            case 3: return "fixed";
            default: return "unknown-" + source;
        }
    }

    // ==================== 工具 ====================

    private static void writeDouble(BufferedWriter w, double v) throws IOException {
        w.write(Double.toString(v));
    }

    private static void writeNullableLong(BufferedWriter w, long v) throws IOException {
        if (v != Long.MIN_VALUE) {
            w.write(Long.toString(v));
        }
    }

    /**
     * 鞋带公式：实际四边形面积（绝对值）。
     *
     * <p>已知用例：矩形 (0,0)-(8,0)-(8,20)-(0,20) = 160；
     * 平行四边形 (0,0)-(10,0)-(14,20)-(4,20) = 200。
     */
    public static double quadArea(double x0, double y0, double x1, double y1,
                                  double x2, double y2, double x3, double y3) {
        double sum = x0 * y1 - x1 * y0
                + x1 * y2 - x2 * y1
                + x2 * y3 - x3 * y2
                + x3 * y0 - x0 * y3;
        return Math.abs(sum) * 0.5;
    }
}
