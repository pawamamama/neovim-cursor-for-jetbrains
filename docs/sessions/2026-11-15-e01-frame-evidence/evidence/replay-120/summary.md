# E01 离线重放

- 输入：synthetic
- 指定的固定 dt：0.008333 s
- 事件数：4
- recorded-dt 行：168
- fixed-dt-1/120 行：148
- fixed-dt-1/60 行：74
- reference 行：168
- 部分重放：否
- 对照（recorded-dt vs reference）：168 行，maxDiff=0.000000，超容差 0.001000 的行数=0

## 说明

- 全部由生产 `SpringTrail.setTarget/applyCharsMoved/update` 驱动；没有复刻弹簧、rank 或 jump 公式。
- `fixed-dt` 只在事件之间按固定步长推进；事件时刻保持实机墙钟。它是离线对照，不是生产修复。
- 实机输入缺速度历史/隐藏配置时只能部分重放；不一致不代表产品 bug。
- 内部几何不是屏幕呈现证据；断带需用户录屏裁决。
- 合成 E01：Enter 新行（+20px）→ Backspace 合并（-20px）→ 单行输入。
- 合成模式下 reference.csv 与 recorded-dt 同源，不是独立真机参考。

输出目录：`D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\frame-telemetry-c1\docs\sessions\2026-11-15-e01-frame-evidence\evidence\replay-120`
