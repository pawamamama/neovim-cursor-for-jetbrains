# REPORT · 2026-11-17 · 跨行 A-like 对照取证 + 拉伸上限对齐（0.9.165）

> 状态：**部分完成（阶段 A/B/D 完成并经审查；阶段 C 实机录制进行中，由独立会话对接）**
> 分支：`fix/cross-shape-upstream`（worktree frame-telemetry-c1）
> 提交：300118f（阶段 A）→ c66a202（阶段 B/D）→ d048110（java-reviewer 修复）→ 本次（santa-method 修复，hash 见 git log -1）
> PROMPT：同目录 `PROMPT.md`（v3）

---

## 1. 结论

**阶段 A/B/D 完成**：detail-painted 第七条遥测流 + 离线残影检测 + 上游 node 对照器 + 拉伸上限 60→100，全部经全量门禁、变异测试、java-reviewer 审查与 santa-method 双独立复核。
**阶段 C（实机录制 R1–R4、AC-7/8/9/12）未完成**：已拆到独立会话对接用户，数据未出。
**三句话结论（P1/P2/P3）目前只能给到合成证据级**，实机级结论待阶段 C：

- **P1（Enter 斜度）**：合成场景 C1–C4 两边逐帧一致（maxCornerDiff ≤ 4.3e-6 px，float 精度级）——**公式层无分叉**；实机是否仍有差异未验证。
- **P2（拖选变宽）**：合成 G1/G3 找到第一处分叉——**同视觉行内连续移动走短跳分支**（X1/D-01），不是时序问题；宽度峰值 ours 21.2px vs 上游 31.4px（G1）。实机未验证。
- **P3（断带残影）**：残影检测算法已就绪并自测通过；**实机数据未出，未验证**。

## 2. 根因（已确认的部分）

### 2.1 P2 的第一处分叉（合成证据，G1 第 25 帧 / G3 第 28 帧）

拖选时光标在**同一视觉行内**连续移动（每帧跨 0.28 行）：
- 生产：`semanticCharsMoved` 同视觉行 → 0 → `TrailCorner.jump` 判短跳 →
  `shortAnimationLength(0.13) × trailFactors`（slope=0 时 [0.86,0.86,0.32,0.32] → 111.8/111.8/41.6/41.6ms），**无 hardSnap**。
- 上游：纯几何单帧判据 `|jv.y| ≤ 0.001` 不满足（纵向在动）→ 跨行公式 →
  hardSnap 20ms + `0.1 × {1,.72,.42,.22}`。

两边四角时长集合完全不同 → 形状分叉。这是 **X1（短跳分支另一套公式）/ D-01** 的量化证据。
G2（每帧跨 2–3 行）两边一致（maxDiff 4.3e-6）——只有「行内连续移动」触发分叉。

### 2.2 L1 的意外发现（D-08 实锤）

同行 1600px 大跳：生产 `|Δy| ≤ h/2 && chars=0 ≤ 3` 判**短跳**（branch=1111），
上游同一输入走跨行公式。修前 L1 宽度峰值 586.7px、修后 793.6px、上游 1148.7px ——
残余差的主因是**分支判据不同**，不只是钳制系数。钳制对齐（60→100）只解决 X2 那一部分。

### 2.3 X4（首帧时钟 0 号角判据）

合成场景 C1/G1–G3/C5 的 T-B jump 帧**四角分支全部一致（0 次混合）**；
T-B − T-A 最大差 0.0009px（理想化 EDT 零等待）。X4 在合成场景未发生；
实机 EDT 卡顿时是否发生待阶段 C。

## 3. 改动清单

| 文件 | 改了什么 | 为什么 |
|---|---|---|
| `core/TrailCorner.java` | 常量 `UPSTREAM_MAX_TRAIL_DISTANCE_FACTOR=100`；update 钳制改读它 | X2 对齐上游（neovide-cursor.js:58）；config 字段受 D0 保留、已无行为消费者 |
| `ui/CaretTrailPanel.java` | paintQuad 后记录实际四角/来源/辉光包围盒；resolveQuadGeometry 只读观测来源；beginQuads 通知遥测作废映射；recordPaintedQuad 异常保护+复用数组+计时点在观测前 | 阶段 A 测量缺口（「算到了但没画」「画出去没被擦掉」无数据）；审查 H-1/M-2/L-2 与 santa 建议修复 |
| `ui/SpringTrail.java` | 只读 `hasPaintedForTelemetry()` | 区分 R4 回退与首次候选（零行为变化） |
| `ui/telemetry/` 五件 | 第七条流 detail-painted（22 列）；映射按 panel 归属；estimatedBytes 修正 | 既有六条流列与语义零改动 |
| `tools/settings-probe/VPaintedTelemetry.java` | 新探针 25 断言（含 P-4c/P-4d/P-4e 映射与归属契约） | 守新流；变异 M1/M2/M5/M7 验证 |
| `tools/settings-probe/VTrailClamp.java` | 新探针 9 断言（TC-4 改真断言 + TC-5b 外推独立守门） | 守钳制；变异 M3/M4b/M6 验证 |
| `tools/cross-shape-diff/` | CrossShapeDiff.java / upstream-oracle.mjs / compare.mjs / residue-check.mjs / 一键脚本 / README | 阶段 B 对照 + 阶段 A 残影检测 |
| `docs/E01-FRAME-EVIDENCE.md` | §4.7 detail-painted 字段定义 | 文档同源 |
| CLAUDE.md / START-HERE.md / NEXT-STEPS.md | 版本行 0.9.165 / 探针数 130 | VDocCheck 契约 |

## 4. 证据

### 4.1 门禁（唯一权威入口，PowerShell 7）

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File tools\settings-probe\build-v-probes.ps1 `
     -Repo D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\frame-telemetry-c1
```

| 轮次 | RESULT | 备注 |
|---|---|---|
| 改动前基线 | FAILED（2 探针） | VSleep/VSleep2 环境敏感（已知基线） |
| 阶段 A 后 | FAILED（3 探针） | VSleep 系 + VDocCheck D-2（探针数契约变更，改文档后绿） |
| 阶段 D 后 | **ALL PASS** | 129 注册；VSleep 系本次全绿 |
| java-reviewer 修复后 | **ALL PASS** | VPaintedTelemetry 22/22、VTrailClamp 7/7 |
| santa-method 修复后 | **ALL PASS** | VPaintedTelemetry 23/23、VTrailClamp 9/9、VSleep 系全绿、VDocCheck 4/4 |

D0：`git diff --exit-code -- core/NeovideConfig.java` 每轮均退出码 0。
VDocCheck 4/4（版本 0.9.165 三处一致、探针 130 个 V* 与磁盘实测一致）。

### 4.2 变异测试（每次全量重编，删 build 产物防旧字节码）

| 变异 | 改坏什么 | 必红断言 | 实测 |
|---|---|---|---|
| M1 | 删 paintQuad 记录调用 | P-3a | 红（paintedCount=0）→ 还原绿 |
| M2 | geometry_source 恒写 tick | P-3b/P-6b | 红（sources=0,0,0,0）→ 还原绿 |
| M3 | 钳制常量 100→60 | TC-1/2/3 | 红（offset=1200≠2000）→ 还原绿 |
| M4b | 外推钳制单独删 | TC-5b | 红（-3821≠-1901）→ 还原绿 |
| M5 | beginQuads 不清映射 | P-4c | 红（tickSeq3=1≠-1）→ 还原绿 |
| M6 | 钳制常量 100→1 | TC-4c/4d | 红（峰值 28.1/28.3 < 40）→ 还原绿 |
| M7 | 删 paintedMapOwner 归属核对 | P-4e①② | 红（tickSeq=-1≠2 / 3≠-1）→ 还原绿 |

**TC-5a 恒真说明**（审查 H-2）：dt=0 外推读的是 tick 已钳的 position，常量整体变化两侧一起变，恒等式不可能红——守「外推侧单独改坏」的只有 TC-5b（速度向外构造原始位移 3920>2000）。javadoc 已如实写明。

### 4.3 上游对照（T-A 同时序，理想 240Hz）

上游 SHA256 `a9fa8a02…0c7bb916` 与 docs/upstream/SOURCE.md 一致；node:vm 沙箱截到 SECTION 7，无 DOM。

| 场景 | maxCornerDiff | >0.5px 帧数 | 结论 |
|---|---:|---:|---|
| C1 | 2.3e-6 | 0 | 一致（float 精度级） |
| C2 | 6.5e-7 | 0 | 一致 |
| C3 | 2.6e-6 | 0 | 一致 |
| C4 | 1.6e-7 | 0 | 一致（AC-1 自检：下角 20/20、上角 100/72） |
| C5 | 56.7 | 47 | 分叉@f39（+60ms 同行右移走短跳，X1） |
| G1 | 127.8 | 123 | 分叉@f25（行内连续移动走短跳，X1） |
| G2 | 4.3e-6 | 0 | 一致（每帧跨 2–3 行不触发短跳） |
| G3 | 119.6 | 119 | 分叉@f28（同 G1，离电不均匀间隔放大） |
| L1 | 391.8（修前）/599.4（修后） | 68/70 | 钳制+分支判据双重差异（§2.2） |

float 精度说明：`config.animationLength` 是 float（0.1f≈0.10000000149），上游 JS double 0.1；坐标差 ~1e-7px 随帧累积到 ~4e-6px，是配置存储精度的生产事实，不是公式分叉。AC-2 的 1e-6 判据按此解读。

### 4.4 T-B − T-A（生产时序贡献，AC-4）

C1–C4 最大差 0.0009px；G1 差 5.7e-13；G2 0.0009px；G3 2.5e-6px；L1 0。
X4 分支混合 0 次。**理想化 EDT 零等待下时钟贡献极小**；实机 EDT 等待的贡献待阶段 C。

### 4.5 残影检测自测（AC-6）

`node tools/cross-shape-diff/residue-check.mjs --selftest` → 7/7 PASS
（必残留报出 2400px²、完全覆盖报 0、部分覆盖 1200px²、合并覆盖报 0、位置分类各 3）。

### 4.6 审查

- **java-reviewer**（只读）：初判 BLOCK 2 HIGH（H-1 映射残留 / H-2 变异记录失真）+ M-2 时间窗 + L-1/L-2。全部修复（d048110），修复后门禁 ALL PASS。
- **santa-method 双独立复核**（同量规 R1–R7，互不可见）：
  - 第一轮 B=PASS / C=FAIL → NAUGHTY。C 阻断项：TC-4 恒真（config 两臂同代码）、REPORT 未落盘。
  - 修复：TC-4 改「峰值 ∈ (40, 1200)」可证伪断言（M6 验证红绿）；映射按 panel 归属；recordPaintedQuad 异常保护+复用数组+计时点修正；estimatedBytes 8B 高估修正；访问器界检查；P-4d 补 H-1 核心场景断言；本 REPORT 落盘。
  - 第二轮复核（全新代理、同量规）：**B=PASS / C=PASS → NICE**。
    C 留一条 HIGH 级守门建议（paintedMapOwner 无变异覆盖），当场补 P-4e 双面板断言
    并做变异 M7（删归属核对）→ P-4e①② 双红（tickSeq=-1≠2 / tickSeq=3≠-1），还原绿。
    同轮清理：runDrag 死代码删除、注册注释/javadoc 措辞与实现对齐、
    recordPaintedQuad 的 warn 再包一层自保护（catch 体不许抛）。
    最终单跑：VPaintedTelemetry 25/25、VTrailClamp 9/9。

## 5. 门禁数字

- 探针：130 个 V*.java / 145 个 *.java / 129 个注册（2026-11-17 实测）。
- 最近全量门禁：见 §4.1 表（santa 修复轮 RESULT 补记）。
- D0：零 diff（每轮实测）。
- 打包：dist/neovide-cursor-0.9.165.jar，jar 内 `<version>0.9.165`。
  安装记录：2026-11-17 14:06 装 0.9.165（SHA256 b28169be…39eabf9b，配置 10 字段全量还原）；
  应用户要求随后装回 0.9.164 对比手感（当前已装 0.9.164）。

## 6. 未验证项

- **阶段 C 全部**：实机 R1–R4 录制、AC-7 残留/来源占比/几何差/paint 耗时、AC-8 实机重放、AC-9 对照图、AC-12 用户指认——由独立会话对接中。
- P1/P2/P3 的实机级结论（当前只有合成证据）。
- X9 屏幕撕裂（遥测测不到，需手机慢动作录像，待问用户）。
- 构建可复现性（bit-for-bit）未验证。

## 7. 遗留

- `NeovideConfig.maxTrailDistanceFactor`（60）已无行为消费者，受 D0 保留；删除需单独任务。
- 实验关路径数据未采（非目标）。
- X3/X4/X7/X8/X9 修法候选：待阶段 C 数据后写（PROMPT §10.6）。
- DEVIATIONS.md 新条目草稿（D-16 起）：待阶段 C 结论后写。
- 旧文档「前缘两角成对咬住」更正草稿：§1.3 已证明只在近轴向移动成立（跨 n 行横向位移 0.54n~7.5n px 时只锁 1 角）——待写入 REPORT 终稿。
- painted 流容量：240fps×8 光标约 34 秒写满 65536 行（<120 秒窗口），多光标长窗口取证会提前截断（santa 复核 C 建议，文档标注待补）。

## 8. 契约核对表（PROMPT §5）

| 字段 | 状态 |
|---|---|
| base commit（286a1f0 → 372bb09） | ✅ 开工核对符合 |
| jar 0.9.164 | ✅ 读 jar 内 plugin.xml 确认 |
| allowed_paths | ✅ 全部改动在清单内（含审查修复） |
| forbidden_paths | ✅ D0 零 diff；SpringTrail 只加只读方法（清单允许「只读取值」）；上游/用户 XML/install.ps1 未改 |
| behavior_change（X2 钳制 60→100） | ✅ TC-2 精确 2000px；C1–C4 修前修后逐位相同 |
| must_be_unchanged（单行/实验关/A-like 公式） | ✅ TC-4 + 对照 C1–C4 + 门禁 |
| required_checks | 部分：起点/哈希/基线/阶段 A 守门+变异/残影自测/T-A/T-B/阶段 D 守门+变异/全量/D0/打包/DryRun/安装 ✅；**实机录制与用户验收未完成** |
| stop_conditions | 未触发（T-A C1–C4 一致；无基线外新红；DryRun 丢弃清单空） |

## 9. 验收记录（用户填）

- 实机环境：IDEA 2026.1 · 240Hz · RTX 4060 Laptop
- 结论：待阶段 C 完成后由用户裁决