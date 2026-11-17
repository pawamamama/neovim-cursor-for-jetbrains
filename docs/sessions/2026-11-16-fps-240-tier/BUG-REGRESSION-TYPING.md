# 吞字/光标横坐标跳动回归取证（2026-11-16，0.9.164 实机）

## 1. 用户复现描述（原话整理）

- 「一直按着就有吞字现象（现在是全部预设都有了）」。
- 「哪个帧率都一样」—— 用户已试过 125 / 144 / 240，均复现。
- 连续按空格时，最初描述为「拖尾不变、光标本体横坐标变化」；用户随后更正：原生光标默认隐藏，看到的竖条就是拖尾覆盖层，实际是**拉伸长度与边缘虚化显得不固定**，不是另一个光标在跳。
- 0.9.163 的「纯平滑输入 + 前缘贴合（半边拖尾）」曾让用户觉得完全解决，且当时其它预设不明显。

## 2. 两版代码与实际 jar 核对

- 两路独立只读代理一致确认：0.9.163（`6ff949c`）→ 0.9.164 工作区的生产 diff 只涉及 `targetFps` 白名单、设置页下拉和注释。
- `core/DampedSpring.java`、`core/TrailCorner.java`、`ui/SpringTrail.java`、`ui/CaretTrailPanel.java`、`ui/TrailClock.java`、`ui/RenderScheduler.java` 源码均零 diff。
- `CaretAnimator.java` 只有注释改动；144 的既有换算不变。
- 安装脚本未丢字段：15/15 还原；`leadingSnap=true` / `crossShapeExperiment=true` 未被安装重置。
- 进一步逐条目比较两版 dist jar：123 个条目中 21 个哈希不同，全部属于本轮改动的类（含同文件的内部类）、版本 XML 或两份文案；没有任何短跳/绘制/调度类的条目发生变化。

**结论：没有证据表明 240 档本身或本轮帧率改动直接改坏了短跳代码。** 但这不等于「行为一定没变」：上版本的正常表现当时被明确标为「归因未知」。

## 3. 当前配置快照（只读）

文件：`C:\Users\wangw\AppData\Roaming\JetBrains\IntelliJIdea2026.1\options\NeovideCursorSettings.xml`

- `leadingSnap=true`、`crossShapeExperiment=true`
- `targetFps=240`（用户以为开的是动态 120 Hz；但三档均复现，所以档位不是唯一变量）
- 当前自定义预设：`animCustomName=基础测试2`
- 该快照：`slopeTicks=0; stretchRatioK=4.5; shortAnimationLength=0.11; animationLength=0.1; trailSize=1.0`
- XML 另有自定义预设「半边拖尾调试版」，但当前未选它。因此不要把「吞字」简单归为该快照里的 `stretchRatioK=2.0` 或 `slopeTicks=100`。

## 4. 最相关的代码路径（尚未证明是根因）

### A. 坐标来源与目标更新

- `CaretAnimator.refreshTargetInReadAction`：文档修改戳变化时会进入慢路径并读 `visualPositionToXY`。
- 文件里已有「文档刚改过时像素可能仍旧，下一帧强制复查」的机制（`recheckThisFrame` / `recheckNextFrame`）。
- 如果该机制在某些连续输入时序下仍拿到旧像素，可能表现为目标点短暂旧/新交替；**需要遥测证实，不能仅凭阅读下结论**。

### B. 连续输入下目标变化会重分配四角时长

- `SpringTrail.setTarget`：目标矩形一变就置 `jumped=true`。
- `TrailCorner.update`：目标变化时重新以「目标 − 当前实际位置」建立弹簧偏移。
- `TrailCorner.jump` + `leadingSnap=true`：短跳前缘两角固定 20ms；这个公共分支在 0.9.163 和 0.9.164 完全相同。

### C. 0.9.163 新增的 R3/R4 在短跳中也有绘制路径

- `CaretAnimator` 的弹簧路径通过 `addTrailQuad` 把 `SpringTrail` 一起登记到面板。
- `CaretTrailPanel.resolveQuadGeometry` 在 paint 时把几何写回实际绘制槽位。
- `SpringTrail.resolvePaintGeometry`：不在跨行首帧时钟里时，候选几何仍是 tick 四角；即使短跳不启用时钟，也仍经过这个函数与 `coversCandidate`。
- 代码意图是「短跳逐位不变」，但没有本轮实机遥测证明绘制结果在所有情况下相同。

## 5. 进一步定位需要的证据

1. 同一编辑器、同一自定义预设、同一内容，连续按空格约 5 秒，采 C1/C1.1。
2. 用 `detail-trails.csv` 同时看：`target_cx`、四角 `x0..x3`、`jump_mask`、四角 `duration_ms0..3`。
3. 用 `detail-paints.csv` 对齐 paint 时刻；判断是「目标横坐标本身来回跳」，还是「目标稳定但绘制几何滞留/回退」。
4. 对照 `leadingSnap=false` 一组（只切开关，不改 XML）；若消失，只说明该公共分支与现象相关，不等于已证明代码回归点。
5. 若需要严格 A/B，重装 `dist/neovide-cursor-0.9.163.jar` 后复采同一组操作；不要只凭记忆比较。

## 6. 范围说明

该现象涉及短跳/坐标/绘制链路，可能关联 `CaretAnimator` / `SpringTrail` / `TrailCorner` / `CaretTrailPanel`。这些不是 240 档任务修改的文件。目前没有遥测，本记录不认定具体根因或指定修法。

本报告只新增文档，未修改生产代码、探针或配置。

## 7. 更正后的定位重点（拉伸/虚化，而非独立光标跳动）

用户确认原生光标已隐藏，因此不能再用「原生光标与覆盖层错位」解释。需要分开验证三件事：

1. **拉伸形状是否随机**：`SpringTrail.assignRanks()` 每次目标变化都按四角对齐度稳定排序，再按 rank 分配时长；短跳中 `leadingSnap=true` 会把 rank 最大的前缘两角固定为 20ms。相同目标增量与相同状态下应是确定性的，代码中没有随机数。
2. **为什么连续输入可能变形不同**：如果某次 tick 看到的目标增量不同、读到的像素是旧值、或目标更新/重绘时机不同，rank 与四角当前状态就可能不同。需要用遥测逐次比较，而不是先调参数。
3. **虚化是否只是辉光随偏移变化**：辉光强度由四角最大偏移经 `GlowIntensity.strengthFor` 得到；偏移越大，辉光越亮。主体本身是纯色或双拼实心填充，并没有单独的随机虚化算法。因此「拉伸长度变化」和「边缘虚化变化」可能来自同一个四角偏移变化，需用几何数据区分。

**仍然不能认定根因**：0.9.163 与 0.9.164 的对应代码和 jar 条目一致；本轮没有实机遥测，也无法用静态阅读证明实机时序完全一致。

## 8. 开关对照（用户实机，关键证据）

用户再次修正并报告：**关闭「前缘贴合（半边拖尾）」后，这个问题不再出现。**

这条对照把范围收窄到 `leadingSnap=true` 的公共实现路径，而不是全部拖尾代码：

- 短跳：`TrailCorner.jump()` 在 `leadingSnap && rank >= trailFactors.length - 2` 时，把前缘两角设为固定 **20ms**；关闭后恢复 `shortAnimationLength × trailFactors[rank]`。
- 非短跳且实验关闭：对齐度 > 0.5 的前缘角被设为 **0ms**；关闭后走原公式。
- A-like 实验分支不读 `leadingSnap`。
- 当前 XML 已没有 `leadingSnap` 条目，即回到源码默认 `false`；`targetFps` 仍为 240。这支持「不是帧率或全部预设本身」。
- 0.9.163 → 0.9.164 的该实现源码没有改动，所以「同一段代码在新版出现、旧版没出现」仍需要运行态 A/B 或遥测解释，不能把开关相关性写成版本根因。

有效对照是 `leadingSnap` 开/关各采同一组连续空格遥测，比较四角目标、时长、几何与 paint 输出。技术目标是让半边拖尾在开启时也保持稳定，而不是把永久关闭开关作为修复。
