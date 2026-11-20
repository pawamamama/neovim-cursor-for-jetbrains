#!/usr/bin/env node
// raf-grid.mjs —— 实机 tick 目标序列 → 等间隔 rAF 网格帧文件（2026-11-20，时间轴对账阶段 1）。
//
// 与 .scratch/cross-shape-diff/real-replay.mjs 的区别：
//   real-replay 把每个 tick 的 start_ns 当作一帧喂给上游（M-1：上游 dt 变成
//   「本机 tick 间隔」，含空闲与 EDT 等待）；
//   本工具按 --raf-hz 生成等间隔网格，目标按 start_ns 采样保持（PROMPT §3.1.2），
//   上游 updateLoop 的 dt 于是 = 网格间隔（默认 240 Hz → 4.1667 ms）。
//
// 用法（PowerShell 7，仓库根）：
//   node tools\cross-shape-diff\raf-grid.mjs --dir <rec 目录> --start <tick_seq> [--end <tick_seq>] `
//        [--raf-hz 240] [--tail-ms 500] [--offset 1000] [--scroll none|infer] --out <帧文件.csv>
//
// 输出：frame,t_ms,target_left,target_top,width,height[,scrolling]
//   * 第一行 frame 0 / t=0 是初始行（对照器用它做无动画初始化）；
//   * 坐标整体加 --offset（默认 1000），避让上游「x<=0 && y<=0 忽略」规则；
//   * --scroll infer 时输出第 7 列，否则 6 列。
//
// --scroll infer 的推断规则（**推断，不是实测**）：
//   相邻 tick 的 target_cy 变化 > 0.5px 且 current_line 不变（差 < 1e-9）
//   → 记为一次滚动事件，[t, t+100ms] 内网格格 scrolling=1。
//   schema=2 不能直接观测 Monaco 的 DOM scroll 事件；本规则只覆盖
//   「逻辑光标位置不变而目标 y 平移」的区段，其余一律不标。
//
// 任何失败打印原因并非零退出；--out 已存在时失败不覆盖。

import fs from 'node:fs';
import path from 'node:path';

function die(msg) {
  console.error('RAF-GRID FAILED: ' + msg);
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

function loadCsv(file) {
  const text = fs.readFileSync(file, 'utf8').trim();
  if (!text) die('空 CSV：' + file);
  const lines = text.split(/\r?\n/);
  const head = lines.shift().split(',');
  return lines.map((l) => {
    const v = l.split(',');
    const o = {};
    head.forEach((h, i) => { o[h] = v[i]; });
    return o;
  });
}

function requireOpt(opts, key) {
  const v = opts[key];
  if (v === undefined || v === '') die('缺少 --' + key);
  return v;
}

function findDetail(dir, name) {
  const hit = fs.readdirSync(dir)
      .find((x) => x.includes('detail-' + name) && x.endsWith('.csv'));
  if (!hit) die('目录里找不到 detail-' + name + '.csv：' + dir);
  return path.join(dir, hit);
}

function main() {
  const opts = parseArgs(process.argv.slice(2));
  const dir = requireOpt(opts, 'dir');
  const out = requireOpt(opts, 'out');
  const startTick = Number(requireOpt(opts, 'start'));
  const rafHz = Number(opts['raf-hz'] || 240);
  const tailMs = Number(opts['tail-ms'] || 500);
  const offset = Number(opts['offset'] || 1000);
  const scrollMode = opts.scroll || 'none';
  if (!Number.isFinite(startTick)) die('--start 不是数字');
  if (!Number.isFinite(rafHz) || rafHz <= 0) die('--raf-hz 必须 > 0');
  if (opts.scroll && scrollMode !== 'none' && scrollMode !== 'infer') {
    die('--scroll 只能是 none / infer');
  }
  if (fs.existsSync(out)) die('输出已存在，不覆盖：' + out);

  const ticks = loadCsv(findDetail(dir, 'ticks'));
  const trails = loadCsv(findDetail(dir, 'trails'));
  const tickBySeq = new Map(ticks.map((t) => [Number(t.tick_seq), t]));
  const tickNums = [...tickBySeq.keys()].sort((a, b) => a - b);
  const startIdx = tickNums.indexOf(startTick);
  if (startIdx < 0) die('找不到起始 tick：' + startTick);

  // 每个 tick 的 trail 0 目标行；缺失即报错（不静默用相邻值顶替）
  const rowByTick = new Map();
  for (const r of trails) {
    if (r.trail_ordinal === '0') rowByTick.set(Number(r.tick_seq), r);
  }
  const endArg = opts.end === undefined ? tickNums[tickNums.length - 1] : Number(opts.end);
  const endIdx = tickNums.indexOf(endArg);
  if (endIdx < 0) die('找不到结束 tick：' + endArg);
  if (endIdx < startIdx) die('--end 在 --start 之前');

  const used = tickNums.slice(startIdx, endIdx + 1);
  const baseNs = Number(tickBySeq.get(startTick).start_ns);
  const samples = used.map((seq) => {
    const r = rowByTick.get(seq);
    if (!r) die('tick ' + seq + ' 没有 trail_ordinal=0 的行');
    const t = tickBySeq.get(seq);
    return {
      seq,
      relMs: (Number(t.start_ns) - baseNs) / 1e6,
      cx: Number(r.target_cx),
      cy: Number(r.target_cy),
      w: Number(r.target_w),
      h: Number(r.target_h),
      line: Number(r.current_line),
    };
  });

  // 滚动事件（推断）：目标 y 平移但逻辑行不变
  const scrollWindows = [];
  if (scrollMode === 'infer') {
    for (let i = 1; i < samples.length; i++) {
      const a = samples[i - 1], b = samples[i];
      const dy = Math.abs(b.cy - a.cy);
      const dl = Math.abs(b.line - a.line);
      if (dy > 0.5 && dl < 1e-9) {
        scrollWindows.push([b.relMs, b.relMs + 100.0]);
      }
    }
  }
  const inScroll = (ms) => scrollWindows.some(([a, b]) => ms >= a - 1e-9 && ms <= b + 1e-9);

  const stepMs = 1000.0 / rafHz;
  const endMs = samples[samples.length - 1].relMs + tailMs;
  const lines = [];
  const withScroll = scrollMode === 'infer';
  lines.push('frame,t_ms,target_left,target_top,width,height' + (withScroll ? ',scrolling' : ''));

  let frame = 0;
  let si = 0;
  for (let t = 0; t <= endMs + 1e-9; t += stepMs) {
    // 采样保持：start_ns <= 该格时刻的最后一个 tick
    while (si + 1 < samples.length && samples[si + 1].relMs <= t + 1e-9) si++;
    const s = samples[si];
    const left = s.cx - s.w / 2 + offset;
    const top = s.cy - s.h / 2 + offset;
    if (!(left > 0) || !(top > 0)) {
      die('坐标加偏移后仍 <= 0（上游会忽略）：tick ' + s.seq + ' left=' + left + ' top=' + top);
    }
    const cols = [
      frame,
      t.toFixed(9),
      left.toFixed(3),
      top.toFixed(3),
      s.w,
      s.h,
    ];
    if (withScroll) cols.push(inScroll(t) ? 1 : 0);
    lines.push(cols.join(','));
    frame++;
  }

  fs.mkdirSync(path.dirname(out), { recursive: true });
  fs.writeFileSync(out, lines.join('\n') + '\n', 'utf8');
  console.log('RAF-GRID RESULT: OK ticks=' + used.length + ' frames=' + frame
      + ' rafHz=' + rafHz + ' scrollWindows=' + scrollWindows.length + ' out=' + out);
  if (scrollWindows.length > 0) {
    const preview = scrollWindows.slice(0, 12)
        .map(([a, b]) => '[' + a.toFixed(1) + ',' + b.toFixed(1) + ']').join(' ');
    console.log('scroll windows (ms): ' + preview + (scrollWindows.length > 12 ? ' ...' : ''));
  }
}

main();
