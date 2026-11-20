#!/usr/bin/env node
// m2-check.mjs —— AC-3 M2 自检（2026-11-20，阶段 1/2 交界）。
//
// 三组判据：
//   1. U（rAF 网格）：Lag = wall − Σ min(Δwall, 1/30)，应 < 0.01 ms；
//   2. P-old（update 模式、无钳制合成输入）：Lag 应 ≈ 0（< 0.01 ms）；
//   3. 人为少给 10 ms：同一输入在跳变帧把 providedDt 减 10 ms，M2 应报 10 ms（±0.1）。
// 可选再打印 P-clk（clocked 模式）的 Lag，预期 > 0（R1 的预期行为，不是判据）。
//
// 用法：
//   node tools\cross-shape-diff\m2-check.mjs --raf-frames <240Hz 帧文件> `
//        --old <p-old.csv> --short <p-old-short10.csv> [--clk <p-clk.csv>]
//
// 失败打印原因并非零退出。

import fs from 'node:fs';

function die(msg) {
  console.error('M2-CHECK FAILED: ' + msg);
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

function maxAbsLag(rows) {
  let max = 0;
  for (const r of rows) {
    const v = Math.abs(Number(r.lag_ms));
    if (v > max) max = v;
  }
  return max;
}

function main() {
  const opts = parseArgs(process.argv.slice(2));
  if (!opts['raf-frames'] || !opts.old || !opts.short) {
    die('用法：--raf-frames <帧文件> --old <csv> --short <csv> [--clk <csv>]');
  }

  // 1) U：rAF 网格的墙钟 vs 上游 dt 累计（dt = min(Δ, 1/30)）
  const frames = loadCsv(opts['raf-frames']);
  let simMs = 0, prev = Number(frames[0].t_ms), uMax = 0;
  for (let i = 1; i < frames.length; i++) {
    const t = Number(frames[i].t_ms);
    const dtMs = Math.min(t - prev, 1000.0 / 30);
    simMs += dtMs;
    uMax = Math.max(uMax, Math.abs(t - simMs));
    prev = t;
  }

  // 2) P-old 无钳制
  const oldMax = maxAbsLag(loadCsv(opts.old));
  // 3) 人为少给 10 ms
  const shortMax = maxAbsLag(loadCsv(opts.short));

  console.log('M2-CHECK: U_max_lag=' + uMax.toExponential(3) + 'ms'
      + ' P-old_max_lag=' + oldMax.toExponential(3) + 'ms'
      + ' shortfall_max_lag=' + shortMax.toFixed(6) + 'ms');
  if (opts.clk) {
    const clk = loadCsv(opts.clk);
    console.log('M2-CHECK: P-clk_max_lag=' + maxAbsLag(clk).toFixed(6) + 'ms'
        + ' (预期 > 0，R1)');
  }

  let ok = true;
  if (!(uMax < 0.01)) { console.error('FAIL: U 的 Lag 未 < 0.01ms'); ok = false; }
  if (!(oldMax < 0.01)) { console.error('FAIL: P-old 的 Lag 未 ≈ 0'); ok = false; }
  if (!(Math.abs(shortMax - 10.0) <= 0.1)) {
    console.error('FAIL: 少给 10ms 未被 M2 报出（' + shortMax + 'ms）');
    ok = false;
  }
  if (!ok) process.exit(1);
  console.log('M2-CHECK RESULT: PASS');
}

main();
