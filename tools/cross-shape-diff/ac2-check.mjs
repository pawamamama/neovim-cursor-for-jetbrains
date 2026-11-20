#!/usr/bin/env node
// ac2-check.mjs —— AC-2 首帧闭式解手算对照（2026-11-20，时间轴对账阶段 1）。
//
// 只读帧文件 + 上游对照器输出，不调用任何生产代码：
//   1. 在帧文件里找第一帧目标变化（跳变帧）；
//   2. 按上游 neovide-cursor.js 的 DampedSpring 闭式解，用 dt 与四角时长
//      手算跳变帧的四角位置（跳变前静止 => position=新 dest−旧 dest, velocity=0）；
//   3. 与 upstream.csv 同帧四角（减 --offset）逐角比较。
//
// 上游公式（neovide-cursor.js:156-168）：
//   o = 4 / animationLength
//   a = position; b = position*o + velocity; c = exp(-o*dt)
//   position' = (a + b*dt) * c
//   cp = dest - position'
//
// 用法：
//   node tools\cross-shape-diff\ac2-check.mjs --frames <帧文件.csv> --upstream <上游输出.csv> `
//        [--offset 1000] [--dur 20,100,72,20]
//
// 失败打印原因并非零退出。

import fs from 'node:fs';

function die(msg) {
  console.error('AC2-CHECK FAILED: ' + msg);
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

function main() {
  const opts = parseArgs(process.argv.slice(2));
  if (!opts.frames || !opts.upstream) die('用法：--frames <帧文件> --upstream <上游输出>');
  const offset = Number(opts.offset || 1000);
  const dur = (opts.dur || '20,100,72,20').split(',').map(Number);
  if (dur.length !== 4 || dur.some((v) => !(v > 0))) die('--dur 需要 4 个正数（毫秒）');

  const frames = loadCsv(opts.frames);
  const up = loadCsv(opts.upstream);
  const upByFrame = new Map(up.map((r) => [Number(r.frame), r]));

  // 找第一帧目标变化
  let jumpIdx = -1;
  for (let i = 1; i < frames.length; i++) {
    const a = frames[i - 1], b = frames[i];
    if (a.target_left !== b.target_left || a.target_top !== b.target_top
        || a.width !== b.width || a.height !== b.height) {
      jumpIdx = i;
      break;
    }
  }
  if (jumpIdx < 0) die('帧文件里没有目标变化帧');
  const prev = frames[jumpIdx - 1];
  const cur = frames[jumpIdx];
  const dt = (Number(cur.t_ms) - Number(prev.t_ms)) / 1000.0;
  if (!(dt > 0)) die('跳变帧 dt 非正');

  const oldW = Number(prev.width), oldH = Number(prev.height);
  const newW = Number(cur.width), newH = Number(cur.height);
  const oldCx = Number(prev.target_left) + oldW / 2 - offset;
  const oldCy = Number(prev.target_top) + oldH / 2 - offset;
  const newCx = Number(cur.target_left) + newW / 2 - offset;
  const newCy = Number(cur.target_top) + newH / 2 - offset;
  const rp = [[-0.5, -0.5], [0.5, -0.5], [0.5, 0.5], [-0.5, 0.5]]; // TL,TR,BR,BL

  const u = upByFrame.get(Number(cur.frame));
  if (!u) die('上游输出缺 frame ' + cur.frame);
  const upCorners = [0, 1, 2, 3].map((i) => [
    Number(u['x' + i]) - offset,
    Number(u['y' + i]) - offset,
  ]);

  console.log('跳变帧 frame=' + cur.frame + ' t=' + cur.t_ms + 'ms dt=' + dt.toFixed(9) + 's'
      + ' oldC=(' + oldCx.toFixed(3) + ',' + oldCy.toFixed(3) + ')'
      + ' newC=(' + newCx.toFixed(3) + ',' + newCy.toFixed(3) + ')'
      + ' dim=' + newW + 'x' + newH + ' dur=' + dur.join('/') + 'ms');

  let maxDiff = 0;
  for (let i = 0; i < 4; i++) {
    const len = dur[i] / 1000.0;
    const destX = newCx + rp[i][0] * newW;
    const destY = newCy + rp[i][1] * newH;
    const oldX = oldCx + rp[i][0] * oldW;
    const oldY = oldCy + rp[i][1] * oldH;
    const px = destX - oldX;
    const py = destY - oldY;
    const o = 4.0 / len;
    const c = Math.exp(-o * dt);
    const nx = (px + px * o * dt) * c;
    const ny = (py + py * o * dt) * c;
    const cx = destX - nx;
    const cy = destY - ny;
    const dx = cx - upCorners[i][0];
    const dy = cy - upCorners[i][1];
    maxDiff = Math.max(maxDiff, Math.abs(dx), Math.abs(dy));
    console.log('  corner ' + 'TLTRBRBL'.slice(i * 2, i * 2 + 2)
        + ' hand=(' + cx.toFixed(6) + ',' + cy.toFixed(6) + ')'
        + ' upstream=(' + upCorners[i][0].toFixed(6) + ',' + upCorners[i][1].toFixed(6) + ')'
        + ' d=(' + dx.toExponential(3) + ',' + dy.toExponential(3) + ')');
  }
  console.log('AC2-CHECK RESULT: maxDiff=' + maxDiff.toExponential(6) + 'px');
  if (!(maxDiff < 1e-6)) {
    die('手算与上游首帧差超过 1e-6px');
  }
}

main();
