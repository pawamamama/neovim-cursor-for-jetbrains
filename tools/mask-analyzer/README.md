# mask-analyzer —— 拖尾逐帧几何分析

把光标拖尾的录屏拆成逐帧掩膜，输出**形状指标**（峰值面积、宽高、前后缘、收敛帧数、重复帧）
与**事件时序**。用于区分「形状问题」和「帧节奏问题」，支持两段视频的开/关对比。

## 依赖

- `ffmpeg` / `ffprobe` 在 PATH（Windows 上用 WinGet 安装的 ffmpeg 即可）
- Python 3.8+，`Pillow`

```bash
python -c "from PIL import Image; print('ok')"
```

## 用法

```bash
# 单段分析
python tools/mask-analyzer/mask_analyzer.py analyze 视频.mp4 --crop 250,60,1250,960 --mode pink

# 两段对比（A=关，B=开），末行给差值 B-A
python tools/mask-analyzer/mask_analyzer.py compare 关.mp4 开.mp4 --crop 250,60,1250,960 --mode pink

# 输出 JSON（含逐事件明细）
python tools/mask-analyzer/mask_analyzer.py analyze 视频.mp4 --mode purple --json out.json
```

### 参数

| 参数 | 默认 | 说明 |
|---|---|---|
| `--crop x,y,w,h` | `250,60,1250,960` | 分析区域；应覆盖光标运动范围，避开右侧 UI |
| `--mode` | `pink` | `pink` / `purple` / `color` |
| `--color RRGGBB` | — | `--mode color` 时的目标色 |
| `--tol` | `28` | 自定义色的容差（每通道） |
| `--min-area` | `250` | 小于该面积视为噪声（静止的 3px 光标约 100–130） |
| `--gap` | `10` | 事件分组：相邻运动帧间隔超过它就算新事件 |
| `--json` | — | 结果写 JSON |
| `--sequences` | 关 | 逐事件打印面积序列（看停帧/跳变） |

## 颜色模式怎么选

- **pink**：浅粉拖尾（默认 `#FFC0CB` 一类），阈值 `r>225, 150≤g≤220, 170≤b≤235, r-g>30`
- **purple**：淡紫拖尾（`#C4B5FD` 一类），`165≤r≤225, 150≤g≤210, b≥220, b-r>25, b-g>30`
- **color**：直接给 RGB，按 ±tol 匹配

不知道用哪个时：抽一帧运动中的画面，看光标竖线的像素值（例如粉色是 `(243,194,206)`），
再用 `--mode color --color F3C2CE`。

## 输出字段

每个事件：

| 字段 | 含义 |
|---|---|
| `start/end/frames` | 事件起止帧与持续帧数 |
| `peak_frame/peak_area` | 峰值帧及其掩膜面积 |
| `width/height` | 峰值帧包围盒宽高 |
| `top_w/bot_w` | 峰值帧上/下 1/5 带的宽度（看前后缘是否平行） |
| `converge_frames` | 从峰值衰减到 12% 所需帧数 |
| `duplicates` | 相邻且完全相同的帧数（帧节奏是否掉帧） |
| `hold_max` | 连续完全相同的帧的最长一段（停帧长度） |
| `max_drop` | 相邻运动帧之间单帧最大跌幅（0–1） |
| `jumps` | 单帧跌幅 > 35% 的次数 |
| `seq` | 该事件逐帧面积序列（JSON 里总有；终端需 `--sequences`） |

### 怎么读「断带 / 撕裂」

- 正常弹簧衰减：每帧面积约为上一帧的 75–80%（单帧跌幅约 20–25%）。
- **撕裂的特征**：面积连续 2–3 帧完全不变（`hold_max ≥ 2`），紧接着一帧跌 35% 以上
  （`max_drop > 0.35`，计入 `jumps`）。这就是「画面停住、然后突然缩小」。
- 用 `--sequences` 或 JSON 里的 `seq` 可以直接看到这种「平台 + 断崖」。

## 已知限制

- 视频帧率决定最小可测间隔（60fps = 16.7ms，120fps = 8.3ms）；不能用来比较更高的刷新率。
- 掩膜只认颜色；若代码文本与拖尾同色（如紫色关键字），需调整 `--crop` 避开或换 `--color`。
- 「重复帧」只统计掩膜完全相同；光标之外的画面变化不计入。
- 事件分组依赖 `--gap`；按键很快时可能需要调小。
