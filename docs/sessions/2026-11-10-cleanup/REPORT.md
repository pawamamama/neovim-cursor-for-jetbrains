# REPORT · 2026-11-10 · 收编 D2c + 文档状态源统一 + 工作区清单

> 执行会话产出。依据：`docs/sessions/2026-11-10-cleanup/PROMPT.md`（下称 PROMPT）。
> 角色边界：本轮**零行为改动**，不选形状方案、不修 recovery/focus、不打包、不装 jar、不 push、不删 worktree、不移动文档。
> 模板：`docs/SESSION-PROTOCOL.md` §四。

---

## 1. 结论

| # | 目标 | 结果 |
|---|---|---|
| **T1** | D2c 的 7 个提交收进 `main`，不产生 merge 提交 | ✅ 达成。分支 rebase 到 main 后 `--ff-only`，`main...fix/cross-shape-diag = 0 0`，`git log --merges` 无本轮提交 |
| **T2** | 三处被守状态块写实测真值、互相一致，`VDocCheck` D-1 回绿；两处没人守的改为指向 §二 | ✅ 达成。D-1 从 `CLAUDE.md=null` 变 `0.9.153 / 0.9.153 / 0.9.153`；`VDocCheck` 4/4 PASS |
| **T3** | `docs/INDEX.md` 补全会话索引、修正计数、写明量法 | ✅ 达成。19 个会话目录逐行登记（含完整性标记与结论；另 1 行留作已删空目录的墓碑），页首计数改为实测值并附量法命令 |
| **T4** | 四份清单（空目录 / 会话完整性 / 归档候选 / worktree），除一个空目录外只列不删 | ✅ 达成。空目录已删（证据见 §4.8）；其余三份清单见 §4，**一个都没动** |

**一句话**：main 现在同时含 D1 / D2a / D2c 全部证据与 REPORT，三份被守文档的版本号与探针数互相对齐且等于磁盘实测，`VDocCheck` 四条全绿；四份清单已出，等用户逐条裁决。

---

## 2. 根因：状态文档为什么会漂到这个程度

**① `11410ca` 重写 `CLAUDE.md` §二时丢掉了版本行的 `v` 前缀。**

`VDocCheck` D-1 的正则是 `^版本\s+v(\d+\.\d+\.\d+)`（`tools/settings-probe/VDocCheck.java:77`），
**要求字面量 `v`**。提交 `11410ca` 把 `版本  v0.9.138` 改成了 `版本  0.9.151-dlag2`，
于是 `vClaude = null`，D-1 从那一刻起就是红的 —— 而 `11410ca` 之后**没人在 main 上跑过门禁**
（`build/d1-d2a-gate.log` 的时间戳停在 2026-11-09 11:57，早于该提交）。

本轮基线门禁坐实了这条预测（§4.1）：

```
FAIL  D-1 三处状态块的版本号必须一致  [CLAUDE.md=null / START-HERE.md=0.9.138 / NEXT-STEPS.md=0.9.138]
```

**为什么同一个契约破了两次**：`9f6caed` 的提交标题就叫「清理过期注释并修复 VDocCheck 契约」，
2026-11-04 与 2026-11-09 两次都是「重写状态块时顺手改了行格式」，两次都没被当场发现。
根因不是「有人写错了」，而是**契约只存在于探针源码里，写文档的人看不到**。
所以本轮在 `CLAUDE.md` §二 那三行上方钉了一段注释（指向 `VDocCheck.java:76-110`），
把格式要求写在被改的地方，而不是只留在探针里。

**② `CURRENT-STATE` 与 `INDEX` 两份没人守，所以漂了 3 个大版本。**

| 文档 | 当时写的 | 实际 | 谁守 |
|---|---|---|---|
| `docs/CURRENT-STATE-2026-11-04.md` | `0.9.138-a1`，且 `CLAUDE.md` 还让人「先读它」 | 已装 `0.9.153-xshape` | 没人守 |
| `docs/INDEX.md` | 「191 个 md」「`docs/sessions/` 1」 | 220 个 md / 29 份会话 md | 没人守 |

这两份的共同点是：**它们是「总结别处」的文档，而没有任何断言检查它们是否还成立**。
`CLAUDE.md` §二 / `START-HERE.md` / `NEXT-STEPS.md` 的重复是**被机器守着的重复**（D-1/D-2 一漂就红），
所以本轮的处理原则是：**保留被守的三处，消灭没人守的重复**（改成指向 §二）。
这也解释了为什么「删掉重复」在这里不能一刀切 —— 删掉被守的那三行会直接把门禁弄红（PROMPT §0.2）。

---

## 3. 改动清单

| 文件 | 改了什么 | 为什么 |
|---|---|---|
| `CLAUDE.md` | ① §二 版本行 `0.9.151-dlag2` → `v0.9.153`（补回 `v`，满足 D-1）；② 三行上方加契约注释（D-1/D-2/D-3 + 对应行号 + 「已破两次」）；③ 「本轮 D2c 将装」→ 完成态；④ 工作区行改为 2026-11-10 实测；⑤ D0 / 探针行加 `@verified`；⑥ 「现状摘要 → CURRENT-STATE」改为「就是本块」；⑦ 文档入口表「现状 → CURRENT-STATE」改为「本文件 §二」 | D-1 回绿；消灭指向过期文档的入口 |
| `START-HERE.md` | ① 版本行 → `v0.9.153`；② 自我定位从「本项目唯一的状态入口」→「导航页，状态真值看 `CLAUDE.md` §二」；③ 门禁基线段删掉 2026-10-28 的旧数字，改为「以最近一次门禁为准」 | D-1 回绿；消除与 `CLAUDE.md` §二「用这组数字判断一切」的矛盾 |
| `docs/NEXT-STEPS.md` | ① 页首状态行 → 已装 0.9.153-xshape + 指向 §二；② §一 表格从 10 行压到 3 行：保留 D-1/D-2 契约行，**删掉** `dist jar` / `生产代码行数` / `探针代码行数` 等没人守的行，改为一句「其余项见 `CLAUDE.md` §二」；③ 过期行「探针基线 121 个」**删行并指向** | 见 §3.1 |
| `docs/CURRENT-STATE-2026-11-04.md` | 页首加 `@stale 2026-11-10` 横幅（3 行），**正文一字未动** | 保留历史快照，明确它不是现状；不删不移（PROMPT §5.3.4） |
| `docs/INDEX.md` | ① 页首计数 191/65 → 220/94 并写进量法命令与三个坑；② 必读表 `CURRENT-STATE` 行改标 `@stale`；③ `START-HERE` / `NEXT-STEPS` 行数更新并改定位描述；④ 新增「会话记录」一节（20 个目录、倒序、完整性标记、一句话结论、登记规则、计数口径） | T3 |
| `docs/sessions/2026-11-10-cleanup/REPORT.md` | 新建（本文件） | 本轮报告 |
| （删除）`docs/sessions/2026-11-05-cross-line-density/` | `rmdir` 空目录 | 唯一授权删除项，证据见 §4.8 |

### 3.1 `NEXT-STEPS.md` 过期行：选了「删行并指向」

PROMPT §5.3.3 给了两个选项。本轮选**删行并指向 `CLAUDE.md` §二**，理由：

1. 那一行写的是「**121 个**注册探针 ALL PASS」，实测是 **122** —— 它已经错过一次，且**没有任何探针检查它**。
2. 本轮根因（§2 第 ② 条）就是「没人守的重复必然漂」。把它改成「122」只是把下一次漂移的起点往后挪，
   下一个会话照样会手抄。
3. `CLAUDE.md` §二 的探针行**被 D-2 守着**（数量必须等于磁盘实测），指向它等于把这条数字接进门禁。

同理，`dist 最新 jar`（停在 0.9.138-a1）、`生产代码 21,412 行 / 37 文件`（实测 38 文件）、
`探针代码 34,669 行 / 133 文件`（实测 138 文件）三行一并删除 —— 它们全部过期，且全部没人守。

---

## 4. 证据

### 4.1 基线门禁（合并前，`build/cleanup-gate-before.log`）

```
VDocCheck  exit=1  PASS=3  FAIL=1
    FAIL  D-1 三处状态块的版本号必须一致  [CLAUDE.md=null / START-HERE.md=0.9.138 / NEXT-STEPS.md=0.9.138]
V-PROBES RESULT: FAILED（1 个探针未通过）
GATE_EXIT=1
D0_EXIT=0
```

> 「1 个探针未通过」指的就是 `VDocCheck`；`VRegr2` 的 R-5/R-6 两条红是 informational，不计入失败门。
> 预测（PROMPT §0.3）**成立**。

### 4.2 rebase 前后 hash

rebase 前（旧，`fix/cross-shape-diag`）：

```
1cbc5e3 docs: 记录用户补充观察——飞出去斜拉=标准形状，切窗口卡顿=recovery
431ca86 docs: 修正 0.10 复测数字为 68 jump / 272 行
fcca625 docs: 补录 09:53 的 0.10 复测数据（21 jump 全标准形状）
1769337 docs: 记录用户反馈——0.35s 测试未复现断带，明天用 0.10 再测
0234342 docs: D2c 跨行形状取证 REPORT（X-1~X-6 + 三个方案）
12f1360 feat(diag): 增加 [xshape] 跨行四角时长取证（不改判据）
1cf4ba3 fix(cadence): MAX_DT 恢复 1/60（用户 2026-11-09 授权）+ VCadence E-8 反向
```

rebase 后（新）：

```
bcad090 docs: 记录用户补充观察——飞出去斜拉=标准形状，切窗口卡顿=recovery
0319da6 docs: 修正 0.10 复测数字为 68 jump / 272 行
45d612b docs: 补录 09:53 的 0.10 复测数据（21 jump 全标准形状）
88ea8f0 docs: 记录用户反馈——0.35s 测试未复现断带，明天用 0.10 再测
c8e6e44 docs: D2c 跨行形状取证 REPORT（X-1~X-6 + 三个方案）
4855ce3 feat(diag): 增加 [xshape] 跨行四角时长取证（不改判据）
59a3d61 fix(cadence): MAX_DT 恢复 1/60（用户 2026-11-09 授权）+ VCadence E-8 反向
```

rebase 输出：`Successfully rebased and updated refs/heads/fix/cross-shape-diag.`（`REBASE_EXIT=0`，零冲突）。
**注意：hash 全部改写，所以三份被守文档里一个 hash 都没写（D-3 要求）。**

### 4.3 收编结果

```
$ git rev-list --left-right --count main...fix/cross-shape-diag
0	0

$ git merge --ff-only fix/cross-shape-diag
Updating 6fdd7a7..bcad090
Fast-forward
 CLAUDE.md | 2 +-  START-HERE.md | 2 +-  docs/NEXT-STEPS.md | 2 +-
 docs/sessions/2026-11-09-cross-shape-arch/REPORT.md | 353 +++++
 src/.../core/TrailCorner.java | 34 ++
 src/.../ui/CaretAnimator.java | 33 +-
 src/.../ui/CursorDiag.java | 24 ++
 tools/settings-probe/VCadence.java | 53 ++--
 8 files changed, 461 insertions(+), 42 deletions(-)
MERGE_EXIT=0

$ git ls-files docs/sessions/2026-11-09-cross-shape-arch/
docs/sessions/2026-11-09-cross-shape-arch/PROMPT.md
docs/sessions/2026-11-09-cross-shape-arch/REPORT.md
```

**无 merge 提交**（`git log --merges --oneline -3` 只输出历史上的 `4bbbcfc merge: runtimeSwitch 重构`，
本轮无新增）：

```
4bbbcfc merge: runtimeSwitch 重构（字符串数组 -> 字段标志）
```

`<M>`（ff 完成时的 main）= `bcad090`。

### 4.4 文档改完的门禁（`build/cleanup-gate-docs.log`）

```
VDocCheck                0    4    0 === V-DOC 结果：PASS 4，FAIL 0 === | V-DOC RESULT: ALL PASS
V-PROBES RESULT: ALL PASS
GATE_EXIT=0
D0_EXIT=0
```

`VDocCheck` 四条原文（门禁保存的 `build/v2-probe/VDocCheck.txt`）：

```
  PASS  D-0 三份状态文档必须都存在  [D:\deepseekwork\neovim-cursor-pr]
  PASS  D-1 三处状态块的版本号必须一致  [CLAUDE.md=0.9.153 / START-HERE.md=0.9.153 / NEXT-STEPS.md=0.9.153]
  PASS  D-2 三处声明的 V*.java 数量必须一致，且等于磁盘实测  [实测=123 / CLAUDE.md=123 / START-HERE.md=123 / NEXT-STEPS.md=123]
  PASS  D-3 三份状态文档不得写死 7~40 位十六进制串（历史证据白名单除外）  [无]
```

### 4.5 探针计数两种口径

```
V*.java  = 123
*.java   = 138
src java = 38
注册探针（$mains 去重）= 122
门禁日志里实际跑过的探针行数（grep -cE '^  V[A-Za-z0-9_]+ +exit='）= 122
```

两种口径**一致（122 = 122）**，没有「登记了但没跑」的探针。

### 4.6 §7.6 六条契约行自查

```
--- D-1 ---
版本         v0.9.153
版本：v0.9.153
| 版本 | **v0.9.153
--- D-2 ---
探针         123 个 V*
（123 个 V*.java）
| 探针文件 | **123 个
```

六条全部有输出，D-1 三处同为 `0.9.153`，D-2 三处同为 `123`，与 §4.5 实测一致。

### 4.7 已装版本

```
$ unzip -p "$APPDATA/.../jetbrains-neovide-cursor-0.9.8.jar" META-INF/plugin.xml | grep -o "<version>[^<]*"
<version>0.9.153-xshape
```

### 4.8 空目录证据（删除前）

```
$ git ls-files docs/sessions/2026-11-05-cross-line-density | wc -l
0
$ ls -a docs/sessions/2026-11-05-cross-line-density
.
..
```

删除后：`ls -d docs/sessions/*/ | wc -l` 从 20 变 19，目录已不存在。`git status` 无任何删除记录（它本来就没被跟踪）。

### 4.9 AC-17：本轮零行为改动

```
$ git diff bcad090..HEAD --stat -- src tools
（空）
DIFF_EXIT=0
```

`bcad090` 是 ff 完成时的 main。`src` / `tools` 在这之后**一行都没动** —— 本轮所有改动都在 §4 白名单的文档里。

### 4.10 会话完整性清单（合并后实测）

| 目录 | PROMPT | REPORT | 文件数 | 判断 |
|---|---|---|---|---|
| `2026-11-05-cross-shape-experiment` | ✅ | ✅ | 2 | 齐全 |
| `2026-11-05-doc-handoff` | — | — | 1 | 只有 `HANDOFF-TO-DECISION.md`，**无 PROMPT/REPORT**（正常：它是交接件不是一轮施工） |
| `2026-11-06-a-like-hard-snap` | ✅ | ✅ | 2 | 齐全 |
| `2026-11-06-a1-visual-line` | — | ✅ | 7 | 仅 REPORT（含 `evidence/`） |
| `2026-11-06-multicursor-branch-diag` | ✅ | ✅ | 13 | 齐全（另有 `A1-BASIC-PLAN.md` + `evidence/`） |
| `2026-11-06-release-0.9.138` | ✅ | ✅ | 4 | 齐全（另有 `RELEASE-NOTES.md` + `evidence/`） |
| `2026-11-07-a-like-vs-parity` | — | ✅ | 1 | 仅 REPORT |
| `2026-11-07-cadence-ca` | — | ✅ | 1 | 仅 REPORT |
| `2026-11-07-cadence` | — | ✅ | 1 | 仅 REPORT |
| `2026-11-08-c2-leading-snap` | — | ✅ | 1 | 仅 REPORT |
| `2026-11-08-fixed-dt` | — | ✅ | 1 | 仅 REPORT |
| `2026-11-08-focus-snap-consume` | — | ✅ | 1 | 仅 REPORT |
| `2026-11-08-focus-snap` | — | ✅ | 1 | 仅 REPORT |
| `2026-11-08-leading-snap` | — | ✅ | 1 | 仅 REPORT |
| `2026-11-08-revert-fixed-step` | — | ✅ | 1 | 仅 REPORT |
| `2026-11-09-breakband-maxdt` | ✅ | — | 1 | 仅 PROMPT，**正常**（顶部已标「已作废：测试设计有误」） |
| `2026-11-09-cross-shape-arch` | ✅ | ✅ | 2 | 齐全（本轮合并后首次进 main） |
| `2026-11-09-delete-lag` | ✅ | ✅ | 2 | 齐全 |
| `2026-11-10-cleanup` | ✅ | ✅ | 2 | 齐全（本轮） |
| ~~`2026-11-05-cross-line-density`~~ | — | — | 0 | **空目录，已删**（§4.8） |

**没有为「补齐」补写任何 PROMPT 或 REPORT**（PROMPT §5.5.2 明令禁止）。

### 4.11 旧会话归档候选清单（**只列，一个都没动**）

引用数 = `grep -rn "<目录名>" CLAUDE.md START-HERE.md docs/*.md plans/*.md`，**已排除 `docs/INDEX.md`
与本轮新建的会话索引行**（否则每个目录都会因索引而「被引用」，数字失去意义）。

| 目录 | 日期 | 一句话结论 | 是否被引用 | 建议 |
|---|---|---|---|---|
| `2026-11-05-cross-shape-experiment` | 11-05 | 交付默认关的设备级跨行形状实验开关（独立四档公式，不读 `trailSize`） | 0 | **可归档**（结论已被 11-06 A-like / 11-09 D2c 取代） |
| `2026-11-05-doc-handoff` | 11-05 | 双会话流程落地记录 + 当时 6 个文档提交；无 PROMPT/REPORT | 0 | **可归档**（历史交接件，`SESSION-PROTOCOL.md` 已承接流程） |
| `2026-11-06-a-like-hard-snap` | 11-06 | 实验开启后改走 A-like（前缘正 20ms 走弹簧） | 0 | **保留**（A-like 仍是现行实验路径，`PROJECT-DECISIONS.md` P16 仍指向该方向） |
| `2026-11-06-a1-visual-line` | 11-06 | A1 视觉行分支统一（同视觉行 SHORT / 换行 CROSS） | 0 | **保留**（A1 是现行行为，0.9.138 起一直生效） |
| `2026-11-06-multicursor-branch-diag` | 11-06 | 320 条实机日志证明多光标 93/100 条 CROSS 是像素误判 | 0 | **保留**（A1 的取证来源，A1 仍生效） |
| `2026-11-06-release-0.9.138` | 11-06 | 0.9.138-a1 发布完成（README 重写 + tag + Release） | 0 | **保留**（发版记录，`RELEASE-SAFETY.md` 的实例） |
| `2026-11-07-a-like-vs-parity` | 11-07 | 实验路径与 VS Code 1.0.1 两处语义差异已对齐 | 0 | **保留**（A-like 现行） |
| `2026-11-07-cadence` | 11-07 | 方向 B：`MAX_DT` 50ms → 1/60 | 0 | **保留**（`MAX_DT=1/60` 现行，D2c 刚恢复的就是它） |
| `2026-11-07-cadence-ca` | 11-07 | A0+A1 诊断字段与精确等待；C2 暂停 | 0 | **保留**（A1 精确等待仍在用，P13 明确保留） |
| `2026-11-08-leading-snap` | 11-08 | `leadingSnap` 接线（前缘 0ms） | 0 | **保留**（`leadingSnap` 现行，2026-11-08 已重新接线） |
| `2026-11-08-c2-leading-snap` | 11-08 | 短跳前缘锁定改由 `leadingSnap` 控制 | 0 | **保留**（同上，是现行接线的直接依据） |
| `2026-11-08-fixed-dt` | 11-08 | 固定步长 1/120s | 0 | **可归档**（结论已被 11-08-revert 推翻） |
| `2026-11-08-focus-snap` | 11-08 | 焦点回来首次目标变化直接吸附（0.9.146） | 0 | **保留**（现行行为，现象 B 正指向它） |
| `2026-11-08-focus-snap-consume` | 11-08 | 归位机会消费时机 / 活跃档唤醒 / 预览 resync（0.9.147） | 0 | **保留**（同上） |
| `2026-11-08-revert-fixed-step` | 11-08 | 撤回固定步长，恢复 `min(rawDt, MAX_DT=50ms)` | 0 | **保留**（现行步长口径，D2c 改为 1/60 是在此基础上） |
| `2026-11-09-breakband-maxdt` | 11-09 | D2b **已作废**（测试设计有误） | 0 | **可归档**（作废，`cross-shape-arch` §0 已说明为何作废） |
| `2026-11-09-delete-lag` | 11-09 | D2a：`vp`/`px` 当帧更新，「平台旧像素」假设被推翻 | **3**（`PROJECT-DECISIONS.md` P14/P16 等） | **保留**（活跃文档直接引用） |
| `2026-11-09-cross-shape-arch` | 11-09 | D2c：`0.10` 下 68/68 标准 A-like，给出三个方案 | **2**（`PROJECT-DECISIONS.md` P16） | **保留**（下一轮形状决策的直接依据） |
| `2026-11-10-cleanup` | 11-10 | 本轮 | 1（`CLAUDE.md` §二 工作区行） | **保留**（本轮，且被 §二 引用） |

**候选小结**：可归档 4 个（`cross-shape-experiment`、`doc-handoff`、`fixed-dt`、`breakband-maxdt`），
其余 15 个建议保留。**本轮一个都没移动**，等用户逐条确认后另开一轮。

### 4.12 worktree 清单（**8 个，一个都没删**）

| 路径 | 分支 / HEAD | `main...<HEAD>` | 领先 main 的提交 | 建议 |
|---|---|---|---|---|
| `D:/deepseekwork/neovim-cursor-pr` | `main` @ `bcad090` | — | — | 主工作区 |
| `D:/deepseekwork/_wt_base` | detached `e3f61e6` | `309 0` | 无 | **可删（0 独有提交）** |
| `D:/deepseekwork/nc-upstream-pr` | `fix/wakeup-reset-lastnanos` @ `b92d6e7` | `372 2` | `fix(scheduling): reset lastNanos on wake-up to avoid a full-MAX_DT first frame`、`feat: 弹簧拖尾对齐 VS Code 原版 + 多光标拖尾（v0.5.0）` | **保留（有 2 个未并回提交）** |
| `.claude/worktrees/a-like-parity-1eb6f8` | detached `ec83390` | `28 0` | 无 | **可删（0 独有提交）** |
| `.claude/worktrees/a-like-visible-7dae07` | detached `ec83390` | `28 0` | 无 | **可删（0 独有提交）** |
| `.claude/worktrees/cross-shape-diag` | `fix/cross-shape-diag` @ `bcad090` | `0 0` | 无 | **保留**（本轮 rebase 现场，便于复核；也是该分支唯一 checkout） |
| `.claude/worktrees/delete-lag-diag` | `fix/delete-lag-diag` @ `cf29be5` | `9 0` | 无 | **可删（0 独有提交）** |
| `.claude/worktrees/framepace-p0p1-e83172` | detached `3ea2e90` | `14 1` | `feat(settings): targetFps 新增 120 档（240Hz 2:1）` | **保留（P15 暂挂：120fps 线不装不测不删）** |

> 与 PROMPT §5.5.4 的预扫数字不同（如 `_wt_base` 预扫记 301/0、实测 309/0），
> 因为 main 在这期间前进了 8 个提交 —— 左边那个数是「main 有而 HEAD 没有的提交数」，会随 main 增长。
> **右边那个数（独有提交）才是判据。**

### 4.13 `fork/main` 的 2 个远程提交（只记录，未处理）

```
$ git rev-list --left-right --count fork/main...main
2	29

$ git log --oneline main..fork/main
56d39a5 docs: 记录 README 上游关系返工
84dffaf docs: README 补充与上游的关系
```

远程有 2 个本地没有的提交（都是 README 文档），本地有 29 个未 push。
**处理方式需用户决定**：并回需要 merge 或 rebase，会改写本地 main 历史，超出「文档整理」授权，且本轮禁止 push。

---

### 4.14 收尾门禁（`build/cleanup-gate-after.log`）

第三次全量门禁（在 `INDEX.md` 断链修复与 REPORT 落盘之后、提交之前跑）：

```
VDocCheck                0    4    0 === V-DOC 结果：PASS 4，FAIL 0 === | V-DOC RESULT: ALL PASS
V-PROBES RESULT: ALL PASS
GATE_EXIT=0
D0_EXIT=0
门禁日志里实际跑过的探针行数 = 122
```

`VDocCheck` 四条明细（同 §4.4）：

```
  PASS  D-0 三份状态文档必须都存在  [D:\deepseekwork\neovim-cursor-pr]
  PASS  D-1 三处状态块的版本号必须一致  [CLAUDE.md=0.9.153 / START-HERE.md=0.9.153 / NEXT-STEPS.md=0.9.153]
  PASS  D-2 三处声明的 V*.java 数量必须一致，且等于磁盘实测  [实测=123 / CLAUDE.md=123 / START-HERE.md=123 / NEXT-STEPS.md=123]
  PASS  D-3 三份状态文档不得写死 7~40 位十六进制串（历史证据白名单除外）  [无]
```

三次门禁汇总：

| 次序 | 日志 | 结果 |
|---|---|---|
| 合并前基线 | `build/cleanup-gate-before.log` | `FAILED（1 个探针未通过）` / `GATE_EXIT=1` / `D0_EXIT=0`（唯一红 = D-1） |
| 文档改完 | `build/cleanup-gate-docs.log` | `ALL PASS` / `GATE_EXIT=0` / `D0_EXIT=0` |
| 收尾 | `build/cleanup-gate-after.log` | `ALL PASS` / `GATE_EXIT=0` / `D0_EXIT=0` |

### 4.15 附加修复：INDEX 断链

删掉空目录后，`docs/INDEX.md` 里指向它的那一行成了断链。按 `INDEX.md` 自己的维护规则
（「移动后跑一次断链检查」）改成纯文本记录、去掉链接。复验：

```
$ grep -oE '\(sessions/[^)]+\)' docs/INDEX.md | tr -d '()' | while read p; do [ -e "docs/$p" ] || echo "BROKEN: docs/$p"; done
（无输出）
```

同时把该节计数从「20 个目录」改为实测「19 个目录」。

---

## 5. 未验证 / 遗留

1. **`fork/main` 的 2 个 README 提交未并回 —— 需要用户决定**（§4.13）。选项：① 保持现状，本地继续领先；
   ② `git merge fork/main`（会产生一个 merge 提交，与 P19「并回不产生 merge」的偏好冲突）；
   ③ `git rebase` 到远程（会改写 29 个本地提交的 hash）。
   **本轮不动，等用户拍板。**
2. **旧会话归档清单待用户逐条确认后才能移动**（§4.11）。可归档候选 4 个，其余 15 个建议保留。
3. **worktree 删除清单待用户逐条确认**（§4.12）。可删 4 个（0 独有提交），保留 4 个（有未并回提交 / P15 暂挂 / rebase 现场）。
4. **现象 A（断带 /「飞出去斜拉」）与现象 B（切窗口后 Enter 卡顿）本轮均未修。**
   下一轮要带给用户的问题：**形状方案需要用户给参考形状** ——
   D2c REPORT §4.5 的「方案二 / 方案三」都要参考形状才能定，方案一与「前置 D」只治罕见异常
   （`0.10` 下 68/68 全是标准形状，不是异常触发的）。**这是产品决策，执行会话不替用户选。**
5. **本轮没有做实机验收**（零行为改动，无需装 jar；已装 `0.9.153-xshape` 与合并后 main 源码一致）。
6. **`docs/WORKFLOW.md:4` 与 `:15`、`README.md:277`、`README.zh-CN.md:239`、`docs/BUG-LOG.md:1605`
   仍把 `docs/CURRENT-STATE-2026-11-04.md` 当现状入口** —— 它们在 PROMPT §4 的禁区
   （`其余 docs/**` / `README*`）里，本轮无权改。**建议下一轮把它们一起改成指向 `CLAUDE.md` §二**，
   否则「唯一状态源」在读者路径上仍有一条岔路。
7. **教训（PROMPT §0.3 要求写进 §5）**：同一个 `VDocCheck` 契约在 2026-11-04（`9f6caed`）
   与 2026-11-09（`11410ca`）破了两次，**两次都是重写状态块时顺手改了行格式**。
   本轮的对策是「把契约写在被改的那三行上方」，但这是**注释，不是探针** ——
   真正的防线仍是门禁。**任何提交改 `CLAUDE.md` §二 / `START-HERE.md` 页首 / `NEXT-STEPS.md` §一，
   提交前必须跑一次全量门禁**，不能只跑 `git diff`。
8. **`git tag` 仍停在 `v0.9.127`**（`0.9.128` 起未打，已装到 `0.9.153`）。补 tag 需要逐个确认
   版本对应 commit，是独立工作，本轮未做。

---

## 6. 阻塞与偏离

1. **`docs/sessions/2026-11-10-cleanup/PROMPT.md` 是未跟踪文件**。PROMPT §5.1 第 1 条要求「工作区干净，
   不干净就停下报告」。判断：它是**本轮的输入文件**（决策会话产出、尚未提交），不是遗留脏改动，
   也不在 D2c 任何路径上，不会与 rebase/ff 冲突。**没有 reset / checkout / clean**，本轮两个提交
   把它连同 REPORT 一起入库。
2. **`docs/NEXT-STEPS.md` 页首第 3 行也写着 `0.9.138-a1`**（PROMPT §5.3.3 只点了 §一 表格）。
   它不属于 D-1/D-2 契约行，但同属「过期且没人守」，一并改为指向 §二。
3. **`START-HERE.md` 门禁基线段（原 39-42 行）** 也有一份 2026-10-28 的旧结论。PROMPT §5.3.3 说
   「其他重复声明的状态要改成一句指向」，本轮照做。
4. **`docs/INDEX.md` 的「必读表」行数**（`START-HERE` 228→230、`NEXT-STEPS` 357→355、
   `CURRENT-STATE` 146→154）是本轮实测后更新的；PROMPT 只要求改计数与会话索引，
   但行数属于同表同一行，顺手改对不扩大范围。
5. 其余无偏离。

---

## 7. 验收记录（AC-1 ~ AC-17，留空给用户填）

| 编号 | 标准 | 结果 | 用户裁决 |
|---|---|---|---|
| AC-1 | `main` 含 D2c 全部 7 个提交（`0 0`） | ✅ §4.3 | |
| AC-2 | 本轮没有产生 merge 提交 | ✅ §4.3 | |
| AC-3 | D2c REPORT 在 main 上（PROMPT + REPORT 两行） | ✅ §4.3 | |
| AC-4 | `VDocCheck` 四条全绿（含 D-1） | ✅ §4.4 | |
| AC-5 | 三处版本号一致且等于 `v0.9.153` | ✅ §4.6 | |
| AC-6 | 三处探针数一致且等于磁盘实测（123） | ✅ §4.5 / §4.6 | |
| AC-7 | `CURRENT-STATE` 已加 `@stale`；`CLAUDE.md` 不再把它当现状入口 | ✅ §3 | |
| AC-8 | `INDEX.md` 列出全部会话目录（含完整性标记），页首计数等于实测且写了量法 | ✅ §3 / §4.10 | |
| AC-9 | 空目录已删，REPORT 贴了「它是空的」的原始输出 | ✅ §4.8 | |
| AC-10 | 会话完整性清单齐全（每个目录一行） | ✅ §4.10 | |
| AC-11 | 归档候选清单齐全（每行有引用数与建议），未移动任何文件 | ✅ §4.11 | |
| AC-12 | worktree 清单齐全（8 行），一个都没删 | ✅ §4.12 | |
| AC-13 | 三次门禁：`ALL PASS` + `GATE_EXIT=0` + `D0_EXIT=0` | ✅ §4.1 / §4.4 / §4.14（合并前那次按预期为红：D-1） | |
| AC-14 | 未改 §4 禁区任何文件 | ✅ §4.9 + 下方清单 | |
| AC-15 | 三份被守文档没有写死 commit hash | ✅ §4.4（D-3 绿） | |
| AC-16 | REPORT §5 记录了 `fork/main` 的 2 个远程提交 | ✅ §4.13 / §5.1 | |
| AC-17 | 零行为改动（`git diff bcad090..HEAD -- src tools` 为空） | ✅ §4.9 | |

### AC-14 补充：本轮改动文件全清单

```
$ git diff 6fdd7a7..HEAD --name-only
CLAUDE.md
START-HERE.md
docs/CURRENT-STATE-2026-11-04.md
docs/INDEX.md
docs/NEXT-STEPS.md
docs/sessions/2026-11-09-cross-shape-arch/REPORT.md        ← D2c 带入
docs/sessions/2026-11-10-cleanup/PROMPT.md                 ← 本轮输入入库
docs/sessions/2026-11-10-cleanup/REPORT.md                 ← 本轮报告
src/.../core/TrailCorner.java                              ← D2c 带入（[xshape] 诊断）
src/.../ui/CaretAnimator.java                              ← D2c 带入
src/.../ui/CursorDiag.java                                 ← D2c 带入
tools/settings-probe/VCadence.java                         ← D2c 带入（E-8 反向）
```

`src/` 与 `tools/` 下的 4 个文件**全部来自 D2c 的 7 个提交**（§4.9 的 `bcad090..HEAD` 为空即证）。
`core/NeovideConfig.java` 不在列表里（D0 零 diff）。

### 4.16 提交后复核（两个提交落地之后）

```
$ git log --oneline -3
b1b438c docs: INDEX 补全会话索引 + 四份清理清单（只列不删）
70bcc09 docs: 统一状态源到 CLAUDE.md §二 并修复 VDocCheck D-1 契约
bcad090 docs: 记录用户补充观察——飞出去斜拉=标准形状，切窗口卡顿=recovery

$ git diff bcad090..HEAD --stat -- src tools
（空）                      ← AC-17 在提交后仍然成立

$ git diff --exit-code -- .../core/NeovideConfig.java ; echo $?
0                           ← D0 零 diff

$ git log --merges --oneline -3
4bbbcfc merge: runtimeSwitch 重构（字符串数组 -> 字段标志）   ← 本轮无新增 merge

$ git status --porcelain
（空）
```

提交后重新核对 `docs/INDEX.md` 页首计数（此时新文件已被 git 跟踪）：

```
total md tracked = 220     sessions md = 29     session dirs = 19
root 6 + docs 顶层 23 + design 8 + sessions 29 + plans 18 + build 9 + tools/mask-analyzer 1 = 94
94 + archive 126 = 220
```

与页首写下的 `220 / 126 / 94` 完全一致。

**未 push**（本轮禁止）。`fork/main...main` 现在是 `2 31`（`2` = 远程 2 个 README 提交本地没有；
`31` = 本地未 push，含 D2c 的 7 个 + 本轮 2 个 + 之前积压的 22 个）。

---

## 8. 第二轮：用户四项追加指令

> 用户在看完 §1~§7 后追加了四条。本节记录执行结果。**这四条没有 PROMPT，按用户口头指令执行**，
> 所以先把「我理解成了什么」写在每节开头，便于用户核对是否理解一致。

### 8.1 ① 并回 `fork/main` 的 2 个远程提交 —— 已完成

**做法**：`git merge --no-edit fork/main`（真实 merge，**不是** cherry-pick）。

**为什么不用 cherry-pick / rebase**：

- 这 2 个提交**已经在远程**。cherry-pick 会在本地造出内容相同但 hash 不同的副本，
  下次 push 就变成 non-fast-forward，必须 `--force`，而远程那 2 个提交可能已被别人看到。
- `rebase` 到 `fork/main` 会改写本地 **31** 个提交的 hash，其中 D2c 那 7 个刚在 §4.2 记录过
  新 hash，再改一次会让 REPORT 里的证据立刻过期。

**合并前预判**：两边改的文件集合**零重叠**（本地自 `6a4fddc` 分叉后没碰过 `README*`）：

```
$ A=$(git diff --name-only $(git merge-base main fork/main) main | sort)
$ B=$(git diff --name-only $(git merge-base main fork/main) fork/main | sort)
$ comm -12 <(echo "$A") <(echo "$B")
（空）
```

**结果**：

```
Merge made by the 'ort' strategy.
 README.md                                          | 26 ++++++++++++++++
 README.zh-CN.md                                    | 19 +++++++++++++++
 docs/sessions/2026-11-06-release-0.9.138/REPORT.md | 35 ++++++++++++++++++++++
 3 files changed, 80 insertions(+)

$ git rev-list --left-right --count fork/main...main
0	33
```

左边从 `2` 变 `0` = **本地不再缺远程任何提交**；右边 `33` 是本地未 push 的数量（本轮禁止 push）。

**门禁**（`build/cleanup-gate-merge.log`）：

```
VDocCheck                0    4    0 === V-DOC 结果：PASS 4，FAIL 0 === | V-DOC RESULT: ALL PASS
V-PROBES RESULT: ALL PASS
GATE_EXIT=0
D0_EXIT=0
```

### 8.2 ② 归档候选摘要 —— 已给出（未移动任何文件）

可归档 **4 个**：

| 目录 | 为什么可以归档 |
|---|---|
| `2026-11-05-cross-shape-experiment` | 第一版跨行形状实验开关；结论已被 11-06 A-like 与 11-09 D2c 完全取代，零引用 |
| `2026-11-05-doc-handoff` | 只有一份交接文档（无 PROMPT/REPORT），流程已沉淀进 `SESSION-PROTOCOL.md`，零引用 |
| `2026-11-08-fixed-dt` | 固定步长 1/120s，**当天就被 `revert-fixed-step` 推翻**，零引用 |
| `2026-11-09-breakband-maxdt` | D2b，PROMPT 顶部自标「已作废：测试设计有误」，零引用 |

其余 **15 个建议保留**：它们记录的行为（A1 视觉行判据、A-like、`MAX_DT=1/60`、`leadingSnap`、
焦点归位）**至今仍在生产代码里生效**；其中 `delete-lag`（3 处）与 `cross-shape-arch`（2 处）
还被 `docs/PROJECT-DECISIONS.md` 直接引用。

**本轮未移动任何目录。** 移动需要你逐条确认后另开一轮。

### 8.3 ③ worktree 清理 —— 已执行，8 → 4

删除前逐个核实（`git log main..<HEAD>` 为空 + `status --porcelain -uall` 为空）：

| 已删 | 原 HEAD | 独有提交 | 备注 |
|---|---|---|---|
| `D:/deepseekwork/_wt_base` | `e3f61e6` (detached) | 0 | 有 1 个未跟踪文件 `t7base.txt`（2026-10-22，24,827 B） |
| `.claude/worktrees/a-like-parity-1eb6f8` | `ec83390` (detached) | 0 | 干净 |
| `.claude/worktrees/a-like-visible-7dae07` | `ec83390` (detached) | 0 | 干净 |
| `.claude/worktrees/delete-lag-diag` | `cf29be5` (`fix/delete-lag-diag`) | 0 | 干净，分支本身保留 |

**`_wt_base` 的未跟踪文件按「只挪不删」先备份再删 worktree**：

```
备份到  D:\claudework\_archive\neovim-cursor-wt-preserve-20261110\
        t7base-from-_wt_base-2026-10-22.txt

$ sha256sum （原件 / 备份）
464d740f287ea36487e02bf925083958eb6446a3a25ac50c8e928155c1f823c0  （两个路径相同）
```

**保留 4 个**（本轮一个都没删）：

| 路径 | 分支 / HEAD | 理由 |
|---|---|---|
| `D:/deepseekwork/neovim-cursor-pr` | `main` | 主工作区 |
| `D:/deepseekwork/nc-upstream-pr` | `fix/wakeup-reset-lastnanos` @ `b92d6e7` | 有 2 个未并回提交 |
| `.claude/worktrees/cross-shape-diag` | `fix/cross-shape-diag` @ `bcad090` | D2c 分支唯一 checkout，本轮 rebase 现场 |
| `.claude/worktrees/framepace-p0p1-e83172` | detached `3ea2e90` | P15 暂挂（120fps 线不装不测不删） |

> 说明：4 个 worktree 的 `git stash list` 都显示 2 条 —— 那是**主仓库共享的 stash 栈**
> （worktree 共用同一个 `.git`），不是各 worktree 自己的内容，删除 worktree 不影响它。

### 8.4 ④ 日志分析：鼠标拖动 vs Enter 的形状差异

#### 8.4.1 先说日志本身的两个问题（**这两个问题必须先解决，否则下一轮还是拿不到证据**）

**问题 1：你说的「33 分之后」这段，日志里没有。**

我按两种理解都查了：

| 理解 | 对应区间 | 日志里有什么 |
|---|---|---|
| 时钟 10:33 之后 | 10:33–11:39 | **零行**。日志末行是 `10:32:23` |
| 启动后第 33 分钟 | 10:25–10:32 | **只有 `[dlag]` 一种行**（28,624 行），`[xshape]` / `[branch]` / `[evt]` 全无 |

日志最后一行是：

```
[diag] 已达诊断输出上限（行 200000 / 字节 16777216），后续所有行不再输出
```

文件 mtime `02:32:23 UTC` = 本地 `10:32:23`，之后一小时没有任何写入，而 IDEA 进程（pid 18428）
仍在运行。**所以不是「没在跑」，是「跑着但不再写日志」。**

**问题 2：`[dlag]` 把诊断预算吃光了 —— 178,089 行里 169,993 行（95.5%）是它。**

- `[dlag]` 在 `refreshTargetInReadAction()` 里**每 tick 一行，无采样门控**（`CaretAnimator.java:2144`）；
- 其他诊断（`[trail]` / `[branch]` / `[frame]`）都是**每 15 帧采样一次**（`SAMPLE_EVERY_FRAMES = 15`）；
- 于是 40 分钟就撞上 `TOTAL_MAX_LINES = 200_000` / `MAX_FILE_BYTES = 16 MiB`
  （`CursorDiag.java:128/131`），**之后所有诊断一起停**。

**这是 D2a 取证留下的副作用**：`[dlag]` 是为「删除时跟不上」那一轮加的逐帧取证，
但它是常驻的，只要开了诊断日志就一直烧预算。

**建议（本轮未改，属于行为改动，要你拍板）**：给 `[dlag]` 加采样或加开关。
在改之前，**下一轮取证请用「只开 5 分钟内、只做单一动作」的方式**，
否则同样的 16 MiB 会在你真正要看的那一段之前耗尽。

#### 8.4.2 关于「字号 20 / 之前 30」

日志里 `lineHeight` 只有三种值，对应关系如下（`[geom]` 行）：

| lineHeight | 出现次数 | 时间范围 | 推测字号 |
|---|---|---|---|
| `55.0` | 4 | 09:52:07–09:52:08（**启动头 1 秒**） | 30 |
| `46.0` | 47 | 09:52:20–09:54:16 | 25 |
| `44.0` | 134 | 09:58:42–10:05:22 | **20** |

**判定依据是比例**：`44 / 55 = 0.80`，与「20 / 30 = 0.667」不符，但与「25 / 30 = 0.833」更接近；
`46 / 55 = 0.836`。所以**「lineHeight 44 = 字号 20」这个对应我无法从日志单独证实**，
它是按你「33 分之后用 20、之前用 30」的口述推的。**这是推测，不是实测。**

但有一件事是实测的：**字号变化发生在 09:58:42，不是 33 分**。你如果在 10:11 之后才改字号，
日志里不会有第二次变化 —— 因为 10:11 之后连 `[geom]` 都没再输出过（见问题 1）。

#### 8.4.3 鼠标拖动那一段的实测形状（10:11:44.393 – 10:11:48.237，4 秒）

这是日志里**唯一**一段密集的 `[xshape]`，特征与你描述吻合：`[evt]` 全是 `type=pos`
（光标位置事件，不是文档修改），相邻 jump 间隔 4–60ms，`dx` 在 `±1300px` 之间来回 ——
典型的鼠标拖动。

**65 个 jump / 260 行，四角时长只有 3 种模式：**

| 模式（rank0 / 1 / 2 / 3） | 次数 | 占比 |
|---|---|---|
| `100 / 72 / 20 / 20` | **57** | **87.7%** |
| `100 / 20 / 42 / 20` | 7 | 10.8% |
| `20 / 72 / 42 / 20` | 1 | 1.5% |

`snapped` 计数 `0 : 1 = 130 : 130`（正好一半），`leadAlign` 只有 `±0.6 / ±0.7 / ±0.8` 三档。

**结论**：鼠标拖动走的是和 Enter **同一套 A-like 公式**，87.7% 也是 `100/72/20/20`。
所以你说的「鼠标拖动帧数高、稳，但形状仍不是预期」，**不是分支选错**，
而是**这套四档系数在所有跨行路径上都是同一个形状**。

这正好印证你在 D2c 那轮的判断：形状问题在**标准 A-like 公式本身**，不在触发路径。
`100/72/20/20` 意味着前缘两角 20ms 就到位、后缘两角要 100/72ms ——
**前缘几乎瞬移、后缘慢慢跟**，观感就是「斜拉出去」。

**这与你说的「比 Enter 物理换行好多了」并不矛盾**：鼠标拖动时新位置在**同一屏**、
距离 `±1300px` 但视觉行连续；而 Enter 是换行，`dy=44` 但整行内容下移，
后缘那 100ms 的滞后在换行场景下更容易被看成「飞出去」。

#### 8.4.4 唯一不是标准形状的那 8 个 jump

`100 / 20 / 42 / 20` 这 7 个 + `20 / 72 / 42 / 20` 这 1 个，都出现在 `dx=±16`（**一个字符宽**）时：

```
jump 321  len=[100 20 42 20]  dx=16   dy=44
jump 323  len=[100 20 42 20]  dx=-16  dy=44
jump 350  len=[100 20 42 20]  dx=16   dy=44
jump 352  len=[100 20 42 20]  dx=-16  dy=44
```

这与 D2c REPORT §4.5 记录的「斜向小位移 → rank 顺序反转、中间档被抢」是**同一现象**
（`leadAlign=±0.6` 那 16 行正好对应这 8 个 jump）。

**但它只占 12.3%，不是主诉来源** —— 你看到的形状问题 87.7% 来自标准 `100/72/20/20`。

#### 8.4.5 这段日志能回答什么、不能回答什么

| 问题 | 能回答吗 |
|---|---|
| 鼠标拖动走哪个分支 | ✅ 走 A-like 跨行分支（`[branch]` 记 `branch=CROSS aLike=true`） |
| 拖动的形状分布 | ✅ 87.7% 是 `100/72/20/20`，与 Enter 同源 |
| 拖动时「帧数高」是否属实 | ⚠️ **不能直接回答**。`[tick]` 行在 10:11 之后一条都没有（预算耗尽），只有 `[dlag]` 逐帧行 |
| 你预期的是什么形状 | ❌ **日志里没有「预期」，这必须由你给参考形状** |
| 10:33 之后 Enter 的形状 | ❌ **那段没有日志**（见问题 1） |

#### 8.4.6 下一轮取证建议（**本轮未执行**）

1. **先解决 `[dlag]` 烧预算的问题**：给它加采样（比如每 4 帧一行）或做成独立开关。
   这一条要改生产代码，属于行为改动，**等你点头**。
2. **取证脚本化**：只测一个动作、限定 3–5 分钟、跑完立刻停诊断日志，
   避免再撞 16 MiB 上限。
3. **仍需你给参考形状**：无论是鼠标拖动还是 Enter，`100/72/20/20` 这套系数要改成什么，
   必须由你描述「期望的样子」（比如「前缘应该比后缘慢一点」/「整体应该像矩形平移」），
   或者给一段上游 0.6.0 的录屏做对照。

### 8.5 ⑤ 给 `[dlag]` 加采样 —— 已完成（**本轮唯一的代码改动**）

> 用户在 §8.4 之后批准：「要给 [dlag] 加采样、让诊断预算不再被烧光吗？ok」

#### 8.5.1 为什么不用「隔 N 帧采样」

`[dlag]` 的用途是**数「按键后第几帧 `px` 才更新」**。隔帧采样会直接漏掉中间帧，
把「第 3 帧更新」变成「第 15 帧更新」，取证语义就毁了。

所以改成**状态判重 + 定时心跳**：

- 只在 `(stamp, vp, px, recheck, 快/慢路径)` 任一变化时写一行 —— 状态变了必须立刻记，
  否则数不出第几帧；
- 状态不变时每 `HEARTBEAT_FRAMES`（默认 60）帧写一行 —— 用来区分「真的没变化」
  和「日志停了」（这正是本次事故的教训：静默和稳定在文件里长得一模一样）。

#### 8.5.2 改了什么

| 文件 | 改动 |
|---|---|
| `ui/CursorDiag.java` | 新增 `DlagState` / `DLAG_STATES` / `HEARTBEAT_FRAMES` / `dlagWantedLocked` / `dlagRememberLocked`；`deleteLagFast` / `deleteLagSlow` 在写之前判重；`resetFileForProbe()` 清空状态表。**行格式一字未改**。 |
| `tools/settings-probe/VDeleteLag.java` | 新增 DL-5（相同状态不逐帧写）/ DL-6（心跳不静音）；DL-2 因新契约调整取样窗口（见 8.5.4） |

调用方（`CaretAnimator` 的三处）**一行未改** —— 门控放在 `CursorDiag` 内部，
三个发射点已经传入了判重所需的全部字段。

#### 8.5.3 实测压缩效果（用用户那份真实日志回放）

```
dlag 总行数       = 169,993
不同状态数        = 358
状态变化次数      = 799
新口径（变化+心跳）≈ 3,632
压缩比            ≈ 97.9% 节省
```

按这个比例，同样 40 分钟只占约 2,100 行（而不是 170,000 行），
16 MiB 预算不再会被一条诊断吃光，`[xshape]` / `[branch]` 能一直活到取证结束。

#### 8.5.4 契约变更：DL-2 调整了取样窗口（**不是删断言**）

改完之后 `DL-2` 一度变红，原因是它原本的写法是「连跑两帧同状态、断言第二帧有输出」——
而第二帧现在正是**被去重的那一帧**。这是新契约的正确表现，不是回归。

按纪律「改方向不删断言」处理：把取样窗口移到**真正会写的那一帧**
（先换 `vp` 走慢路径写出 `fast=0`，再同状态跑一帧走快速路径 —— `fast` 标志翻转，必定写出）。
**断言内容一字未改**：仍要求「快速路径帧产出一行且 `fast=1`」。

#### 8.5.5 变异测试（证明新断言抓得住）

三组变异，全部按预期变红，恢复后全绿：

| 变异 | 改法 | 结果 |
|---|---|---|
| **M1** | `dlagWantedLocked` 永远返回 `true`（判重失效） | `FAIL DL-5 125 个完全相同状态的帧不会逐帧写` → 写了 **125 行 / 共 125 帧** ✅ |
| **M2** | 改成 `return changed`（心跳失效） | `FAIL DL-6 心跳保证不静音` → 写了 **1 行**（期望 ≥2）✅ |
| **M3** | 删掉快速路径的 `writeFileAndReport` | `FAIL DL-2 快速路径帧产出一行且 fast=1` ✅ |

#### 8.5.6 门禁

```
VDeleteLag               0    7    0 === V-DELETELAG 结果：PASS 7，FAIL 0 === | V-DELETELAG RESULT: ALL PASS
VDocCheck                0    4    0 === V-DOC 结果：PASS 4，FAIL 0 === | V-DOC RESULT: ALL PASS
V-PROBES RESULT: ALL PASS
GATE_EXIT=0
D0_EXIT=0
```

`VDeleteLag` 从 5 条增到 **7 条**，全绿。D0 零 diff。

#### 8.5.7 未验证

**没有实机验证**。本轮只证明「同样的输入会少写 97.9% 的行、且关键帧一行不少」，
但**没有装 jar 到 IDEA 里跑一次真实会话**确认新日志仍然够用。

建议下一轮取证前先实机跑 5 分钟，检查三件事：
1. `[dlag]` 行里还能不能找到「按键后第几帧 px 变了」的边界；
2. `[xshape]` / `[branch]` 是否还能活到取证结束；
3. 心跳行的间隔是否与 `heartbeat=60` 相符。

---

## 9. 第三轮：安装 jar 供用户取证（**偏离 PROMPT §3.5 / §8.10**）

### 9.1 偏离声明（**必须最先看这一节**）

**PROMPT §3 非目标第 5 条**写明：「**不打包、不装 jar**：已装的 `0.9.153-xshape` 与合并后的 main
源码一致，没有新产物要交付。」**§8 禁止事项第 10 条**同样写着「不打包、不装 jar」。

**本轮执行了打包 + 安装，属于明确越界。** 用户 2026-11-10 在原会话中逐字授权：

> 「现在日志能力主要是帮我安装吧我关闭了，这轮我测试30字号鼠标拖动和enter改真实编辑器你这边准备读日志，
> 等会汇报的时候说越界但是这边属实是不想再开一个了」

**越界的理由（用户给出）**：不想为「装一次 jar」再开一个会话。执行会话据此破例，
并按用户要求**在汇报中如实标注**。

**为什么这次越界在技术上是被需要的**：§8.5 的 `[dlag]` 门控改动只在源码里，
已装 jar 仍是旧逻辑。不装的话用户下次取证拿到的还是「10:32 就停」的日志。

### 9.2 安装结果

```
pwsh -NoProfile -ExecutionPolicy Bypass -File build/install.ps1 -Version 0.9.154-dlag-sample -NoStart

========== 1/6 编译打包 ==========
[1/4] javac：38 个 .java，classpath 381 个 jar
[3/4] 已打包：dist/neovide-cursor-0.9.154-dlag-sample.jar (262880 字节)
      <version>0.9.154-dlag-sample</version>
      since-build = 242  OK / until-build = 261.*  OK

========== 3/6 干净安装：清空旧状态 ==========
  移走旧 jar: jetbrains-neovide-cursor-0.9.8.jar
  已删除设置 XML（下次启动使用出厂默认）

========== 5/6 自检 + 还原个人配置 ==========
  jar 内版本 = 0.9.154-dlag-sample  OK
  兼容区间 = since-build 242 ~ until-build 261.*  OK
  已写入 NeovideCursorSettings.xml（10 个字段；丢弃 0 个）
  还原自检通过：10/10 个字段已回写

========== 6/6 跳过启动（-NoStart）==========
安装完成：v0.9.154-dlag-sample
```

**版本号选择**：`0.9.154-dlag-sample` —— 在已装 `0.9.153-xshape` 之上递增，
后缀说明它是「[dlag] 采样」的取证包。**不写进三份状态文档**（那会让 D-1 红，
且这份 jar 是临时取证包、不是交付基线）。

**还原的个人配置（10/10，丢弃 0）**：

```
stateVersion=1 · diagLogging=true · crossShapeExperiment=true
cursorHeightRatio=0.9 · cursorDisappearDelay=75 · cursorFadeOutDuration=0.1
glowLayers=12 · shadowBlurFactor=0.14444445
customAnimPresets=（3029 字符）· animCustomName=基础测试2
```

**结构指纹 29**，与 `SettingsField.build()` 的 `out.add(<工厂>(` 条数一致。

### 9.3 安装脚本的一处过期（本轮未改，记录在案）

`build/install.ps1:74` 清理诊断日志用的是**旧路径**：

```powershell
$diagLog = Join-Path $ideaCfg "neovide-cursor-diag.log"
# = %APPDATA%\JetBrains\IntelliJIdea2026.1\neovide-cursor-diag.log
```

但 `CursorDiag.diagFile()` 从 2026-10-30 起写的是 **`PathManager.getLogPath()`**，
即 `%LOCALAPPDATA%\JetBrains\IntelliJIdea2026.1\log\neovide-cursor-diag-<pid>.log`。

**实测确认**：`%APPDATA%\...\neovide-cursor-diag.log` 不存在 → **脚本这段清理一直是空转**。

影响：不影响本次取证（新进程启动时 `everOpened=false` → 首次打开用 `TRUNCATE`，
同 PID 的文件会被覆盖；PID 不同则写新文件）。但「装完自动清日志」这个承诺
**实际没生效**，属于 `install.ps1` 与生产代码脱节。**本轮未改**（改脚本不在授权范围，
且需要单独验证）。

### 9.4 给用户的取证指引（本轮结束后照此做）

**前提已就绪**：

| 项 | 状态 |
|---|---|
| IDEA 进程 | 已退出（安装前确认过，`Get-Process idea64` 为空） |
| 已装 jar | `0.9.154-dlag-sample`（读 jar 内 `plugin.xml` 确认，不是文件名） |
| 诊断日志开关 | `diagLogging=true`（已还原） |
| 实验开关 | `crossShapeExperiment=true`（已还原） |
| 日志上限 | 新进程 = 新 JVM → 计数归零，16 MiB 预算重新可用 |

**取证步骤**：

1. **启动 IDEA**（安装用了 `-NoStart`，需手动打开）。
2. **做两段测试，分开做、中间不要混**：
   - 第一段：**字号 30**，鼠标拖动（约 1 分钟）；
   - 第二段：**字号 30**，Enter 换行（约 1 分钟）。
   - 用户原话是「这轮我测试 30 字号鼠标拖动和 enter 改真实编辑器」，两段都要 30 字号。
3. **做完立刻关掉诊断日志开关**（设置页），或直接退出 IDEA —— 避免继续累积。
4. 告诉我「做完了」，我直接读 `%LOCALAPPDATA%\JetBrains\IntelliJIdea2026.1\log\` 下
   **按修改时间最新的那个 `neovide-cursor-diag-<pid>.log`**。

**这次日志应该是什么样（可用来判断门控是否生效）**：

- `[dlag]` 不再每帧一行。**状态不变时每 60 帧才一行** —— 所以你会看到大段「行号跳 60」的 `f=`；
- 状态一变（`stamp` / `vp` / `px` / `fast` / `recheck` 任一变化）**立刻有一行**；
- `[xshape]` / `[branch]` / `[tick]` 应该能活到最后，不再被挤掉；
- 若日志在 1–2 分钟内又撞上 16 MiB 上限，说明门控没生效或有别的标签在刷屏 —— 那就是真 bug。

### 9.5 本轮仍未验证

- **新门控没有实机跑过**。压缩比 97.9% 是用旧日志**回放**算出来的，
  真实会话下的行数分布、心跳间隔是否如预期，都要等你这次取证才知道。
- **`[xshape]` 仍然没有独立预算**（§8.4.1 已记）。它不在这次改动的范围内，
  但长时间拖动仍可能把它撑大。如果这次取证又丢证据，下一步就该给它加预算。

---

## 10. 第四轮：`0.9.154-dlag-sample` 实机取证分析

> 用户 2026-11-10 装好 `0.9.154-dlag-sample` 后做了两段测试：
> **30 字号、鼠标滑动约 1 分钟** + **30 字号、Enter/Backspace 约 1 分多钟**（改真实编辑器物理行数）。
> 用户说明「不小心 back 的时候删除了一个冒号」—— 见 §10.6，它不影响结论但解释了一处异常。

### 10.1 门控是否生效：**生效，但降幅没有初版说的那么大**

> **【2026-11-10 第二次更正】** 初版拿「169,993 → 3,954 = −97.7%」说事，
> 那是**跨不同时长直接比总数**：旧日志 **40.3 分钟**、新日志 **3.1 分钟**，不可比。
> 下面是按**帧数**重算的同口径结果。

| 指标 | 旧逻辑 | 新逻辑 | 说明 |
|---|---:|---:|---|
| 会话时长 | 40.3 分钟 | **3.1 分钟** | **不同，不能比总数** |
| 总帧数（各 animator tick 之和） | ≈169,993（≈每帧一行） | **28,688** | 同口径 |
| `[dlag]` 行数 | 169,993 | **3,954** | |
| `[dlag]` 写入率 | ≈100%（每帧） | **13.8%**（3954/28688） | **同口径降幅 86.2%** |
| `[dlag]` 字节 | — | 376,864 B（95 B/行） | |
| 若每帧都写 dlag | — | ≈2.61 MiB | 本份日志会从 5.66 → 约 7.9 MiB |

**结论：门控确实生效，同口径降幅 86.2%（不是 97.7%）。**
回放估算的 97.9% 之所以更高，是因为旧日志大量时间在**空闲**（状态变化少）；
这次是连续拖动，状态变化密度高得多（1,215 次/分钟 vs 20 次/分钟），
门控只能省掉「状态没变」的帧，省不掉「每帧都在变」的帧。

**但「没撞上限」不能当作问题已解决**（见 §10.2 的速率）。

### 10.2 新问题：`[tick]` 成了最大头，而且写的是**没在用的编辑器**

**先算速率**（这比总大小重要）：

```
5.66 MiB / 3.14 分钟 = 1.80 MiB/分钟
按此速率撞 16 MiB 只需 9.3 分钟
```

**用户只测了 3.1 分钟所以没撞。测 10 分钟以上就会重新撞上限。**

**再算谁在吃字节**：

| 标签 | 字节 | 占比 |
|---|---:|---:|
| `[tick]` | 3,573,372 | **60.3%** |
| `[xshape]` | 778,365 | 13.1% |
| `[trail]` | 474,319 | 8.0% |
| `[frame]` | 451,346 | 7.6% |
| `[dlag]` | 376,864 | **6.4%** |

**`[dlag]` 已经不是最大头了，`[tick]` 是。**

**`[tick]` 的写入条件是反的**（`CursorDiag.java:1169`）：

```java
boolean want = tr.ticks <= TRACE_FRAMES_AFTER_BOOT
        || tr.afterEditLeft > 0
        || rawDtMs > TRACE_SLOW_DT_MS        // ← 20ms
        || onceForNote(tr, note);
```

| 编辑器 | 状态 | delayMs | 写入比例 |
|---|---|---:|---:|
| `1280481813`（**用户正在用的**） | `note=ok` | **8ms** | **17.9%**（2,891 / 16,116） |
| 8 个后台编辑器 | `note=not-showing` | **120ms** | **95.7%–100%** |

**判据「慢帧才值得记」在这里反了**：空闲降频的编辑器 120ms 才 tick 一次，
**每帧都 > 20ms 阈值 → 每帧都写**；正在用的那个 8ms 一帧，几乎不写。
结果 15,401 行 `[tick]` 里 **12,427 行（80.7%）来自没在显示的编辑器**。

**这是真缺陷**（初版写成「9 个编辑器各 1560 行，正常」，是错的）。
修法方向：`[tick]` 只对「正在显示 / 刚发生过编辑」的 animator 写入，
或把 `not-showing` 排除在慢帧判据之外。**本轮未改**（需要单独设计 + 探针）。

> **【更正】** 初版写「其中一个是 29590 高的巨型文件」也是**错的**：
> `content=1860x29590` 里的 `29590` 是**像素高度**（`content.getHeight()`），不是行数。
> 按 `lineHeight=44` 约 **672 行**、按 `lineHeight=55` 约 **538 行**；
> 而 `[geom]` 里实际出现的最大行号是 **355** —— 那是一份**几百行**的普通文件。

> **【更正】** 初版写「没有出现已达追踪上限」也是**错的**：
> 主编辑器 `id=1280481813` 在 **12:31:21.687** 撞了 5000 行上限
> （`[tick] id=1280481813 ... 已达追踪上限 5000 行，后续不再输出`）。
> 之后它的 `[evt]` / `[tick]` / `[geom]` 全部停止，只有不计预算的 `[xshape]` 继续写。
> **这意味着两段测试里，第二段（Enter/Back）的后半段缺 `[evt]` 配对证据。**

### 10.3 两段的切分依据

| 段 | 时间 | 依据 |
|---|---|---|
| **鼠标拖动** | 12:29:00 – 12:30:40 | `[xshape]` 密集（2,872 + 2,940 行/分钟）；`[evt]` 全是 `type=pos` |
| **Enter/Back** | 12:30:40 – 12:31:21 | `stampChanged=true` 从 `12:30:40.693` 开始密集出现（27 次）；`[xshape]` 骤降到 284 行/分钟 |

`stampChanged=true` 的 27 条记录全部落在 12:30:40–12:31:21，与用户描述吻合。

### 10.4 两段的四角时长分布

**鼠标拖动：1,429 个 jump**

| 四角时长（rank0/1/2/3） | 次数 | 占比 |
|---|---:|---:|
| `100 / 72 / 20 / 20` | 1,014 | **71.0%** |
| `20 / 72 / 42 / 20` | 160 | 11.2% |
| `100 / 20 / 42 / 20` | 159 | 11.1% |
| `100 / 20 / 20 / 22` | 46 | 3.2% |
| `20 / 72 / 20 / 22` | 30 | 2.1% |
| 其余 4 种 | 20 | 1.4% |

**Enter/Back：95 个 jump**

| 四角时长 | 次数 | 占比 |
|---|---:|---:|
| `100 / 72 / 20 / 20` | 85 | **89.5%** |
| `100 / 20 / 42 / 20` | 9 | 9.5% |
| `100 / 72 / 42 / 20` | 1 | 1.1% |

**这与上一份日志的结论一致**：两段走的是**同一套 A-like 公式**，
标准形状 `100/72/20/20` 都是主体（拖动 71%、Enter 89.5%）。
**形状问题在公式本身，不在分支选择。**

### 10.5 观感强度由「滞后跨过的像素」决定，不由形状模式决定

> **【2026-11-10 更正】** 本节初版写成「位移越小、形状越乱」，方向说反了。
> 用户当场指出：「enter 跨行单行字符越长跨到下一行行首……飞出去抖动断带观感越大，
> 小的基本看不见但是缎带形状是一样的」。核对后确认**用户是对的**，下面是更正后的分析。

按**位移距离**（`√(dx²+dy²)`，不是 jump 个数）分桶，重算两件事：

| 位移距离 | jump 数 | 标准形状占比 | 后缘 100ms 期间跨越的像素 |
|---|---:|---:|---|
| `d < 50px` | 154 | 52.6% | 44–47 px（约一行） |
| `50 ≤ d < 200` | 602 | 63.3% | 53–198 px |
| `200 ≤ d < 600` | 489 | 76.9% | 202–588 px |
| `d ≥ 600` | 279 | **93.5%** | 612–19,525 px |

**关键：形状系数是同一套 `{1.0, 0.72, 0.42, 0.22}`，不随位移变化。**
变化的是**同样的 100ms 后缘滞后被摊到多少像素上**：

- `dy = 44`（换一行）→ 后缘慢 100ms，但它只落后 44px，**肉眼几乎看不见**；
- `dy = 836`（跳 19 行）或 `dx = 1040` → 同样的 100ms 滞后落后上千像素，
  **就是「飞出去 / 抖动 / 断带」**。

这与用户的原话完全一致：**「小的基本看不见但是缎带形状是一样的」**。

**上一版为什么会说反**：我把「非标准形状的 jump 占比」当成了「观感强度」。
小位移的 jump 数量本来就多（鼠标微调会产生大量小跳），所以非标准模式占比高 ——
但那是**计数**，不是**严重程度**。观感强度取决于「滞后像素数」，而不是「这种形状出现了多少次」。

**所以真正的因果链是**：

```
四档系数固定 → 后缘固定滞后 100ms
            → 位移越大，同样的滞后跨越的像素越多
            → 观感越差（飞出去 / 抖动 / 断带）
```

**要改的是「后缘滞后多少毫秒」，而不是「哪种位移占比高」。**

### 10.6 「rank 反转」不是 bug —— **这一节的初版结论已撤回**

> **【2026-11-10 第二次更正，重要】** 初版把「27.4% 的 jump 里 rank0 与 rank1 的 `leadAlign` 异号」
> 说成「两套判据打架 / 形状问题的根因」。**这个结论是错的**，已撤回。

**为什么错**：`[xshape]` 里的 `leadAlign` 与 `assignRanks()` 排序用的**根本不是同一个量**。
`TrailCorner.java:649-673` 的注释写得很清楚：

| 用途 | 公式 | 出处 |
|---|---|---|
| `[xshape]` 的 `leadAlign`（判断是否前缘） | `dest − previousDest`（新目标减上一目标） | `crossShapeLeadingAlignment()` |
| `assignRanks()` 的排序（决定 rank） | `dest − current`（目标减当前位置） | `calculateDirectionAlignment()` |

注释原话：

> **为什么不能复用** `calculateDirectionAlignment`：那个方法内部是 `dest - current`（当前位置），
> 而鼠标拖动 / 连续跳转时当前位置天然滞后于上一目标，方向会被「残余位移」带偏；
> 且它直接用像素差归一，不先除以光标宽高，宽高差别大时斜向移动的方向与 VS 不同。
> 这两点都会让吸附角集合与 VS 对不上，形状自然对不上。
> `calculateDirectionAlignment` 仍服务 `SpringTrail.assignRanks()` 的 rank 排序……**所以不能改它**。

**所以「rank 顺序与 leadAlign 不符」是设计如此**，不是判据打架。
同理，「rank0 被 snapped 成 20ms」（195 次）也是预期结果 ——
一个角按指标 A（当前位置基准）排最后、按指标 B（上一目标基准）判为前缘，是这套设计的正常输出。

**被我误读的数字**（保留原始值，供追溯）：

| 指标 | 数值 | 正确解读 |
|---|---|---|
| rank0 与 rank1 的 `leadAlign` 异号 | 417 / 1,524 = 27.4% | **两个不同量的比较，无意义** |
| rank0 被 snapped 成 20ms | 195 次 | 设计预期，非缺陷 |

**那么形状模式为什么会变？** 因为判据 B（`dest − previousDest`）在**拖动**时与判据 A 的方向不同：
鼠标快速换向时，上一目标与当前位置的差可能指向相反方向。这是 A-like 公式的**已知取舍**，
用户接受的上游 1.0.1 就是这么做的。**要不要改，是产品决策，不是 bug 修复。**

**仍然成立的部分**：形状模式确实有 71% 是标准 `100/72/20/20`，其余 29% 是变体；
变体是否「看起来不对」只能由用户判断，日志无法回答。

### 10.7 关于「不小心删了一个冒号」

日志里 `12:29:03.788 vp=2:0` 有一次 `stampChanged=true`，发生在 **CONSOLE 编辑器**
（`id=1073140051`，`kind=CONSOLE`）—— 那是你在控制台里输入，不是代码编辑器，与本轮测试无关。

代码编辑器一共 **26 次** `stampChanged`（另有 1 次在 CONSOLE，合计 27），
全部在 `id=1280481813` 上（`content=1860x29590`，即 **1860 宽 × 29590 像素高**的编辑区，
约 500–670 行；**不是 29590 行**），从 `12:30:40` 开始。

**删掉的那个冒号没有造成异常形状** —— 那 26 次修改对应的 jump 时长仍落在标准分布内，
没有出现新的模式。**不需要恢复或特殊处理。**

> **注意**：主编辑器在 `12:31:21.687` 撞了 5000 行上限，之后 `[evt]` 停止。
> 而 `[xshape]` 继续写到 `12:31:55`（39 个 jump）。所以 **12:31:21–12:31:55 的
> Enter/Back 只有形状、没有 `stamp` 配对**，无法确认那一段具体是哪些按键。

### 10.8 结论

| 问题 | 结论 |
|---|---|
| `[dlag]` 门控是否有效 | ✅ **有效**，同口径降幅 **86.2%**（不是初版说的 97.7%） |
| 是否还会撞上限 | ⚠️ **会**：1.80 MiB/分钟 → 9.3 分钟撞 16 MiB；这次只测了 3.1 分钟 |
| 现在最大头是谁 | ⚠️ **`[tick]` 占 60.3%**，其中 80.7% 来自**没在显示的编辑器**（判据反了） |
| 主编辑器是否被截断 | ⚠️ **是**：12:31:21 撞 5000 行上限，之后 `[evt]` 全停，Enter 后半段缺配对证据 |
| 拖动 vs Enter 是否同一套公式 | ✅ **是**，两段都以 `100/72/20/20` 为主（拖动 71.0%、Enter 89.5%） |
| 为什么小位移「看不见」 | ✅ 形状系数相同，但 100ms 滞后只跨 44px，肉眼不可辨 |
| 为什么 Enter 大跨行观感最差 | ✅ 同样的 100ms 滞后跨到 836px / 1040px，飞出去/抖动/断带被放大 |
| 「rank 反转」是不是形状根因 | ❌ **撤回**：两个对齐度是不同量，设计如此，不是 bug |

### 10.9 下一步（**未执行，等你拍板**）

**取证工具的问题（不涉及形状，优先级最高）**：

1. **`[tick]` 只记正在用的编辑器**：把 `not-showing` 排除在「慢帧 > 20ms」判据之外，
   或干脆只对「当前显示 / 最近有编辑」的 animator 写 tick。
   **现状是反的**：后台空闲编辑器 100% 写，正在用的只写 17.9%。
2. **`[xshape]` 加独立预算**：它现在无上限，且是唯一在主编辑器撞 5000 后仍在写的标签
   （12:31:21 之后 156 行）。加预算能防止它把 16 MiB 吃光。
3. **主编辑器撞 5000 后要能继续记录 `[evt]`**：这次 Enter 后半段因此缺配对证据。

**形状本身（产品决策，必须你选）**：

4. **改四档系数**：把 `{1.0, 0.72, 0.42, 0.22}` 改成别的梯度。**需要你给参考形状**。
5. **改后缘滞后时长**：§10.5 已证明观感强度 = 滞后毫秒 × 位移像素。
   缩短后缘时长（比如 100ms → 70ms）会直接减小「飞出去」的幅度，但会牺牲拖尾长度。

> **「统一判据」那条已从建议里删除**：§10.6 撤回后，它不再是有依据的修法 ——
> 那两个对齐度是**故意不同**的（上游 1.0.1 的取舍），强行统一会破坏 A-like 与上游的一致性。

**本轮不做任何形状改动** —— 这是产品决策，且 PROMPT §3.1 明确禁止。

`main...fix/cross-shape-diag` 现在是 `3 0`（合并时是 `0 0`；右边 `0` 表示分支没有任何 main 缺的提交，
左边 `3` 是本轮 3 个文档提交 —— 这是正常方向，D2c 仍全部在 main 上）。

---

## 11. 第五轮：`[tick]` 只记正在用的编辑器

> 用户批准：「要修 [tick] 只记正在用的编辑器吗？ 好的」

### 11.1 改了什么

`CursorDiag.tickTrace()` 的「慢帧」判据加了一个前置条件：

```java
// 旧：不可见编辑器 120ms 一帧，每帧 rawDt 都 > 20ms → 每帧都写
|| rawDtMs > TRACE_SLOW_DT_MS

// 新：只有编辑器可见时，慢帧才值得记
|| (showing && rawDtMs > TRACE_SLOW_DT_MS)
```

**保留不变的三类写入**：启动后 40 帧、编辑后 60 帧、每种 `note` 首次出现一次。
所以「不可见编辑器从没显示过」仍会留一行 `note=not-showing`，不会彻底静音。

`VTrailCap` 新增三条断言（同文件扩展，**不新增探针文件**，所以
`123 个 V*.java / 122 注册`不变，D-2 无需改动）：

| 断言 | 内容 |
|---|---|
| **T-1** | 不可见 + 慢帧（120ms）×100 → 只写 41 行（40 启动帧 + 1 首次 not-showing） |
| **T-2** | 可见 + 慢帧（120ms）×100 → 仍写满 100 行（**不误伤正片**） |
| **T-3** | 可见 + 快帧（8ms）×100 → 只写 40 行启动帧 |

### 11.2 用真实日志估算效果

用 §10 那份 3.14 分钟的日志回放：

```
[tick] 总 15,401 行 / 3,573,372 B
其中 not-showing 12,427 行 / 2,894,211 B
修复后 not-showing 只剩 8 animator × 41 行 ≈ 328 行 ≈ 76,103 B
预计节省 ≈ 2.69 MiB
同一次会话：5.66 MiB → 2.97 MiB
速率：1.80 → 0.95 MiB/分钟
撞 16 MiB 时间：9.3 → 17.8 分钟
```

### 11.3 变异测试（三组全部按预期变红）

| 变异 | 改法 | 结果 |
|---|---|---|
| **M1** | 去掉 `showing &&`（还原旧判据） | `FAIL T-1` → 写了 **100 行**（期望 41）✅ |
| **M2** | `showing &&` → `false`（慢帧永不写） | `FAIL T-2` → 写了 **40 行**（期望 100）✅ |
| **M3** | 阈值 `20ms` → `0`（快帧也当慢帧） | `FAIL T-3` → 写了 **100 行**（期望 40）✅ |

### 11.4 门禁

```
VTrailCap                0    9    0 === V-TRAIL-CAP 结果：PASS 9，FAIL 0 === | V-TRAIL-CAP RESULT: ALL PASS
VDocCheck                0    4    0 === V-DOC 结果：PASS 4，FAIL 0 === | V-DOC RESULT: ALL PASS
V-PROBES RESULT: ALL PASS
GATE_EXIT=0
D0_EXIT=0
```

### 11.5 未验证 / 遗留

- **没有实机验证**：已装 jar 仍是 `0.9.154-dlag-sample`，**不含本轮的 `[tick]` 改动**。
  要实机看效果，得再打一版并安装。
- **`[xshape]` 仍无独立预算**：§10.2 记录它在主编辑器撞 5000 后仍写了 156 行。
  长时间拖动仍可能把它撑大。
- **主编辑器 5000 行上限仍在**：`[evt]` 撞上限后会停，Enter 后半段缺配对证据。
- **形状本身未动**：仍是产品决策，需要用户给参考形状或选择改后缘时长。

---

## 12. 交接给决策会话（本轮最终摘要）

> 本节是给**下一个决策会话**看的。前面的 §1~§11 是过程与证据，本节只讲
> 「现在是什么状态、哪些不能信、下一轮该决策什么」。

### 12.1 一句话

原 PROMPT 的 T1~T4 全部达成；此后按用户口头指令又做了 5 件事，其中
**2 件超出了 PROMPT 授权**（安装 jar、改生产代码）。所有改动都已提交、门禁全绿、
**未 push**。本轮**没有做任何形状决策**，形状仍是下一轮的核心议题。

### 12.2 本轮提交（`6fdd7a7..e95bebd`，共 17 个，含 D2c 的 7 个）

| 提交 | 内容 |
|---|---|
| `59a3d61`~`bcad090` | D2c 的 7 个提交（`[xshape]` 诊断、`MAX_DT=1/60`、`VCadence` E-8 反向、D2c REPORT）经 rebase 后并入 main |
| `70bcc09` | 统一状态源到 `CLAUDE.md` §二，修复 `VDocCheck` D-1；`CURRENT-STATE` 降级为 `@stale` |
| `b1b438c` | `INDEX` 补全 19 个会话索引 + 四份清理清单（只列不删）+ 删空目录 |
| `837a8b6` | REPORT 补提交后复核证据与计数核对 |
| `817db0f` | **merge** `fork/main` 的 2 个远程 README 提交（真实 merge，非 cherry-pick） |
| `de40495` | REPORT 增补第二轮四项指令与拖动日志分析 |
| `db755db` | **代码**：`[dlag]` 加状态判重门控（节省 86.2%） |
| `9a7a064` | REPORT 记录**越界安装** `0.9.154-dlag-sample` 与取证指引 |
| `5e35274` | REPORT 增补实机取证分析 |
| `752e5c0` | 更正用户当场指出的三处错误（像素当行数、9×1560、因果说反） |
| `d4aaa68` | 二次复核再更正三处：dlag 降幅 86.2%（非 97.7%）、主编辑器撞 5000 上限、撤回「rank 反转是 bug」 |
| `e95bebd` | **代码**：`[tick]` 只记可见编辑器 |

### 12.3 代码改动（只有这两处，都在诊断层，不动动画行为）

| 文件 | 改动 | 守门探针 |
|---|---|---|
| `ui/CursorDiag.java` | ① `[dlag]` 状态判重 + 60 帧心跳；② `[tick]` 慢帧判据加 `showing &&` | `VDeleteLag` DL-5/DL-6；`VTrailCap` T-1/T-2/T-3 |
| `tools/settings-probe/VDeleteLag.java` | +2 断言（5 → 7） | 变异 M1/M2/M3 全红 |
| `tools/settings-probe/VTrailCap.java` | +3 断言（6 → 9） | 变异 M1/M2/M3 全红 |

**探针总数不变**：`123 个 V*.java / 138 *.java / 38 源码 / 122 注册`（两条都是同文件扩展）。

**门禁**：`V-PROBES RESULT: ALL PASS`、`GATE_EXIT=0`、`D0_EXIT=0`。
`core/NeovideConfig.java` 零 diff（D0）。

### 12.4 已安装的 jar（**重要：不含最后一次改动**）

| 项 | 值 |
|---|---|
| 已装版本 | `0.9.154-dlag-sample`（读 jar 内 `plugin.xml`） |
| 含 | `[xshape]`、`MAX_DT=1/60`、`[dlag]` 门控 |
| **不含** | `[tick]` 只记可见编辑器（`e95bebd` 只在源码里） |
| 个人配置 | 10/10 全量还原，丢弃 0 |
| 安装脚本已知问题 | `install.ps1:74` 清日志用的是 2026-10-30 前的旧路径，实测空转 |

### 12.5 日志能力的真实边界（下一轮别误判）

**能记录的**：每次跨行跳变的 `dx/dy` 与四角时长（`[xshape]`）、跳变时刻、帧时序
（`[tick]`：rawDt / dt / dispatchLag / sleepLate / edtWait）、按键与文档戳（`[evt]`）、
分支判定（`[branch]` 每 15 帧）。

**不能记录的**：**四个角各自的逐帧位置** —— `[trail]` 只写 0 号角、每 15 帧一次。
所以：

| 问题 | 日志能否回答 |
|---|---|
| 这次跳变是不是 `100/72/20/20` | ✅ |
| 后缘 100ms 期间跨了多少像素 | ✅（= 位移距离） |
| 是不是掉帧 / 调度慢造成的抖动 | ✅ |
| 四边形有没有被拉坏、角有没有交叉（**断带**） | ❌ **看不到** |
| 断带断在哪一帧 | ❌ |

**如果下一轮要直接定位「断带」，必须先加 `[corners]` 逐帧四角轨迹**
（每次 CROSS 跳变后 N 帧，每帧 4 角 + 目标点）。这是「能找出原因」与「只能推断机制」的分界线。

### 12.6 本轮已确认的事实（下一轮可直接用）

1. **拖动与 Enter 走同一套 A-like 公式**：拖动 1,429 jumps 中 71.0% 是 `100/72/20/20`，
   Enter 95 jumps 中 89.5% 是 `100/72/20/20`。
2. **观感强度 = 100ms 后缘滞后 × 位移像素**：`d<50px` 时只落后约 44px（看不见），
   `d≥600px` 时落后 612–19,525px（飞出去 / 抖动 / 断带）。形状系数本身不随位移变化。
3. **「rank 反转」不是 bug**：`[xshape]` 的 `leadAlign`（`dest−previousDest`）与
   `assignRanks` 的排序（`dest−current`）是**故意不同**的两个量，代码注释明确写了原因。
   **不要再把它当缺陷修。**
4. **`[dlag]` 门控有效**：同口径写入率 13.8%，降 86.2%。
5. **`[tick]` 曾是日志最大头**：80.7% 来自没在显示的编辑器（判据反了），已修。

### 12.7 需要决策会话处理的（按优先级）

1. **形状方案**（产品决策，必须有用户给的参考形状）：
   - 改四档系数 `{1.0, 0.72, 0.42, 0.22}`；
   - 或改后缘滞后时长（100ms → 更短，直接减小飞出去幅度，牺牲拖尾长度）。
   **不要**再提「统一两个对齐度判据」—— §10.6 已撤回，那会破坏与上游 1.0.1 的一致性。
2. **是否加 `[corners]` 逐帧四角轨迹**（见 §12.5），这是定位断带的前提。
3. **`[xshape]` 加独立预算**：它无上限，主编辑器撞 5000 后仍会继续写。
4. **主编辑器 5000 行上限**：撞上限后 `[evt]` 停止，本次 Enter 后半段因此缺配对证据。
5. **是否重新打包安装**：当前 jar 不含 `[tick]` 修复，实机效果未验证。
6. **`fork/main` 已并回**（`0 33`，本地领先 33 个未 push）。**本轮未 push**，是否推送需用户决定。

### 12.8 本轮的错误与教训（不要重犯）

| 错误 | 更正 |
|---|---|
| 把 `content=1860x29590` 的像素高度当成 29590 行 | 实际约 500–670 行，最大行号 355 |
| 跨不同时长比较 dlag 总数，得出 −97.7% | 同口径降幅 **86.2%** |
| 说「未撞上限，9 个编辑器各 1560 行正常」 | 主编辑器**确实撞了 5000 上限**；15,401 行里 80.7% 来自后台编辑器 |
| 把「非标准形状的 jump 占比」当成「观感强度」 | 观感强度 = 滞后毫秒 × 位移像素；小位移看不见但形状相同 |
| 把两个不同的对齐度当成同一量，断言「rank 反转是 bug」 | 撤回；设计如此 |

**根因是同一条**：拿「计数 / 比例」代替「物理量」，或拿两个不同定义的量直接比较。
下一轮写结论前，先问一句「这两个数是不是同一个口径」。

### 12.9 未验证项

- `[tick]` 修复**未实机验证**（jar 未更新）。
- `[dlag]` 门控只在 3.1 分钟会话里验证过，**9 分钟以上是否会撞上限未测**。
- 形状观感**全部由用户判断**，日志只提供机制证据。
- 本轮所有 Windows 时间戳为本地时间；日志文件 mtime 是 UTC，两者相差 8 小时。
