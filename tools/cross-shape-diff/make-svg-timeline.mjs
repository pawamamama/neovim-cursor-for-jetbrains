#!/usr/bin/env node
// make-svg-timeline.mjs —— 时间轴对账三张对照图（2026-11-20，阶段 4）。
//
// 颜色约定（PROMPT §3.4.3）：
//   U-S0 蓝实线 #1f6feb / U-S1 蓝虚线 #58a6ff / P-old 紫 #a371f7 /
//   P-clk 橙 #f0883e / P-real 绿 #2ea043。
//
// 三张图：
//   1. 短列 Enter（enter-1250）跳变后前 100ms（24 个 240Hz 格）；
//   2. 拖选（drag-887-901）峰值附近 80–140ms（12 格 × 5ms）；
//   3. 越界大跳（outview-217-222）t0 后前 12 个 240Hz 格。
//
// 用法：
//   node tools\cross-shape-diff\make-svg-timeline.mjs --runs <runs> --runs-v2 <runs-v2> `
//        --rec-root <cross-shape-diff> --out-dir <figures-timeline>
//
// 输出目录已有同名文件时失败不覆盖；失败打印原因并非零退出。

import fs from 'node:fs';
import path from 'node:path';

const COLORS = {
  'U-S0': ['#1f6feb', ''],
  'U-S1': ['#58a6ff', '5,3'],
  'P-old': ['#a371f7', ''],
  'P-clk': ['#f0883e', ''],
  'P-real': ['#2ea043', ''],
};

function die(msg) {
  console.error('MAKE-SVG-TIMELINE FAILED: ' + msg);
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
  if (!fs.existsSync(file)) die('缺文件：' + file);
  const text = fs.readFileSync(file, 'utf8').trim();
  const lines = text.split(/\r?\n/);
  const head = lines.shift().split(',');
  return lines.map((l) => {
    const v = l.split(',');
    const o = {};
    head.forEach((h, i) => { o[h] = v[i]; });
    return o;
  });
}

function findDetail(dir, name) {
  const hit = fs.readdirSync(dir)
      .find((x) => x.includes('detail-' + name) && x.endsWith('.csv'));
  if (!hit) die('目录里找不到 detail-' + name + '.csv：' + dir);
  return path.join(dir, hit);
}

function sampler(rows, tKey, keys, offset) {
  const sorted = rows.slice().sort((a, b) => Number(a[tKey]) - Number(b[tKey]));
  return (t) => {
    let lo = 0, hi = sorted.length - 1, best = 0;
    while (lo <= hi) {
      const mid = (lo + hi) >> 1;
      if (Number(sorted[mid][tKey]) <= t + 1e-9) { best = mid; lo = mid + 1; }
      else { hi = mid - 1; }
    }
    const r = sorted[best];
    return keys.map((k) => Number(r[k]) - offset);
  };
}

function loadRun(runDir, recDir, startTick, endTick) {
  const geo = ['x0', 'y0', 'x1', 'y1', 'x2', 'y2', 'x3', 'y3'];
  const paint = ['px0', 'py0', 'px1', 'py1', 'px2', 'py2', 'px3', 'py3'];
  const realTrails = loadCsv(findDetail(recDir, 'trails'));
  const realTicks = loadCsv(findDetail(recDir, 'ticks'));
  const realTickBySeq = new Map(realTicks.map((t) => [Number(t.tick_seq), t]));
  const baseNs = Number(realTickBySeq.get(startTick).start_ns);
  const realRows = realTrails
      .filter((r) => r.trail_ordinal === '0'
          && Number(r.tick_seq) >= startTick && Number(r.tick_seq) <= endTick)
      .map((r) => ({
        ...r,
        t_ms: (Number(realTickBySeq.get(Number(r.tick_seq)).start_ns) - baseNs) / 1e6,
      }));
  return {
    'U-S0': sampler(loadCsv(path.join(runDir, 'u-240-upstream.csv')), 't_ms', geo, 1000),
    'U-S1': sampler(loadCsv(path.join(runDir, 'u-240-s1-upstream.csv')), 't_ms', geo, 1000),
    'P-old': sampler(loadCsv(path.join(runDir, 'p-old.csv')), 'wall_ms', geo, 0),
    'P-clk': sampler(loadCsv(path.join(runDir, 'p-clk.csv')), 'wall_ms', paint, 0),
    'P-real': sampler(realRows, 't_ms', geo, 0),
  };
}

function svgFor(title, grids, outFile) {
  const cols = 4, pad = 24, cw = 320, ch = 150;
  const rows = Math.ceil(grids.length / cols);
  let svg = `<svg xmlns="http://www.w3.org/2000/svg" width="${cols * cw + pad * 2}" `
      + `height="${rows * ch + pad * 2 + 60}" font-family="Consolas,monospace" font-size="11">\n`
      + `<rect width="100%" height="100%" fill="#0d1117"/>\n`
      + `<text x="${pad}" y="24" fill="#e6edf3" font-size="14">${title}</text>\n`
      + `<text x="${pad}" y="42" fill="#8b949e">蓝实=U-S0 · 蓝虚=U-S1 · 紫=P-old · 橙=P-clk · 绿=P-real</text>\n`;

  // 全局坐标范围
  let minX = Infinity, maxX = -Infinity, minY = Infinity, maxY = -Infinity;
  for (const g of grids) {
    for (const pts of Object.values(g.polys)) {
      for (let i = 0; i < 8; i += 2) {
        minX = Math.min(minX, pts[i]);
        maxX = Math.max(maxX, pts[i]);
        minY = Math.min(minY, pts[i + 1]);
        maxY = Math.max(maxY, pts[i + 1]);
      }
    }
  }
  const spanX = Math.max(1, maxX - minX), spanY = Math.max(1, maxY - minY);
  const sc = Math.min((cw - 50) / spanX, (ch - 55) / spanY);

  for (let n = 0; n < grids.length; n++) {
    const g = grids[n];
    const col = n % cols, row = Math.floor(n / cols);
    const ox = pad + col * cw, oy = pad + 60 + row * ch;
    svg += `\n<rect x="${ox}" y="${oy}" width="${cw - 12}" height="${ch - 12}" fill="none" stroke="#30363d"/>`;
    svg += `\n<text x="${ox + 8}" y="${oy + 16}" fill="#8b949e">f${n} · ${g.t.toFixed(1)}ms</text>`;
    for (const [name, pts] of Object.entries(g.polys)) {
      const [color, dash] = COLORS[name];
      const q = [];
      for (let i = 0; i < 8; i += 2) {
        q.push(`${(ox + 10 + (pts[i] - minX) * sc).toFixed(1)},`
            + `${(oy + 26 + (pts[i + 1] - minY) * sc).toFixed(1)}`);
      }
      svg += `\n<polygon points="${q.join(' ')}" fill="none" stroke="${color}" stroke-width="1.6"`
          + (dash ? ` stroke-dasharray="${dash}"` : '') + `/>`;
    }
  }
  svg += `\n</svg>\n`;
  if (fs.existsSync(outFile)) die('输出已存在，不覆盖：' + outFile);
  fs.mkdirSync(path.dirname(outFile), { recursive: true });
  fs.writeFileSync(outFile, svg, 'utf8');
  console.log('SVG written: ' + outFile);
}

function main() {
  const opts = parseArgs(process.argv.slice(2));
  const runs = opts.runs;
  const runsV2 = opts['runs-v2'];
  const recRoot = opts['rec-root'] || '.scratch/cross-shape-diff';
  const outDir = opts['out-dir'];
  if (!runs || !runsV2 || !outDir) die('用法：--runs <dir> --runs-v2 <dir> --out-dir <dir>');
  const outRoot = path.join(outDir, '..');

  // 1. Enter 1250：24 格 × 4.1667ms
  {
    const runDir = path.join(runs, 'enter-1250');
    const s = loadRun(runDir, path.join(recRoot, 'rec-20261120-143517'), 1230, 1250);
    const t0 = 100.0;
    const grids = [];
    for (let k = 0; k < 24; k++) {
      const t = t0 + k * (1000 / 240);
      grids.push({ t, polys: Object.fromEntries(Object.entries(s).map(([n, f]) => [n, f(t)])) });
    }
    svgFor('短列 Enter tick 1250 · 跳变后 100ms（24 × 4.167ms）', grids,
        path.join(outDir, 'enter-1250-100ms.svg'));
  }

  // 2. 拖选 887-901：80–140ms，12 格 × 5ms
  {
    const runDir = path.join(runsV2, 'drag-887-901');
    const s = loadRun(runDir, path.join(recRoot, 'rec-R2'), 886, 949);
    const grids = [];
    for (let k = 0; k < 12; k++) {
      const t = 80 + k * 5;
      grids.push({ t, polys: Object.fromEntries(Object.entries(s).map(([n, f]) => [n, f(t)])) });
    }
    svgFor('拖选 drag 887–901 · 80–140ms（12 × 5ms）', grids,
        path.join(outDir, 'drag-887-901.svg'));
  }

  // 3. 越界 outview：t0 后 12 格 × 4.1667ms
  {
    const runDir = path.join(runsV2, 'outview-217-222');
    const s = loadRun(runDir, path.join(recRoot, 'rec-outview'), 217, 329);
    const t0 = 16.667;
    const grids = [];
    for (let k = 0; k < 12; k++) {
      const t = t0 + k * (1000 / 240);
      grids.push({ t, polys: Object.fromEntries(Object.entries(s).map(([n, f]) => [n, f(t)])) });
    }
    svgFor('越界大跳 outview 218 · t0 后 50ms（12 × 4.167ms）', grids,
        path.join(outDir, 'outview-218.svg'));
  }
}

main();
