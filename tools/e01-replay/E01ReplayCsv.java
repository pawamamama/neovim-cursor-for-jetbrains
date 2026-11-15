import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * E01Replay 的 CSV 读取与数字文本工具（拆出以保持 E01Replay &lt; 800 行）。
 *
 * <p>只做格式转换与缺失校验；不参与重放物理。空单元格必须显式失败，
 * 不允许把「未知」当 0。
 */
final class E01ReplayCsv {

    private E01ReplayCsv() {
    }

    static List<Map<String, String>> readCsv(Path path) {
        try {
            List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
            if (lines.isEmpty()) {
                throw new IllegalArgumentException("空 CSV：" + path);
            }
            String[] header = splitCsv(lines.get(0));
            List<Map<String, String>> rows = new ArrayList<>();
            for (int i = 1; i < lines.size(); i++) {
                if (lines.get(i).isEmpty()) {
                    continue;
                }
                String[] cells = splitCsv(lines.get(i));
                if (cells.length != header.length) {
                    throw new IllegalArgumentException(path.getFileName()
                            + " 第 " + (i + 1) + " 行列数 " + cells.length
                            + " != 表头 " + header.length + "（缺字段/乱序）");
                }
                Map<String, String> row = new HashMap<>();
                for (int k = 0; k < header.length; k++) {
                    row.put(header[k], cells[k]);
                }
                rows.add(row);
            }
            return rows;
        } catch (java.io.IOException e) {
            throw new IllegalStateException("读 CSV 失败：" + path + "：" + e.getMessage(), e);
        }
    }

    private static String[] splitCsv(String line) {
        return line.split(",", -1);
    }

    static int intOf(Map<String, String> row, String key) {
        return Integer.parseInt(valueOf(row, key));
    }

    static long longOf(Map<String, String> row, String key) {
        return Long.parseLong(valueOf(row, key));
    }

    static double doubleOf(Map<String, String> row, String key) {
        return Double.parseDouble(valueOf(row, key));
    }

    private static String valueOf(Map<String, String> row, String key) {
        String v = row.get(key);
        if (v == null) {
            throw new IllegalArgumentException("缺列：" + key);
        }
        if (v.isEmpty()) {
            throw new IllegalArgumentException("列 " + key + " 为空（未知不是 0）");
        }
        return v;
    }

    static String toStr(double v) {
        return Double.toString(v);
    }

    static String fmt(double v) {
        return String.format(Locale.ROOT, "%.6f", v);
    }
}
