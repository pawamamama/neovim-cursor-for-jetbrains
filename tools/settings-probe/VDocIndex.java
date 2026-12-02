import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * V-DOC-INDEX：把 {@code docs/INDEX.md} 从手抄改成<b>由 git 实测生成</b>（P3，2026-12-02）。
 *
 * <h2>为什么需要它</h2>
 *
 * <p>2026-12-02 的实测：{@code docs/INDEX.md} 第一层 19 行里 7 行行数过期，第二层 36 行里
 * 14 行过期，合计 21 处；{@code 2026-11-21-nominal-step} 被标成「仅 P」，实际同目录已有
 * {@code REPORT.md} 与 {@code FINAL-REPORT.md}。这不是某一次抄错，而是<b>索引的每个数字都是
 * 第二份副本，且没有东西检查它</b> —— 与 {@code VDocCheck} 出现之前的「状态数字失真正是同一类
 * 问题。
 *
 * <p>因此本探针不复述规则，而是让规则变成<b>可生成、可比较、会红</b>的东西：
 *
 * <ul>
 *   <li>路径、计数、行数、会话完整性全部从 {@code git ls-files} 与文件内容推导；</li>
 *   <li>人工只维护三张 sidecar：必读 / 按任务查的选择、会话摘要、墓碑；</li>
 *   <li>同一输入必须逐字节稳定（不写时间戳、不写 commit hash、排序用 {@code String.compareTo}）。</li>
 * </ul>
 *
 * <h2>调用</h2>
 *
 * <pre>
 *   java ... VDocIndex            # 默认 --check：生成并比较，不一致 exit 1
 *   java ... VDocIndex --check
 *   java ... VDocIndex --write    # 先校验，全部通过后写 docs/INDEX.md
 *   java ... VDocIndex --help
 * </pre>
 *
 * <h2>统计口径</h2>
 *
 * <p>只统计 {@code git ls-files -z -- '*.md'} 的<b>已跟踪</b>文件。行数用 {@code wc -l} 语义
 * （{@code '\n'} 的个数）；标题取文件前 8192 字节里的第一个一级标题。
 */
public final class VDocIndex {

    private static final String CHECK = "--check";
    private static final String WRITE = "--write";
    private static final String HELP = "--help";

    private static final Set<String> STATES = Set.of(
            "planned", "delivered", "accepted", "partially-accepted",
            "rejected", "abandoned", "suspended", "superseded");
    private static final Set<String> ACCEPTED_STATES = Set.of("accepted", "partially-accepted");

    private static final Pattern TITLE = Pattern.compile("^#\\s+(.+?)\\s*$", Pattern.MULTILINE);
    private static final Pattern LINK = Pattern.compile("\\]\\(([^)]+)\\)");
    private static final int MAX_TITLE_BYTES = 8192;

    private static int pass;
    private static int fail;

    private static Path root;
    private static List<String> tracked = new ArrayList<>();
    private static Set<String> trackedSet = new TreeSet<>();

    private static final List<String> warnings = new ArrayList<>();

    public static void main(String[] args) {
        String mode = parseMode(args);
        if (mode == null) {
            usage(System.err);
            System.exit(2);
            return;
        }
        if (HELP.equals(mode)) {
            usage(System.out);
            System.exit(0);
            return;
        }
        System.out.println("=== V-DOC-INDEX：生成式索引一致性 ===");
        try {
            run(mode);
        } catch (Exception e) {
            check("P-0 必须能定位仓库根并执行 git ls-files", false,
                    e.getClass().getSimpleName() + ": " + e.getMessage());
            finish(mode, null);
        }
    }

    private static String parseMode(String[] args) {
        if (args.length == 0) {
            return CHECK;
        }
        if (args.length > 1) {
            return null;
        }
        if (CHECK.equals(args[0]) || WRITE.equals(args[0])) {
            return args[0];
        }
        if (HELP.equals(args[0]) || "-h".equals(args[0])) {
            return HELP;
        }
        return null;
    }

    private static void usage(java.io.PrintStream out) {
        out.println("用法：VDocIndex [--check|--write|--help]");
        out.println("  无参数 / --check  生成期望内容并与 docs/INDEX.md 比较；不一致 exit 1");
        out.println("  --write           先跑全部校验，通过后写 docs/INDEX.md");
        out.println("  --help / -h       打印本用法");
    }

    private static void run(String mode) throws IOException {
        root = locateRepoRoot();
        if (root == null) {
            check("P-0 必须能定位仓库根（找不到说明门禁的 cwd 不对，而不是文档没问题）",
                    false, "未找到 CLAUDE.md；请用 -Dneovide.repo=<仓库根> 指定");
            finish(mode, null);
            return;
        }

        tracked = listTrackedMarkdown(root);
        if (tracked == null) {
            check("P-0 必须能执行 git ls-files（失败时不得退回磁盘扫描）",
                    false, "git ls-files 执行失败");
            finish(mode, null);
            return;
        }
        trackedSet = new TreeSet<>(tracked);
        check("P-0 能定位仓库根且 git ls-files 可执行", true,
                root + " / " + tracked.size() + " 份已跟踪 md");

        Path docs = root.resolve("docs");
        Path meta = docs.resolve("_meta");
        Path picksFile = meta.resolve("index-picks.tsv");
        Path summariesFile = meta.resolve("session-summaries.tsv");
        Path tombstonesFile = meta.resolve("index-tombstones.tsv");
        Path baselineFile = meta.resolve("session-baseline.txt");

        boolean sidecarsOk = readable(picksFile) && readable(summariesFile)
                && readable(tombstonesFile) && readable(baselineFile);
        check("P-1 四个 sidecar 必须存在且可读", sidecarsOk,
                sidecarsOk ? "index-picks / session-summaries / index-tombstones / session-baseline"
                        : missingSidecars(picksFile, summariesFile, tombstonesFile, baselineFile));

        List<Pick> picks = readPicks(picksFile);
        Map<String, String> summaries = readSummaries(summariesFile);
        List<Tombstone> tombstones = readTombstones(tombstonesFile);
        Set<String> baseline = readBaseline(baselineFile);

        List<String> p2 = validatePicks(picksFile, sidecarsOk);
        check("P-2 index-picks.tsv 每行 5 列、section 合法、路径存在且是已跟踪 md",
                p2.isEmpty(), p2.isEmpty() ? picks.size() + " 行" : join(p2));

        Sessions sessions = collectSessions();
        Map<String, Status> statuses = readStatuses(sessions);

        String generated = generate(sessions, statuses, picks, summaries, tombstones);

        // P-3 / P-4 在生成之后
        if (CHECK.equals(mode)) {
            Path index = docs.resolve("INDEX.md");
            String actual = Files.isRegularFile(index)
                    ? new String(Files.readAllBytes(index), StandardCharsets.UTF_8) : null;
            List<String> diff = diff(generated, actual);
            boolean same = actual != null && diff.isEmpty();
            check("P-3 生成的 INDEX 与 docs/INDEX.md 一致", same,
                    same ? "逐字节一致（" + countLines(generated) + " 行）"
                            : (actual == null ? "docs/INDEX.md 缺失" : "不一致 " + diff.size() + " 处"));
            if (!same) {
                System.out.println("[index] 过期：docs/INDEX.md 与生成结果不一致"
                        + (diff.isEmpty() ? "" : "（" + diff.size() + " 处）"));
                for (int i = 0; i < Math.min(8, diff.size()); i++) {
                    System.out.println("  " + diff.get(i));
                }
                System.out.println("  运行 java -Dneovide.repo=<仓库根> -cp <probe 类目录> VDocIndex --write 重新生成");
            }
        }

        // P-4：每个活跃会话目录都要有一句摘要（缺了 WARN，不 FAIL）
        List<String> missingSummary = new ArrayList<>();
        for (SessionDir dir : sessions.dirs.values()) {
            Status st = statuses.get(dir.dir);
            String s = st == null ? null : st.get("summary");
            if (blank(s)) {
                s = summaries.get(dir.dir);
            }
            if (blank(s)) {
                missingSummary.add(dir.dir);
            }
        }
        for (String d : missingSummary) {
            warnings.add("P-4 会话目录缺摘要：" + d + "（显示为（无摘要））");
        }
        check("P-4 每个活跃会话目录都有一句摘要", true,
                missingSummary.isEmpty() ? sessions.dirs.size() + "/" + sessions.dirs.size() + " 有摘要"
                        : "缺 " + missingSummary.size() + " 个（WARN，不 FAIL）");

        // P-5：不在 baseline 里的新目录必须有 SESSION-STATUS.md
        List<String> p5 = new ArrayList<>();
        for (SessionDir dir : sessions.dirs.values()) {
            if (baseline.contains(dir.dir)) {
                continue;
            }
            if (!statuses.containsKey(dir.dir)) {
                p5.add(dir.dir + " 缺 SESSION-STATUS.md");
            }
        }
        check("P-5 不在 session-baseline.txt 里的新会话目录必须有 SESSION-STATUS.md",
                p5.isEmpty(), p5.isEmpty() ? "无新增目录" : join(p5));

        // P-6：所有存在的 SESSION-STATUS.md
        List<String> p6 = new ArrayList<>();
        for (Map.Entry<String, Status> e : statuses.entrySet()) {
            p6.addAll(e.getValue().validate(e.getKey()));
        }
        check("P-6 SESSION-STATUS.md frontmatter / state / 验收字段合法",
                p6.isEmpty(), p6.isEmpty() ? statuses.size() + " 份合法" : join(p6));

        // P-7：有交付报告的目录不得写 planned
        List<String> p7 = new ArrayList<>();
        for (SessionDir dir : sessions.dirs.values()) {
            if (!dir.hasReport) {
                continue;
            }
            Status st = statuses.get(dir.dir);
            if (st != null && "planned".equals(st.get("state"))) {
                p7.add(dir.dir + " 有交付报告但 state: planned");
            }
        }
        check("P-7 有交付报告的目录，SESSION-STATUS.state 不得是 planned",
                p7.isEmpty(), p7.isEmpty() ? "无" : join(p7));

        // P-8：生成内容里的相对链接都能解析到已跟踪文件
        List<String> p8 = checkLinks(generated, docs);
        check("P-8 生成的相对链接都能解析到已跟踪文件", p8.isEmpty(),
                p8.isEmpty() ? "无断链" : join(p8));

        // P-9：头部计数与 git 实测一致（解析生成文本，防生成器常量漂移）
        List<String> p9 = checkHeaderCounts(generated, sessions);
        check("P-9 头部计数与 git ls-files 实测一致", p9.isEmpty(),
                p9.isEmpty() ? "一致" : join(p9));

        finish(mode, generated);
    }

    // ==================== 文件清单 ====================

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

    /** NUL 分隔、UTF-8 解码；git 失败返回 null（调用方 FAIL，不退回磁盘扫描）。 */
    private static List<String> listTrackedMarkdown(Path repo) throws IOException {
        ProcessBuilder pb = new ProcessBuilder(
                "git", "-c", "core.quotepath=false", "-C", repo.toString(),
                "ls-files", "-z", "--", "*.md");
        pb.redirectErrorStream(false);
        Process proc = pb.start();
        byte[] out;
        try (InputStream in = proc.getInputStream()) {
            out = in.readAllBytes();
        }
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        try (InputStream in = proc.getErrorStream()) {
            err.write(in.readAllBytes());
        }
        int code;
        try {
            code = proc.waitFor();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
        if (code != 0) {
            System.out.println("  git ls-files 失败（exit " + code + "）："
                    + err.toString(StandardCharsets.UTF_8).strip());
            return null;
        }
        List<String> files = new ArrayList<>();
        for (String s : new String(out, StandardCharsets.UTF_8).split("\u0000", -1)) {
            if (!s.isEmpty()) {
                files.add(s.replace('\\', '/'));
            }
        }
        Collections.sort(files); // String.compareTo，保证跨机器一致
        return files;
    }

    // ==================== sidecar 读取 ====================

    private static final class Pick {
        final String section;
        final String label;
        final List<String> paths;
        final String description;
        final String lastChecked;

        Pick(String section, String label, List<String> paths, String description, String lastChecked) {
            this.section = section;
            this.label = label;
            this.paths = paths;
            this.description = description;
            this.lastChecked = lastChecked;
        }
    }

    private static final class Tombstone {
        final String date;
        final String dir;
        final String summary;

        Tombstone(String date, String dir, String summary) {
            this.date = date;
            this.dir = dir;
            this.summary = summary;
        }
    }

    private static List<Pick> readPicks(Path file) throws IOException {
        List<Pick> out = new ArrayList<>();
        if (!readable(file)) {
            return out;
        }
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isBlank()) {
                continue;
            }
            String[] c = line.split("\t", -1);
            if (c.length != 5) {
                continue;
            }
            List<String> paths = new ArrayList<>();
            for (String p : c[2].split(",", -1)) {
                String s = p.strip();
                if (!s.isEmpty()) {
                    paths.add(s.replace('\\', '/'));
                }
            }
            out.add(new Pick(c[0].strip(), c[1].strip(), paths, c[3], c[4]));
        }
        return out;
    }

    private static Map<String, String> readSummaries(Path file) throws IOException {
        Map<String, String> out = new LinkedHashMap<>();
        if (!readable(file)) {
            return out;
        }
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isBlank()) {
                continue;
            }
            String[] c = line.split("\t", -1);
            if (c.length >= 2) {
                out.put(c[0].strip(), c[1].strip());
            }
        }
        return out;
    }

    private static List<Tombstone> readTombstones(Path file) throws IOException {
        List<Tombstone> out = new ArrayList<>();
        if (!readable(file)) {
            return out;
        }
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isBlank()) {
                continue;
            }
            String[] c = line.split("\t", -1);
            if (c.length >= 3) {
                out.add(new Tombstone(c[0].strip(), c[1].strip(), c[2].strip()));
            }
        }
        return out;
    }

    private static Set<String> readBaseline(Path file) throws IOException {
        Set<String> out = new LinkedHashSet<>();
        if (!readable(file)) {
            return out;
        }
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String s = line.strip();
            if (s.isEmpty() || s.startsWith("#")) {
                continue;
            }
            out.add(s);
        }
        return out;
    }

    private static List<String> validatePicks(Path file, boolean sidecarsOk) throws IOException {
        List<String> errors = new ArrayList<>();
        if (!sidecarsOk || !readable(file)) {
            errors.add("index-picks.tsv 缺失或不可读");
            return errors;
        }
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        if (lines.isEmpty()) {
            errors.add("空文件");
            return errors;
        }
        String header = stripBom(lines.get(0));
        if (!"section\tlabel\tpaths\tdescription\tlast_checked".equals(header)) {
            errors.add("表头必须为 section/label/paths/description/last_checked");
        }
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isBlank()) {
                continue;
            }
            int lineNo = i + 1;
            String[] c = line.split("\t", -1);
            if (c.length != 5) {
                errors.add("第 " + lineNo + " 行不是 5 列（" + c.length + " 列）");
                continue;
            }
            String section = c[0].strip();
            if (!"必读".equals(section) && !"按任务查".equals(section)) {
                errors.add("第 " + lineNo + " 行 section 非法：「" + section + "」");
            }
            List<String> paths = new ArrayList<>();
            for (String p : c[2].split(",", -1)) {
                String s = p.strip();
                if (!s.isEmpty()) {
                    paths.add(s);
                }
            }
            if (paths.isEmpty()) {
                errors.add("第 " + lineNo + " 行 paths 为空");
                continue;
            }
            if ("必读".equals(section) && paths.size() != 1) {
                errors.add("第 " + lineNo + " 行「必读」必须只有一个路径");
            }
            for (String p : paths) {
                String norm = p.replace('\\', '/');
                if (!trackedSet.contains(norm)) {
                    errors.add("第 " + lineNo + " 行路径不是已跟踪 md：" + norm);
                } else if (!Files.isRegularFile(root.resolve(norm))) {
                    errors.add("第 " + lineNo + " 行路径在磁盘上不存在：" + norm);
                }
            }
        }
        return errors;
    }

    // ==================== 会话 ====================

    private static final class SessionDir {
        final String dir;
        final List<String> files = new ArrayList<>();
        boolean hasPrompt;
        boolean hasReport;

        SessionDir(String dir) {
            this.dir = dir;
        }

        String date() {
            return dir.length() >= 10 ? dir.substring(0, 10) : dir;
        }

        String complete() {
            if (hasPrompt && hasReport) {
                return "P+R";
            }
            if (hasReport) {
                return "仅 R";
            }
            if (hasPrompt) {
                return "仅 P";
            }
            return "其他";
        }
    }

    private static final class Sessions {
        final Map<String, SessionDir> dirs = new TreeMap<>();
        int totalMd;
        int directMd;
        int nestedMd;
    }

    private static Sessions collectSessions() {
        Sessions s = new Sessions();
        for (String path : tracked) {
            String prefix = "docs/sessions/";
            if (!path.startsWith(prefix)) {
                continue;
            }
            String rest = path.substring(prefix.length());
            int slash = rest.indexOf('/');
            if (slash < 0) {
                continue;
            }
            String dir = rest.substring(0, slash);
            SessionDir sd = s.dirs.computeIfAbsent(dir, SessionDir::new);
            sd.files.add(path);
            s.totalMd++;
            if (rest.indexOf('/', slash + 1) < 0) {
                s.directMd++;
            } else {
                s.nestedMd++;
            }
            String base = path.substring(path.lastIndexOf('/') + 1);
            if (base.startsWith("PROMPT")) {
                sd.hasPrompt = true;
            }
            if (isDeliveryReport(base)) {
                sd.hasReport = true;
            }
        }
        return s;
    }

    private static boolean isDeliveryReport(String base) {
        if ("REPORT.md".equals(base) || "FINAL-REPORT.md".equals(base)) {
            return true;
        }
        return base.startsWith("REPORT-") && !"REPORT-TO-DECISION.md".equals(base);
    }

    private static Map<String, Status> readStatuses(Sessions sessions) throws IOException {
        Map<String, Status> out = new LinkedHashMap<>();
        Path base = root.resolve("docs/sessions");
        for (SessionDir dir : sessions.dirs.values()) {
            Path f = base.resolve(dir.dir).resolve("SESSION-STATUS.md");
            if (Files.isRegularFile(f)) {
                out.put(dir.dir, Status.parse(f));
            }
        }
        return out;
    }

    private static final class Status {
        final Map<String, String> map = new LinkedHashMap<>();
        String error;

        static Status parse(Path file) {
            Status s = new Status();
            List<String> lines;
            try {
                lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            } catch (IOException e) {
                s.error = "读取失败：" + e.getMessage();
                return s;
            }
            if (lines.isEmpty() || !"---".equals(lines.get(0).strip())) {
                s.error = "首行不是 ---";
                return s;
            }
            int end = -1;
            for (int i = 1; i < lines.size(); i++) {
                if ("---".equals(lines.get(i).strip())) {
                    end = i;
                    break;
                }
            }
            if (end < 0) {
                s.error = "frontmatter 未闭合";
                return s;
            }
            for (int i = 1; i < end; i++) {
                String raw = lines.get(i);
                String t = raw.strip();
                if (t.isEmpty() || t.startsWith("#")) {
                    continue;
                }
                int idx = raw.indexOf(':');
                if (idx < 0) {
                    s.error = "第 " + (i + 1) + " 行缺少冒号：" + t;
                    return s;
                }
                String key = raw.substring(0, idx).strip();
                String value = unquote(raw.substring(idx + 1).strip());
                if (key.isEmpty()) {
                    s.error = "第 " + (i + 1) + " 行 key 为空";
                    return s;
                }
                if (s.map.containsKey(key)) {
                    s.error = "重复 key：" + key;
                    return s;
                }
                s.map.put(key, value);
            }
            return s;
        }

        String get(String key) {
            return map.get(key);
        }

        List<String> validate(String dir) {
            List<String> errors = new ArrayList<>();
            if (error != null) {
                errors.add(dir + " → " + error);
                return errors;
            }
            String state = map.get("state");
            if (state == null || !STATES.contains(state)) {
                errors.add(dir + " → state 非法或缺失：「" + state + "」");
                return errors;
            }
            if (blank(map.get("summary"))) {
                errors.add(dir + " → summary 为空");
            }
            if (!dir.equals(map.get("session"))) {
                errors.add(dir + " → session 与目录名不一致：「" + map.get("session") + "」");
            }
            if (ACCEPTED_STATES.contains(state)) {
                if (!isDate(map.get("accepted_date"))) {
                    errors.add(dir + " → accepted_date 非法：「" + map.get("accepted_date") + "」");
                }
                if (blank(map.get("accepted_version"))) {
                    errors.add(dir + " → accepted_version 为空");
                }
                if (blank(map.get("accepted_scope"))) {
                    errors.add(dir + " → accepted_scope 为空");
                }
                if (blank(map.get("evidence"))) {
                    errors.add(dir + " → evidence 为空");
                }
            }
            if ("partially-accepted".equals(state) && !map.containsKey("open_scope")) {
                errors.add(dir + " → partially-accepted 缺 open_scope（可为空）");
            }
            return errors;
        }
    }

    // ==================== 生成 ====================

    private static String generate(Sessions sessions, Map<String, Status> statuses,
                                   List<Pick> picks, Map<String, String> summaries,
                                   List<Tombstone> tombstones) {
        int total = tracked.size();
        int archive = countPrefix("docs/archive/");
        int active = total - archive;
        int rootCount = 0;
        int docsTop = 0;
        int design = 0;
        int sessionCount = 0;
        int upstream = 0;
        int templates = 0;
        int plans = 0;
        int build = 0;
        int tools = 0;
        for (String p : tracked) {
            if (!p.contains("/")) {
                rootCount++;
            } else if (p.startsWith("docs/") && p.substring(5).indexOf('/') < 0) {
                docsTop++;
            } else if (p.startsWith("docs/design/")) {
                design++;
            } else if (p.startsWith("docs/sessions/")) {
                sessionCount++;
            } else if (p.startsWith("docs/upstream/")) {
                upstream++;
            } else if (p.startsWith("docs/_templates/")) {
                templates++;
            } else if (p.startsWith("plans/")) {
                plans++;
            } else if (p.startsWith("build/")) {
                build++;
            } else if (p.startsWith("tools/")) {
                tools++;
            }
        }

        StringBuilder sb = new StringBuilder();
        sb.append("# 文档索引（自动生成）\n\n");
        sb.append("> 本文件由 tools/settings-probe/VDocIndex.java 生成，不要手改。\n");
        sb.append("> 生成：java ... VDocIndex --write ；校验：java ... VDocIndex\n");
        sb.append("> 统计口径：只统计 git ls-files 已跟踪的 md；未跟踪文件不计入。\n");
        sb.append("> 本项目有 ").append(total).append(" 个已跟踪 md：").append(archive)
                .append(" 份在 docs/archive/，").append(active).append(" 份在活跃目录。\n");
        sb.append("> 分布：根 ").append(rootCount)
                .append(" + docs 顶层 ").append(docsTop)
                .append(" + design ").append(design)
                .append(" + sessions ").append(sessionCount)
                .append(" + upstream ").append(upstream)
                .append(" + _templates ").append(templates)
                .append(" + plans ").append(plans)
                .append(" + build ").append(build)
                .append(" + tools ").append(tools)
                .append(" = ").append(active).append("。\n");
        sb.append("> 会话：").append(sessions.dirs.size()).append(" 个目录 / ")
                .append(sessions.totalMd).append(" 份 md（直接位于会话目录的 ")
                .append(sessions.directMd).append(" 份，嵌套 evidence ")
                .append(sessions.nestedMd).append(" 份）。\n\n");

        sb.append("## 第一层：必读\n\n");
        sb.append("| 文档 | 行数 | 内容 |\n|---|---|---|\n");
        for (Pick p : picks) {
            if (!"必读".equals(p.section)) {
                continue;
            }
            sb.append("| ").append(pathLink(p.paths)).append(" | ")
                    .append(lineCounts(p.paths)).append(" | ")
                    .append(cell(p.description.isEmpty() ? "-" : p.description)).append(" |\n");
        }

        sb.append("\n## 第二层：按任务查\n\n");
        sb.append("| 任务 | 文档 | 行数 | 最后核对 |\n|---|---|---|---|\n");
        for (Pick p : picks) {
            if (!"按任务查".equals(p.section)) {
                continue;
            }
            sb.append("| ").append(cell(p.label)).append(" | ")
                    .append(pathLink(p.paths)).append(" | ")
                    .append(lineCounts(p.paths)).append(" | ")
                    .append(cell(p.lastChecked.isEmpty() ? "-" : p.lastChecked)).append(" |\n");
        }

        sb.append("\n## 全量活跃文档\n");
        appendBucket(sb, "### 根目录", bucket(p -> !p.contains("/")));
        appendBucket(sb, "### docs/ 顶层", bucket(p -> p.startsWith("docs/")
                && p.substring(5).indexOf('/') < 0 && !"docs/INDEX.md".equals(p)));
        appendBucket(sb, "### docs/design", bucket(p -> p.startsWith("docs/design/")));
        appendBucket(sb, "### docs/upstream", bucket(p -> p.startsWith("docs/upstream/")));
        appendBucket(sb, "### docs/_templates", bucket(p -> p.startsWith("docs/_templates/")));
        appendBucket(sb, "### plans", bucket(p -> p.startsWith("plans/")));
        appendBucket(sb, "### build", bucket(p -> p.startsWith("build/")));
        appendBucket(sb, "### tools", bucket(p -> p.startsWith("tools/")));

        sb.append("\n## 会话记录\n\n");
        sb.append("| 日期 | 目录 | 完整 | 状态 | 一句话结论 |\n|---|---|---|---|---|\n");
        List<SessionDir> ordered = new ArrayList<>(sessions.dirs.values());
        ordered.sort((a, b) -> b.dir.compareTo(a.dir));
        for (SessionDir dir : ordered) {
            Status st = statuses.get(dir.dir);
            String state = st == null ? inferState(dir) : st.get("state");
            String summary = st == null ? null : st.get("summary");
            if (blank(summary)) {
                summary = summaries.get(dir.dir);
            }
            if (blank(summary)) {
                summary = "（无摘要）";
            }
            sb.append("| ").append(dir.date())
                    .append(" | [").append(dir.dir).append("](sessions/").append(dir.dir).append("/)")
                    .append(" | `").append(dir.complete()).append("`")
                    .append(" | ").append(cell(displayState(state)))
                    .append(" | ").append(cell(summary)).append(" |\n");
        }
        for (Tombstone t : tombstones) {
            sb.append("| ").append(cell(t.date))
                    .append(" | ~~").append(cell(t.dir)).append("~~")
                    .append(" | - | - | ").append(cell(t.summary)).append(" |\n");
        }
        sb.append("\n> 已归档到 docs/archive/sessions/ 的目录不计入上表；未跟踪目录不计入。\n");

        sb.append("\n## 第三层：已归档\n\n");
        sb.append("| 位置 | 主题 |\n|---|---|\n");
        String[] order = {"reports", "handoffs", "decisions", "prompts", "plans", "design", "sessions", "top"};
        for (String key : order) {
            int n = countArchiveSub(key);
            sb.append("| `").append("top".equals(key) ? "docs/archive/" : "docs/archive/" + key + "/")
                    .append("` | ").append(archiveTopic(key, n)).append(" |\n");
        }

        sb.append("\n## 维护规则\n\n");
        sb.append("1. 本文件由 `tools/settings-probe/VDocIndex.java` 生成，**不要手改**；")
                .append("要改内容就改 sidecar 或源文件，再运行 `--write`。\n");
        sb.append("2. 新增 / 修改文档后先 `git add`（只统计已跟踪 md），再 `--write`；")
                .append("门禁用无参数 `--check`。\n");
        sb.append("3. 新会话目录必须带 `SESSION-STATUS.md`；旧目录查 ")
                .append("`docs/_meta/session-baseline.txt`。\n");
        sb.append("4. 归档只收 `accepted` / `abandoned` / `superseded` 的会话；")
                .append("`docs/archive/` 不计入活跃统计。\n");
        sb.append("5. 「最后核对」是人工判断，不由文件 mtime 推导；写之前先核对代码。\n");
        return sb.toString();
    }

    private static void appendBucket(StringBuilder sb, String heading, List<String> files) {
        sb.append("\n").append(heading).append("\n\n");
        for (String f : files) {
            sb.append("- [").append(display(f)).append("](").append(link(f)).append(") — ")
                    .append(title(f)).append("\n");
        }
    }

    private static List<String> bucket(java.util.function.Predicate<String> pred) {
        List<String> out = new ArrayList<>();
        for (String p : tracked) {
            if (pred.test(p)) {
                out.add(p);
            }
        }
        out.sort(String::compareTo);
        return out;
    }

    private static int countPrefix(String prefix) {
        int n = 0;
        for (String p : tracked) {
            if (p.startsWith(prefix)) {
                n++;
            }
        }
        return n;
    }

    private static int countArchiveSub(String key) {
        int n = 0;
        String prefix = "docs/archive/";
        for (String p : tracked) {
            if (!p.startsWith(prefix)) {
                continue;
            }
            String rest = p.substring(prefix.length());
            int slash = rest.indexOf('/');
            String sub = slash < 0 ? "top" : rest.substring(0, slash);
            if (sub.equals(key)) {
                n++;
            }
        }
        return n;
    }

    private static String archiveTopic(String key, int n) {
        switch (key) {
            case "reports":
                return n + " 份：修复 / 审计 / 交付报告（BATCH3、CODE-AUDIT、FINAL-AUDIT、STEP-B/C、COMMENT-AUDIT、NIGHT-RUN、VERSION / RELEASE-NOTES 等）";
            case "handoffs":
                return n + " 份：历次交接（HANDOFF-2026-10-30 ~ 11-03、BATCH2 / BATCH3、FADE、NEXT）";
            case "decisions":
                return n + " 份：决策报告与面板决策（DECISION-REPORT、DECISIONS-PANEL、LEADING-SNAP-DECISION）";
            case "prompts":
                return n + " 份：一次性施工提示词（`PROMPT-*`，含已作废 / 已合并）";
            case "plans":
                return n + " 份：2026-10 的会话计划（工作区整理、`RUNTIME_SWITCH_KEYS` 重构、BUG-007、辉光淡出、md 收缩等）";
            case "design":
                return n + " 份：旧设计文档（设置系统重构系列、上游调研、多光标、IME 调研、优化批次）";
            case "sessions":
                return n + " 份：会话目录（P4 归档目标；当前无已跟踪 md）";
            default:
                return n + " 份：早期进度与旧版任务书（`PROGRESS` / `ROADMAP` / `VERSIONS` / `README.xx` 等）";
        }
    }

    private static String pathLink(List<String> paths) {
        List<String> parts = new ArrayList<>();
        for (String p : paths) {
            parts.add("[" + display(p) + "](" + link(p) + ")");
        }
        return String.join(" / ", parts);
    }

    /** 显示文本：docs/ 下的文件去掉前缀；其余保持仓库相对路径。 */
    private static String display(String path) {
        return path.startsWith("docs/") ? path.substring(5) : path;
    }

    /** 链接目标：相对 docs/INDEX.md。 */
    private static String link(String path) {
        return path.startsWith("docs/") ? path.substring(5) : "../" + path;
    }

    private static String lineCounts(List<String> paths) {
        List<String> parts = new ArrayList<>();
        for (String p : paths) {
            parts.add(String.valueOf(lineCount(p)));
        }
        return String.join(" / ", parts);
    }

    private static String lineCount(String path) {
        try {
            byte[] bytes = Files.readAllBytes(root.resolve(path));
            int n = 0;
            for (byte b : bytes) {
                if (b == '\n') {
                    n++;
                }
            }
            return String.valueOf(n);
        } catch (IOException e) {
            return "?";
        }
    }

    private static String title(String path) {
        try (InputStream in = Files.newInputStream(root.resolve(path))) {
            byte[] head = in.readNBytes(MAX_TITLE_BYTES);
            String text = stripBom(new String(head, StandardCharsets.UTF_8));
            Matcher m = TITLE.matcher(text);
            if (m.find()) {
                String t = m.group(1).replace("`", "").replace("**", "").replaceAll("\\s+", " ").strip();
                if (!t.isEmpty()) {
                    return cell(t);
                }
            }
        } catch (IOException ignored) {
            // 回退文件名：索引不能因为一个读不了的文件而丢条目。
        }
        return cell(path.substring(path.lastIndexOf('/') + 1));
    }

    private static String cell(String s) {
        return s.replace("|", "\\|").replace("\r", " ").replace("\n", " ");
    }

    private static String displayState(String state) {
        if (state == null) {
            return "未知";
        }
        switch (state) {
            case "planned":
                return "待执行";
            case "delivered":
                return "已交付待验收";
            case "accepted":
                return "已验收";
            case "partially-accepted":
                return "部分验收";
            case "rejected":
                return "已否决";
            case "abandoned":
                return "已作废";
            case "suspended":
                return "暂挂";
            case "superseded":
                return "已被取代";
            case "handoff":
                return "交接";
            default:
                return state;
        }
    }

    private static String inferState(SessionDir dir) {
        if (dir.hasReport) {
            return "delivered";
        }
        if (dir.hasPrompt) {
            return "planned";
        }
        return "handoff";
    }

    // ==================== 校验辅助 ====================

    private static List<String> checkLinks(String generated, Path docs) {
        List<String> errors = new ArrayList<>();
        Matcher m = LINK.matcher(generated);
        Set<String> seen = new LinkedHashSet<>();
        while (m.find()) {
            String target = m.group(1).strip();
            if (target.isEmpty() || target.startsWith("#") || target.startsWith("http")) {
                continue;
            }
            if (!seen.add(target)) {
                continue;
            }
            String rel = resolveLink(docs, target);
            if (rel == null || rel.isEmpty()) {
                errors.add("无法解析：" + target);
                continue;
            }
            if (target.endsWith("/")) {
                boolean found = false;
                for (String p : trackedSet) {
                    if (p.startsWith(rel)) {
                        found = true;
                        break;
                    }
                }
                if (!found) {
                    errors.add(target + " → 目录下没有已跟踪 md");
                }
            } else if (!trackedSet.contains(rel)) {
                errors.add(target + " → " + rel + " 不是已跟踪 md");
            }
        }
        return errors;
    }

    private static String resolveLink(Path docs, String target) {
        try {
            Path p = docs.resolve(target).normalize();
            return root.relativize(p).toString().replace('\\', '/');
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static List<String> checkHeaderCounts(String generated, Sessions sessions) {
        List<String> errors = new ArrayList<>();
        int total = tracked.size();
        int archive = countPrefix("docs/archive/");
        int active = total - archive;
        int rootCount = 0;
        int docsTop = 0;
        int design = 0;
        int sessionCount = 0;
        int upstream = 0;
        int templates = 0;
        int plans = 0;
        int build = 0;
        int tools = 0;
        for (String p : tracked) {
            if (!p.contains("/")) {
                rootCount++;
            } else if (p.startsWith("docs/") && p.substring(5).indexOf('/') < 0) {
                docsTop++;
            } else if (p.startsWith("docs/design/")) {
                design++;
            } else if (p.startsWith("docs/sessions/")) {
                sessionCount++;
            } else if (p.startsWith("docs/upstream/")) {
                upstream++;
            } else if (p.startsWith("docs/_templates/")) {
                templates++;
            } else if (p.startsWith("plans/")) {
                plans++;
            } else if (p.startsWith("build/")) {
                build++;
            } else if (p.startsWith("tools/")) {
                tools++;
            }
        }

        Matcher m1 = Pattern.compile("^> 本项目有 (\\d+) 个已跟踪 md：(\\d+) 份在 docs/archive/，(\\d+) 份在活跃目录。$",
                Pattern.MULTILINE).matcher(generated);
        if (!m1.find()) {
            errors.add("找不到头部总数行");
        } else if (Integer.parseInt(m1.group(1)) != total
                || Integer.parseInt(m1.group(2)) != archive
                || Integer.parseInt(m1.group(3)) != active) {
            errors.add("总数行不一致：文本=" + m1.group(1) + "/" + m1.group(2) + "/" + m1.group(3)
                    + " 实测=" + total + "/" + archive + "/" + active);
        }

        Matcher m2 = Pattern.compile("^> 分布：根 (\\d+) \\+ docs 顶层 (\\d+) \\+ design (\\d+) \\+ sessions (\\d+) "
                        + "\\+ upstream (\\d+) \\+ _templates (\\d+) \\+ plans (\\d+) \\+ build (\\d+) "
                        + "\\+ tools (\\d+) = (\\d+)。$", Pattern.MULTILINE).matcher(generated);
        int[] expected = {rootCount, docsTop, design, sessionCount, upstream, templates, plans, build, tools, active};
        if (!m2.find()) {
            errors.add("找不到分布行");
        } else {
            for (int i = 0; i < expected.length; i++) {
                if (Integer.parseInt(m2.group(i + 1)) != expected[i]) {
                    errors.add("分布第 " + (i + 1) + " 项不一致：文本=" + m2.group(i + 1)
                            + " 实测=" + expected[i]);
                }
            }
        }

        Matcher m3 = Pattern.compile("^> 会话：(\\d+) 个目录 / (\\d+) 份 md（直接位于会话目录的 (\\d+) 份，"
                + "嵌套 evidence (\\d+) 份）。$", Pattern.MULTILINE).matcher(generated);
        if (!m3.find()) {
            errors.add("找不到会话计数行");
        } else if (Integer.parseInt(m3.group(1)) != sessions.dirs.size()
                || Integer.parseInt(m3.group(2)) != sessions.totalMd
                || Integer.parseInt(m3.group(3)) != sessions.directMd
                || Integer.parseInt(m3.group(4)) != sessions.nestedMd) {
            errors.add("会话计数不一致：文本=" + m3.group(1) + "/" + m3.group(2) + "/"
                    + m3.group(3) + "/" + m3.group(4) + " 实测=" + sessions.dirs.size() + "/"
                    + sessions.totalMd + "/" + sessions.directMd + "/" + sessions.nestedMd);
        }
        return errors;
    }

    private static List<String> diff(String expected, String actual) {
        List<String> out = new ArrayList<>();
        if (actual == null) {
            return out;
        }
        String[] e = expected.split("\n", -1);
        String[] a = actual.split("\n", -1);
        int max = Math.max(e.length, a.length);
        for (int i = 0; i < max; i++) {
            String el = i < e.length ? e[i] : "<缺行>";
            String al = i < a.length ? a[i] : "<缺行>";
            if (!Objects.equals(el, al)) {
                out.add("行 " + (i + 1) + "：期望=" + brief(el) + " 实际=" + brief(al));
            }
        }
        return out;
    }

    private static String brief(String s) {
        String t = s.length() > 100 ? s.substring(0, 100) + "…" : s;
        return "「" + t + "」";
    }

    private static boolean readable(Path f) {
        return Files.isRegularFile(f) && Files.isReadable(f);
    }

    private static String missingSidecars(Path... files) {
        List<String> out = new ArrayList<>();
        Path base = root == null ? null : root.resolve("docs/_meta");
        for (Path f : files) {
            if (!readable(f)) {
                out.add(base == null ? f.toString() : base.relativize(f).toString());
            }
        }
        return String.join(", ", out) + " 缺失或不可读";
    }

    private static String stripBom(String s) {
        return s.startsWith("\uFEFF") ? s.substring(1) : s;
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

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static boolean isDate(String s) {
        if (blank(s)) {
            return false;
        }
        try {
            LocalDate.parse(s);
            return true;
        } catch (DateTimeParseException e) {
            return false;
        }
    }

    private static String join(List<String> items) {
        return String.join("; ", items);
    }

    private static int countLines(String content) {
        int n = 0;
        for (int i = 0; i < content.length(); i++) {
            if (content.charAt(i) == '\n') {
                n++;
            }
        }
        return n;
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

    private static void finish(String mode, String generated) {
        for (String w : warnings) {
            System.out.println("  WARN  " + w);
        }
        if (WRITE.equals(mode) && fail == 0 && generated != null) {
            Path index = root.resolve("docs/INDEX.md");
            try {
                Files.writeString(index, generated, StandardCharsets.UTF_8);
                System.out.println("[index] 已写入 " + index + "（" + countLines(generated) + " 行）");
            } catch (IOException e) {
                fail++;
                System.out.println("  FAIL  P-W 写入 docs/INDEX.md 失败  [" + e.getMessage() + "]");
            }
        }
        System.out.printf("=== V-DOC-INDEX 结果：PASS %d，FAIL %d ===%n", pass, fail);
        if (fail > 0) {
            System.out.println("V-DOC-INDEX RESULT: FAILED");
            System.exit(1);
        }
        System.out.println("V-DOC-INDEX RESULT: ALL PASS");
        System.exit(0);
    }

    private VDocIndex() {
    }
}
