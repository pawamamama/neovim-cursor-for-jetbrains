#!/usr/bin/env node
// upstream-oracle.mjs —— 真上游对照器（2026-11-17，阶段 B）。
//
// 运行时读用户本机 VS Code 扩展原文（只读，不复制进仓库），从开头截到
// `// SECTION 7` 注释行之前，用 node:vm 沙箱执行；片段里出现 document./window.
// 就停下报告（SECTION 1..6 是纯逻辑 + canvas 绘制，不应有 DOM）。
//
// 每次运行先打印上游文件 SHA256，与 docs/upstream/SOURCE.md 的记录不一致就停。
//
// 用法：
//   node upstream-oracle.mjs --frames <帧文件.csv> --out <输出.csv>
// 帧文件（驱动器 CrossShapeDiff 生成，两边共用同一份输入）：
//   frame,t_ms,target_left,target_top,width,height[,scrolling]
//   每行一个 rAF 时刻与该时刻的目标（左上角坐标；采样保持由生成方负责）。
//   第一行必须是初始目标（对照器用它做无动画初始化）。
//   第 7 列 scrolling 可选（2026-11-20）：0/1，逐帧传给 updateLoop(isS, true)；
//   表头为 6 列时恒传 false（与加列前的行为逐字节相同）。
//
// 输出 CSV：
//   frame,t_ms,x0,y0,x1,y1,x2,y2,x3,y3（canvas fill 记录的四角，TL/TR/BR/BL）
//
// 注意（PROMPT §3.2）：
//   * move 传左上角，内部 +width/2；x<=0 && y<=0 会被忽略 → 输入需整体加偏移。
//   * 上游每帧最多一次 move；帧文件已按帧采样保持。
//   * 每角时长/rank 在闭包里拿不到：本对照器只输出坐标；时长由驱动器侧
//     用坐标+上游常量反推并标「反推」（见 CrossShapeDiff.java）。
//   * 任何失败打印原因并非零退出。

import fs from 'node:fs';
import crypto from 'node:crypto';
import vm from 'node:vm';

const UPSTREAM_PATH = 'C:\\Users\\wangw\\.vscode\\extensions\\30d98f9b2.neovide-cursor-1.0.1\\neovide-cursor.js';
const EXPECTED_SHA256 = 'a9fa8a02264e92974784d9dea2c8be96ad9304c900bdbdbf312a789c0c7bb916';

function die(msg) {
  console.error('UPSTREAM-ORACLE FAILED: ' + msg);
  process.exit(1);
}

function parseArgs(argv) {
  const opts = {};
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (!a.startsWith('--')) die('未知参数：' + a);
    if (i + 1 >= argv.length) die('参数缺值：' + a);
    opts[a.slice(2)] = argv[++i];
  }
  return opts;
}

function main() {
  const opts = parseArgs(process.argv.slice(2));
  if (!opts.frames || !opts.out) die('用法：--frames <帧文件.csv> --out <输出.csv>');

  // 1) 哈希核对
  let source;
  try { source = fs.readFileSync(UPSTREAM_PATH, 'utf8'); } catch (e) { die('读不到上游文件：' + e.message); }
  const sha = crypto.createHash('sha256').update(Buffer.from(source, 'utf8')).digest('hex');
  console.log('upstream SHA256 = ' + sha);
  if (sha !== EXPECTED_SHA256) die('上游哈希与 docs/upstream/SOURCE.md 不符，停止');

  // 2) 按注释标记截取（不写死行号）
  const lines = source.split(/\r?\n/);
  let cut = -1;
  for (let i = 0; i < lines.length; i++) {
    if (lines[i].includes('// SECTION 7')) { cut = i; break; }
  }
  if (cut < 0) die('找不到 // SECTION 7 注释标记');
  const fragment = lines.slice(0, cut).join('\n');
  if (/\bdocument\s*\./.test(fragment) || /\bwindow\s*\./.test(fragment)) {
    die('截取片段含 DOM 访问（document./window.），停止');
  }

  // 3) canvas 桩：记录每次 fill 的四角
  const fills = [];
  let currentPath = [];
  const ctx = {
    beginPath() { currentPath = []; },
    moveTo(x, y) { currentPath.push([x, y]); },
    lineTo(x, y) { currentPath.push([x, y]); },
    closePath() {},
    fill() {
      if (currentPath.length !== 4) die('fill 的路径不是 4 个角：' + currentPath.length);
      fills.push(currentPath.map(p => [p[0], p[1]]));
      currentPath = [];
    },
    clearRect() {},
    set fillStyle(v) {}, get fillStyle() { return ''; },
    set shadowColor(v) {}, get shadowColor() { return ''; },
    set shadowBlur(v) {}, get shadowBlur() { return 0; },
  };
  const canvas = { getContext(kind) { if (kind !== '2d') die('getContext 非 2d'); return ctx; } };

  // 4) 沙箱：只注入可控 performance.now 与 console
  let nowMs = 0;
  const sandbox = {
    performance: { now: () => nowMs },
    console: { log: () => {}, warn: () => {}, error: (...a) => console.error(...a) },
    Date: { now: () => Math.round(nowMs) },
    Math, isNaN, parseInt, Number, Set, Map, Array, Object, JSON,
  };
  vm.createContext(sandbox);
  let factory;
  try {
    vm.runInContext(fragment + '\n;globalThis.__factory = createNeovideCursor;', sandbox,
        { filename: 'neovide-cursor-fragment.js', timeout: 5000 });
    factory = sandbox.__factory;
  } catch (e) {
    die('沙箱执行上游片段失败：' + e.message);
  }
  if (typeof factory !== 'function') die('片段里没有 createNeovideCursor 工厂');

  // 5) 读帧文件
  let frameText;
  try { frameText = fs.readFileSync(opts.frames, 'utf8'); } catch (e) { die('读不到帧文件：' + e.message); }
  const flines = frameText.split(/\r?\n/).filter(l => l.length > 0);
  const fheader = flines[0].split(',');
  const baseHeader = ['frame', 't_ms', 'target_left', 'target_top', 'width', 'height'];
  const hasScroll = fheader.length === 7;
  const expectedHeader = hasScroll ? [...baseHeader, 'scrolling'] : baseHeader;
  if (fheader.join(',') !== expectedHeader.join(',')) {
    die('帧文件表头不符（6 列，或第 7 列为 scrolling）：' + flines[0]);
  }
  const frames = [];
  for (let i = 1; i < flines.length; i++) {
    const c = flines[i].split(',').map(Number);
    if (c.length !== fheader.length || c.some(v => !Number.isFinite(v))) {
      die('帧文件第 ' + (i + 1) + ' 行非法（列数应为 ' + fheader.length + '）');
    }
    if (hasScroll && c[6] !== 0 && c[6] !== 1) {
      die('帧文件第 ' + (i + 1) + ' 行 scrolling 必须 0/1');
    }
    frames.push({
      frame: c[0], tMs: c[1], left: c[2], top: c[3], w: c[4], h: c[5],
      scrolling: hasScroll ? c[6] : 0,
    });
  }
  if (frames.length < 2) die('帧文件至少要有初始行 + 1 帧');
  if (frames.some(f => f.left <= 0 || f.top <= 0)) {
    die('帧文件坐标必须 > 0（上游忽略 x<=0 && y<=0；生成方应加偏移）');
  }

  // 6) 初始化：第一行 = 无动画初始目标
  const cursor = factory({ canvas });
  const first = frames[0];
  nowMs = first.tMs;
  cursor.updateSize(first.w, first.h);
  cursor.move(first.left, first.top);
  // 初始化帧：上游 move 后 jumped=true，但 corners 已吸附 → 第一次 updateLoop
  // 会走一次「零位移 jump」。生产 SpringTrail.setTarget 首帧是吸附（不 jump）。
  // 为了两边初始状态逐位一致：先推进一个 dt=0 的循环把 jumped 消耗掉。
  cursor.updateLoop(false, true);
  fills.length = 0;   // 初始化帧不计入输出

  // 7) 逐帧驱动
  const out = ['frame,t_ms,x0,y0,x1,y1,x2,y2,x3,y3'];
  let lastLeft = first.left, lastTop = first.top, lastW = first.w, lastH = first.h;
  for (let i = 1; i < frames.length; i++) {
    const f = frames[i];
    nowMs = f.tMs;
    if (f.w !== lastW || f.h !== lastH) { cursor.updateSize(f.w, f.h); lastW = f.w; lastH = f.h; }
    if (f.left !== lastLeft || f.top !== lastTop) {
      cursor.move(f.left, f.top);
      lastLeft = f.left; lastTop = f.top;
    }
    const before = fills.length;
    cursor.updateLoop(f.scrolling === 1, true);
    if (fills.length !== before + 1) die('第 ' + f.frame + ' 帧 fill 次数异常：' + (fills.length - before));
    const q = fills[fills.length - 1];
    out.push([f.frame, f.tMs, ...q.flat()].join(','));
  }
  if (fs.existsSync(opts.out)) die('输出已存在，不覆盖：' + opts.out);
  fs.writeFileSync(opts.out, out.join('\n') + '\n', 'utf8');
  console.log('UPSTREAM-ORACLE RESULT: OK frames=' + (frames.length - 1) + ' out=' + opts.out);
}

main();