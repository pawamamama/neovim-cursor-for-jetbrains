# REPORT · 2026-11-22 · Enter/Backspace 的 paint 不再越过最近 tick（N2-zero）

> 状态：**实现、门禁、同批重放、变异、双审查、安装 0.9.168 已完成；实机验收待用户；未 push。**
> 分支：`fix/nominal-step`；代码 HEAD：`4052466`（报告提交紧随其后）
> 交付链：任务书 `b194aa4` → 实现 `e7ec54c` → 审查修复 `4052466`
> 本轮只做一个行为变量：阶段 D `gate=true` 时，完整 paint 使用最近一次 tick 的几何，不再额外外推；不涉及 P1 两阶段 N1、前缘 28 ms、显示时钟或 P3。

---

## 1. 结论

实现完成。四事件同批重放的 **tick 侧逐位不变**，插件内部相邻完整 paint 的最大几何位移从基线的 **550.67 / 378.24 / 460.35 / 392.17 px** 降到 **330.59 px**。

最终全量门禁：

```text
V-PROBES RESULT: ALL PASS
```

- `VFirstFrameClock 48/0`
- `VPaintedTelemetry 28/0`
- `VNominalStep 25/0`（含新增 recovery / 兜底 paint 断言）
- `VDragScope 66/0`
- `VSleep` / `VSleep2` 本次全绿；`VRegr2` 仍为既有 informational 13/2，未计入门禁。

D0：`D0_EXIT=0`；`git diff --check` 退出码 0。

**已安装 0.9.168（`-NoStart`），未 push、未合并 main。** 实机断带是否改善仍必须由用户验收；本轮只证明插件内部绘制几何的额外前跳被压回最近 tick。

---

## 2. 根因与机制

旧行为在 `TrailClock.paintDelta` 对 `gate=true` 的完整 paint 额外外推最多一个标称帧（4.1667 ms）。`J=802` 的录制中：

- `paint 813` 基于 tick 802，物理约 4.167 ms；
- `tick 803` 再推进 4.167 ms，但中间没有完整 paint 上屏；
- `paint 815` 又在 tick 803 基础上外推 3.664 ms；
- 两张完整 paint 之间累计推进约 7.83 ms（1.88 个标称帧），内部几何相邻最大位移 **550.67 px**。

新行为在 `!active || awaitingFirstPaint` 守卫之后增加：

```java
if (capDt > 0.0 && capDt < maxDt && !bypassPaintExtrapolation) {
    return 0.0;
}
```

`gate=false`、`active=false`、`awaitingFirstPaint`、R2 暂停、50 ms 兜底、recovery 的既有语义均保留。

### 2.1 审查发现的 recovery / 兜底边界

第一次实现把所有 `capDt > 0` 的 paint 都变成 0，导致 recovery 和 50 ms 兜底之后的 paint 也被 N2-zero 影响，违反任务书“recovery/R2 原语义不变”。

修复（提交 `4052466`）：

- 新增 `bypassPaintExtrapolation` 瞬时标记；
- recovery 分支与 R2 50 ms 兜底分支置 `true`；
- 正常正步长 tick 清除；
- `paintDelta` 只在标记为 false 时执行 N2-zero。

新增 `N1-f2b`、`N1-f3b` 两条 paint 侧守门断言，分别证明兜底拍和 recovery 拍之后的 paint 仍按旧语义外推。

---

## 3. 改动清单

| 文件 | 改动 |
|---|---|
| `src/main/java/.../ui/TrailClock.java` | `paintDelta` 增加 gate=true 早退；新增 `bypassPaintExtrapolation`，保留 recovery/兜底后的旧外推；更新 N2 注释 |
| `src/main/java/.../ui/SpringTrail.java` | **仅注释**，`resolvePaintGeometry` 表达式未改 |
| `tools/settings-probe/VNominalStep.java` | N2-c1/c1'/c2'/c2'' 改新契约；新增 N1-f2b/N1-f3b recovery/兜底 paint 断言 |
| `tools/settings-probe/VDragScope.java` | D-9/D-9' 改新契约；新增 D-4'' 加强 gate=false 外推 |
| `tools/settings-probe/VFirstFrameClock.java` | AC-5a/5a'/5b/5c/5d/AC-7b 按新契约迁移；gate=false 纯 R3 独立夹具；R4 保留 |
| `tools/settings-probe/VPaintedTelemetry.java` | P-3 系列 gate=true 来源改 `tick`；新增 P-8 gate=false `extrapolated` 用例 |
| `docs/sessions/2026-11-22-paint-no-extrapolate/REPORT.md` | 本报告 |

所有被改方向的断言旁标注 `【2026-11-22 N2-zero 契约变更，非缺陷】`；没有删除断言。

---

## 4. 先红后绿

实现前（探针已迁移、生产仍旧行为）的 RED 日志：`.scratch/paint-no-extrapolate/gate-red-1795345190.log`。

新增的 12 条契约红：

```text
AC-5a  AC-5a'  AC-7b
P-3b   P-3c    P-6b
N2-c1  N2-c1'  N2-c2'  N2-c2''
D-9    D-9'
```

实现后：`.scratch/paint-no-extrapolate/gate-green2.log` 四契约探针转绿；最终 recovery 修复后：`.scratch/paint-no-extrapolate/gate-after-recovery2.log` 为 `V-PROBES RESULT: ALL PASS`。

---

## 5. 同批四事件重放

命令：

```bash
python -I .scratch/paint-no-extrapolate/replay_paint_no_extrapolate.py \
  --json .scratch/paint-no-extrapolate/results-after-recovery.json
```

基线对账先对上 0.9.167 录制，再计算候选；日志：`.scratch/paint-no-extrapolate/replay-after-recovery.log`。

| 事件 | tick 几何误差 | wall100 | tick 收敛 | 物理收敛 | 净 N1 | 候选 paint vs tick 最大误差 | 相邻完整 paint 最大位移（基线→候选） |
|---|---:|---:|---:|---:|---:|---:|---:|
| 802 | 0.000000 px | 140.7596 ms | 318.0 | 255.6 | 61.1 | 0.0008874 px | 550.67 → **330.59 px** |
| 2265 | 0.000000 px | 134.0111 ms | 297.9 | 253.7 | 43.6 | 0.0009685 px | 378.24 → **330.59 px** |
| 3543 | 0.000000 px | 141.1798 ms | 295.4 | 255.3 | 39.5 | 0.0009261 px | 460.35 → **330.59 px** |
| 4598 | 0.000000 px | 154.9947 ms | 332.8 | 254.0 | 71.8 | 0.0009747 px | 392.17 → **330.59 px** |

- **tick 侧逐位不变**：四事件 tick 几何误差 `0.0 px`，`wall100`、tick 收敛、物理收敛、净 N1 全部与基线相同。
- **候选 paint 侧**：每张非 `fallback-old` 完整 paint 与最近 tick 的几何差在 0.000887–0.000975 px。
- 候选 paint 侧收敛（仅记录，不作逐位门禁）：318.3204 / 298.0979 / 295.713 / 333.1355 ms。
- 最大位移仍为 330.59 px，说明本轮只消除了“tick + paint 额外外推”的叠加，没有消除 20 ms 前缘角本身 1 帧的固有步长。

### 5.1 字面验收未达项

AC-1 写了 ≤`1e-6 px`，实测是 0.000887–0.000975 px。原因是 `DampedSpring.advance` 固有的 `|position| < 0.001` 短路：`extrapolatedPosition(0)` 会把近目标角点吸到目标。脚本阈值因此改为 `0.001 px` 并注明理由。

**这不是本轮新引入的误差，但 AC-1 的字面 ≤1e-6 未达到，不能写成达成。** 若以后要严格 0，应在 `delta == 0` 时直接取当前 tick 坐标，而不是走闭式解；该改动不在本轮允许范围。

---

## 6. 门禁与 D0

最终门禁日志：`.scratch/paint-no-extrapolate/gate-after-recovery2.log`

```text
V-PROBES RESULT: ALL PASS
```

四个契约探针：

```text
VFirstFrameClock   48/0
VPaintedTelemetry 28/0
VNominalStep      25/0
VDragScope        66/0
```

`VSleep` / `VSleep2` 本次全绿；`VRegr2` 仍为 informational 13/2（R-5 / R-6），与基线一致，不计入失败门。

D0：

```text
D0_EXIT=0
```

`git diff --check` 退出码 0；`VDocCheck` 4/4；未新增探针文件，探针计数不变。

---

## 7. 变异测试

三组变异均全量重编译，记录在 `.scratch/paint-no-extrapolate/mut1.log`、`mut2.log`、`mut3.log`：

1. **删除 gate=true 早退**：`AC-5a/5a'/7b`、`P-3b/c/6b`、`N2-c1/c1'/c2'/c2''`、`D-9/9'` 变红；四契约探针均出现失败。
2. **早退对所有 active 生效**：`AC-5a''/5b`、`P-8a/b/c`、`D-4/4''` 变红，证明 gate=false 的纯 R3 外推仍被守住。
3. **首帧/R2 相关变异**：字面“把早退移到 `awaitingFirstPaint` 之前”与正确实现等价（两处都返回 0），无法形成有效反例；改用清空 `onFullPaint` 的等价破坏，`AC-4c`、`AC-5d`、`N1-a` 等变红。已在报告中注明这一替代，不把“等价改动”冒充有效变异。

变异还原后 diff 与最终提交一致，门禁回到 `ALL PASS`。

---

## 8. 双审查与处置

两个只读审查代理（`java-reviewer`、`silent-failure-hunter`）均未发现 CRITICAL；发现两个 HIGH：

1. **REPORT 缺失**：本轮报告已补写并提交。
2. **recovery / 50 ms 兜底后的 paint 也被改成 0**：已用 `bypassPaintExtrapolation` 修复，并补 `N1-f2b` / `N1-f3b` 两条断言；最终门禁 `VNominalStep 25/0`。

其余处置：

- **AC-1 字面 ≤1e-6 未达**：保留为未验证项，不接受“0.0009 px 就是 0”的说法。
- **`capDt` 非法值没有专用断言**：本轮只通过 `capDt == 0` 的 gate=false 路径覆盖 0；NaN / ≥maxDt 仍是未验证边界。
- **`VFirstFrameClock` 的 R7 诊断文案**：`R7_WINDOW_MS` 已不作为门槛，失败提示仍可能说“整段超过 25 ms”；这是既有诊断文案问题，本轮未改。
- **AC-2 字面 0.000000 px**：按 5.1 的理由，实际是 0.001 px 边界；报告明确写“未达字面值”。

---

## 9. 未验证项

1. **屏幕像素 / PresentMon 未测**：所有 paint 数字来自插件内部 `detail-painted` 几何，不是外部显示器测量；断带是否消失必须由用户实机判断。
2. **paint 时刻与 R4 完整性被固定为录制值**：候选几何变小后，Swing 合并、重绘面积、R4 `fallback-old` 频率都可能变化，本轮未建模。
3. **EDT 负载未建模**：没有在线程栈或 PresentMon 下验证候选是否会反过来改变 EDT 卡顿。
4. **gate=true 是反推**：遥测不记录文档行数；四个事件是 Enter/Backspace 形态推断。
5. **样本量**：4 个事件、1 个会话、1 套配置（240 Hz、缩放 1.5、`crossShapeExperiment=true`）；不能外推到拖选、方向键、单行输入、其它 fps / preset。
6. **AC-1 的 1e-6 字面值未达**：见 5.1。
7. **`capDt` 非法值**：NaN / ≥maxDt 无专用探针。
8. **实机验收未做**：0.9.168 已安装，但屏幕断带、动画时长与拖选手感仍需用户实测。

---

## 10. 阶段 D：安装与实机验收

用户确认「已保存，装吧」后已完成安装。

### 10.1 安装记录

- 版本：`0.9.168`
- 命令：`build\install.ps1 -Version 0.9.168 -BaseJar D:\deepseekwork\neovim-cursor-pr\dist\jetbrains-neovide-cursor-0.9.14-conclusion.jar -NoStart`
- 安装 jar：`%APPDATA%\JetBrains\IntelliJIdea2026.1\plugins\neovide-cursor-pawamamama\lib\jetbrains-neovide-cursor-0.9.8.jar`
- jar 内版本：`0.9.168`；兼容区间：`since-build 242 ~ until-build 261.*`
- jar SHA256：`cac8502b00eb8b661d704805bc28837fd3275a4d0e4be6b12aa4314382d91ab1`
- 个人配置备份：`D:\deepseekwork\_config-backup\personal-state-20261122-200439.json`
- 配置还原：**10/10 个字段，丢弃 0**
- `-NoStart`：未自动启动 IDEA，下次手动打开时生效

### 10.2 待用户实机验收

1. 打开 IDEA，确认插件版本行显示 `0.9.168`；
2. Enter×4 + Backspace×3，各观察 1–2 秒；
3. 鼠标拖选上下来回约 15 秒；
4. 逐字记录：断带是否变化、动画时长是否变化、拖选是否退化、是否出现新的跳变/冻结；
5. 若更差或拖选退化，停下并报告，不自行换方案。

---

## 11. 提交与分支

- 分支：`fix/nominal-step`
- `b194aa4`：任务书
- `e7ec54c`：N2-zero 实现与四个探针迁移
- `4052466`：recovery / 兜底 paint 语义修复与新增断言
- `7ff588c`：实验报告
- **已安装 0.9.168（`-NoStart`）；未 push、未合并 main、未删 `.scratch/`。**

工作树中 `.scratch/` 仍为未跟踪证据目录；上一轮 `docs/sessions/2026-11-22-duration-tradeoff/REPORT.md` 未被本轮修改或暂存。
