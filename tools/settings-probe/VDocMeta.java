import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * V-DOC-META：把「文档元数据与权威模型」纳入门禁（P2，2026-12-02）。
 *
 * <h2>为什么需要它</h2>
 *
 * <p>这个项目已经有过 {@code VDocCheck}（状态数字三处一致），但它只管“数字抄得对不对”。
 * 文档还有第二类腐烂：<b>同一份事实分散在多份文档里，读者不知道信谁</b> ——
 * 一份 2026-10 的调研被当成现状引用、一份作废的 PROMPT 被继续执行、
 * 两份文档都声称自己描述当前行为。这类问题不会让任何“数字”变红，所以之前的门禁看不见。
 *
 * <p>本轮（P2）建立的是<b>只约束新文档</b>的元数据门禁：旧文档通过
 * {@code docs/_meta/grandfather.txt} 豁免，不要求补 frontmatter；新文档必须自带
 * {@code status / authority / scope} 等字段。规则写在 {@code docs/AUTHORITY.md}，
 * 执行由本探针负责。
 *
 * <h2>检查项</h2>
 *
 * <ul>
 *   <li><b>M-0</b> 能定位仓库根（找不到就 FAIL，不静默跳过）</li>
 *   <li><b>M-1</b> {@code docs/_meta/grandfather.txt} 存在且可读（防止门禁空转）</li>
 *   <li><b>M-2</b> 扫描范围内的新文档必须有合法 frontmatter</li>
 *   <li><b>M-3</b> 活跃文档不得使用归档状态（historical / superseded / abandoned）</li>
 *   <li><b>M-4</b> 归档文档不得声明为 current / contract，解析失败也红</li>
 *   <li><b>M-5</b> 同一 scope 只能有一个 current</li>
 *   <li><b>M-6</b> {@code docs/AUTHORITY.md} 必须存在</li>
 * </ul>
 *
 * <p>解析器是手写的（按第一个 {@code :} 拆分），不引入 YAML 库 —— 这个项目的探针零第三方依赖。
 */
public final class VDocMeta {

    private static int pass;
    private static int fail;

    private static final Set<String> STATUSES = Set.of(
            "current", "contract", "reference", "historical", "superseded", "abandoned");
    private static final Set<String> ARCHIVE_STATUSES = Set.of(
            "historical", "superseded", "abandoned");
    private static final Set<String> IMPLEMENTATIONS = Set.of(
            "specified", "built", "installed", "accepted");

    public static void main(String[] args) throws IOException {
        System.out.println("=== V-DOC-META：frontmatter 与权威模型 ===");

        Path root = locateRepoRoot();
        if (root == null) {
            check("M-0 必须能定位仓库根（找不到说明门禁的 cwd 不对，而不是文档没问题）",
                    false, "未找到 CLAUDE.md；请用 -Dneovide.repo=<仓库根> 指定");
            finish();
            return;
        }
        check("M-0 必须能定位仓库根", true, root.toString());

        Path docs = root.resolve("docs");

        // ---------------- M-1：grandfather 清单 ----------------
        Path grandfatherFile = docs.resolve("_meta/grandfather.txt");
        boolean grandfatherReadable = Files.isRegularFile(grandfatherFile) && Files.isReadable(grandfatherFile);
        Set<String> grandfather = new HashSet<>();
        if (grandfatherReadable) {
            for (String line : Files.readAllLines(grandfatherFile, StandardCharsets.UTF_8)) {
                String s = line.strip();
                if (s.isEmpty() || s.startsWith("#")) {
                    continue;
                }
                grandfather.add(normalizePath(s));
            }
        }
        check("M-1 docs/_meta/grandfather.txt 必须存在且可读（防止门禁空转）",
                grandfatherReadable,
                grandfatherReadable ? grandfather.size() + " 条豁免" : "缺失：" + docs.relativize(grandfatherFile));

        List<Path> active = collectActive(root);
        List<Path> archived = collectArchived(root);

        // ---------------- M-2：新文档 frontmatter ----------------
        List<String> m2 = new ArrayList<>();
        if (!grandfatherReadable) {
            m2.add("无法判定：grandfather.txt 缺失，新文档与豁免清单无从比较");
        } else {
            for (Path f : active) {
                String rel = rel(root, f);
                if (grandfather.contains(rel)) {
                    continue;
                }
                Parsed p = parse(f);
                List<String> errors = validate(p);
                if (!errors.isEmpty()) {
                    m2.add(rel + " → " + String.join("；", errors));
                }
            }
        }
        check("M-2 扫描范围内的新文档必须有合法 frontmatter", m2.isEmpty(), join(m2));

        // ---------------- M-3：活跃文档不得使用归档状态 ----------------
        List<String> m3 = new ArrayList<>();
        for (Path f : active) {
            Parsed p = parse(f);
            if (!p.ok()) {
                continue; // 旧文档不要求 frontmatter；解析失败由 M-2（若为新文档）或 M-4 负责
            }
            String status = p.map.get("status");
            if (status != null && ARCHIVE_STATUSES.contains(status)) {
                m3.add(rel(root, f) + " → status: " + status);
            }
        }
        check("M-3 活跃文档不得使用归档状态（historical / superseded / abandoned）", m3.isEmpty(), join(m3));

        // ---------------- M-4：归档文档不得声明 current / contract ----------------
        List<String> m4 = new ArrayList<>();
        for (Path f : archived) {
            if (!startsWithFrontmatter(f)) {
                continue;
            }
            Parsed p = parse(f);
            if (!p.ok()) {
                m4.add(rel(root, f) + " → frontmatter 解析失败：" + p.error);
                continue;
            }
            String status = p.map.get("status");
            if ("current".equals(status) || "contract".equals(status)) {
                m4.add(rel(root, f) + " → status: " + status);
            }
        }
        check("M-4 归档文档不得声明为 current / contract（解析失败也算违规）", m4.isEmpty(), join(m4));

        // ---------------- M-5：同一 scope 只能有一个 current ----------------
        Map<String, List<String>> currentByScope = new LinkedHashMap<>();
        for (Path f : active) {
            Parsed p = parse(f);
            if (!p.ok() || !"current".equals(p.map.get("status"))) {
                continue;
            }
            String scope = p.map.get("scope");
            if (scope == null || scope.isEmpty()) {
                continue; // M-2 会报缺 scope
            }
            currentByScope.computeIfAbsent(normalizeScope(scope), k -> new ArrayList<>()).add(rel(root, f));
        }
        List<String> m5 = new ArrayList<>();
        for (Map.Entry<String, List<String>> e : currentByScope.entrySet()) {
            if (e.getValue().size() > 1) {
                m5.add("scope「" + e.getKey() + "」→ " + String.join(", ", e.getValue()));
            }
        }
        check("M-5 同一 scope 只能有一个 status: current 文档", m5.isEmpty(), join(m5));

        // ---------------- M-6：AUTHORITY.md 必须存在 ----------------
        Path authority = docs.resolve("AUTHORITY.md");
        check("M-6 docs/AUTHORITY.md 必须存在", Files.isRegularFile(authority), rel(root, authority));

        finish();
    }

    // ==================== frontmatter 解析 ====================

    private static final class Parsed {
        final Map<String, String> map = new LinkedHashMap<>();
        String error;

        boolean ok() {
            return error == null;
        }
    }

    private static Parsed parse(Path file) {
        Parsed p = new Parsed();
        List<String> lines;
        try {
            lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            p.error = "读取失败：" + e.getMessage();
            return p;
        }
        if (lines.isEmpty()) {
            p.error = "空文件";
            return p;
        }
        if (!lines.get(0).strip().equals("---")) {
            p.error = "首行不是 ---";
            return p;
        }
        int end = -1;
        for (int i = 1; i < lines.size(); i++) {
            if (lines.get(i).strip().equals("---")) {
                end = i;
                break;
            }
        }
        if (end < 0) {
            p.error = "frontmatter 未闭合（找不到结束的 ---）";
            return p;
        }
        for (int i = 1; i < end; i++) {
            String raw = lines.get(i);
            String s = raw.strip();
            if (s.isEmpty() || s.startsWith("#")) {
                continue;
            }
            int idx = raw.indexOf(':');
            if (idx < 0) {
                p.error = "第 " + (i + 1) + " 行缺少冒号：" + s;
                return p;
            }
            String key = raw.substring(0, idx).strip();
            String value = unquote(raw.substring(idx + 1).strip());
            if (key.isEmpty()) {
                p.error = "第 " + (i + 1) + " 行 key 为空";
                return p;
            }
            if (p.map.containsKey(key)) {
                p.error = "重复 key：" + key;
                return p;
            }
            p.map.put(key, value);
        }
        return p;
    }

    private static List<String> validate(Parsed p) {
        List<String> errors = new ArrayList<>();
        if (!p.ok()) {
            errors.add(p.error);
            return errors;
        }
        Map<String, String> m = p.map;

        String status = m.get("status");
        if (status == null) {
            errors.add("缺 status");
        } else if (!STATUSES.contains(status)) {
            errors.add("status 非法：「" + status + "」");
        }

        String authority = m.get("authority");
        if (authority == null) {
            errors.add("缺 authority");
        } else {
            try {
                int a = Integer.parseInt(authority);
                if (a < 1 || a > 5) {
                    errors.add("authority 越界（须 1..5）：「" + authority + "」");
                }
            } catch (NumberFormatException e) {
                errors.add("authority 不是整数：「" + authority + "」");
            }
        }

        String scope = m.get("scope");
        if (scope == null || scope.isEmpty()) {
            errors.add("缺 scope 或为空");
        }

        String verified = m.get("verified");
        boolean needsVerified = "current".equals(status) || "contract".equals(status);
        if (needsVerified && verified == null) {
            errors.add("status=" + status + " 时 verified 必填");
        }
        if (verified != null && !isValidDate(verified)) {
            errors.add("verified 不是合法 YYYY-MM-DD：「" + verified + "」");
        }

        String implementation = m.get("implementation");
        if (implementation != null && !IMPLEMENTATIONS.contains(implementation)) {
            errors.add("implementation 非法：「" + implementation + "」");
        }

        for (String key : new String[]{"supersedes", "superseded_by"}) {
            if (m.containsKey(key) && m.get(key).isEmpty()) {
                errors.add(key + " 不得为空（无值用 '-'）");
            }
        }
        return errors;
    }

    private static boolean isValidDate(String s) {
        try {
            LocalDate.parse(s);
            return true;
        } catch (DateTimeParseException e) {
            return false;
        }
    }

    private static boolean startsWithFrontmatter(Path file) {
        try {
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            return !lines.isEmpty() && lines.get(0).strip().equals("---");
        } catch (IOException e) {
            return false;
        }
    }

    // ==================== 扫描 ====================

    private static List<Path> collectActive(Path root) throws IOException {
        List<Path> out = new ArrayList<>();
        Path docs = root.resolve("docs");
        addMarkdownFiles(docs, out, "INDEX.md");
        addMarkdownFiles(docs.resolve("design"), out, null);
        addMarkdownFiles(docs.resolve("upstream"), out, null);
        out.sort((a, b) -> a.toString().compareToIgnoreCase(b.toString()));
        return out;
    }

    private static void addMarkdownFiles(Path dir, List<Path> out, String excludeName) throws IOException {
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (Stream<Path> s = Files.list(dir)) {
            s.filter(Files::isRegularFile)
                    .filter(f -> f.getFileName().toString().endsWith(".md"))
                    .filter(f -> excludeName == null || !f.getFileName().toString().equals(excludeName))
                    .forEach(out::add);
        }
    }

    private static List<Path> collectArchived(Path root) throws IOException {
        List<Path> out = new ArrayList<>();
        Path archive = root.resolve("docs/archive");
        if (!Files.isDirectory(archive)) {
            return out;
        }
        try (Stream<Path> s = Files.walk(archive)) {
            s.filter(Files::isRegularFile)
                    .filter(f -> f.getFileName().toString().endsWith(".md"))
                    .forEach(out::add);
        }
        out.sort((a, b) -> a.toString().compareToIgnoreCase(b.toString()));
        return out;
    }

    // ==================== 辅助 ====================

    private static Path locateRepoRoot() {
        String prop = System.getProperty("neovide.repo");
        if (prop != null && !prop.isEmpty()) {
            Path p = Paths.get(prop);
            if (Files.isRegularFile(p.resolve("CLAUDE.md"))) {
                return p.toAbsolutePath().normalize();
            }
        }
        Path p = Paths.get(System.getProperty("user.dir", ".")).toAbsolutePath().normalize();
        for (int i = 0; i < 5 && p != null; i++) {
            if (Files.isRegularFile(p.resolve("CLAUDE.md"))) {
                return p;
            }
            p = p.getParent();
        }
        return null;
    }

    private static String rel(Path root, Path file) {
        return normalizePath(root.relativize(file).toString());
    }

    private static String normalizePath(String s) {
        return s.replace('\\', '/');
    }

    private static String normalizeScope(String s) {
        return s.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private static String unquote(String s) {
        if (s.length() >= 2) {
            char first = s.charAt(0);
            char last = s.charAt(s.length() - 1);
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                return s.substring(1, s.length() - 1);
            }
        }
        return s;
    }

    private static String join(List<String> items) {
        return items.isEmpty() ? "无违规" : String.join("; ", items);
    }

    private static void check(String name, boolean ok, String detail) {
        if (ok) {
            pass++;
            System.out.println("  PASS  " + name + "  [" + detail + "]");
        } else {
            fail++;
            System.out.println("  FAIL  " + name + "  [" + detail + "]");
        }
    }

    private static void finish() {
        System.out.printf("=== V-DOC-META 结果：PASS %d，FAIL %d ===%n", pass, fail);
        if (fail > 0) {
            System.out.println("V-DOC-META RESULT: FAILED");
            System.exit(1);
        }
        System.out.println("V-DOC-META RESULT: ALL PASS");
        System.exit(0);
    }

    private VDocMeta() {
    }
}
