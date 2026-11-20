#!/usr/bin/env node
// timeline-metrics.mjs —— 时间轴对账 M1–M4（2026-11-20，阶段 2/3）。
//
// 对每个输入，在统一时间轴上比较五路：
//   U-S0（240Hz rAF 网格）/ U-S1（240Hz + 滚动窗口推断）/ P-old / P-clk / P-real。
// P-clk 用 paint 后的几何（px*）；P-real 用实机 detail-trails 的 tick 几何；
// U 的四角减 --offset（帧文件里加过的整体偏移）。
//
// 指标口径（写进 REPORT）：
//   M1 首帧几何：以 U 的第一个目标变化格为 t0，取其后 12 个 240Hz 格（≈50ms），
//      每格按「t_i <= t 的最后一行」采样保持；输出 w/h/左斜/右斜。
//   M2 时间滞后：P-old / P-clk 读 TimelineReplay 的 lag_ms（墙钟 − Σ消费模拟时间）；
//      U 恒 0（等间隔网格且 dt <= 1/30）；P-real 无此字段，标 NA。
//   M3 拖选纵向跨度：窗口内四角 h 峰值（px）与换算行数（/33px，实机 target_h）。
//   M4 挂尾时长：outview 从 t0 起高度持续 >100px 的毫秒数（最后一帧 >100 的时刻 − t0）。
//
// 用法：
//   node tools\cross-shape-diff\timeline-metrics.mjs --inputs <inputs-v2.json> `
//        --runs <runs> --runs-v2 <runs-v2> --rec-root <cross-shape-diff> --out <目录>
//
// 失败打印原因并非零退出；输出已存在时失败不覆盖。

import fs from 'node:fs';
import path from 'node:path';

function die(msg) {
  console.error('TIMELINE-METRICS FAILED: ' + msg);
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

function findDetail(dir, name) {
  const hit = fs.readdirSync(dir)
      .find((x) => x.includes('detail-' + name) && x.endsWith('.csv'));
  if (!hit) die('目录里找不到 detail-' + name + '.csv：' + dir);
  return path.join(dir, hit);
}

function ang(dx, dy) {
  return Math.abs(dx) < 1e-9 && Math.abs(dy) < 1e-9
      ? 0 : Math.atan2(dx, Math.abs(dy)) * 180 / Math.PI;
}

function shape(g) {
  const xs = [g[0], g[2], g[4], g[6]];
  const ys = [g[1], g[3], g[5], g[7]];
  return {
    w: Math.max(...xs) - Math.min(...xs),
    h: Math.max(...ys) - Math.min(...ys),
    L: ang(g[6] - g[0], g[7] - g[1]),
    R: ang(g[4] - g[2], g[5] - g[3]),
  };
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

function maxLag(rows, fromT, toT) {
  let max = 0;
  for (const r of rows) {
    const t = Number(r.wall_ms);
    if (t >= fromT - 1e-9 && t <= toT + 1e-9) {
      max = Math.max(max, Math.abs(Number(r.lag_ms)));
    }
  }
  return max;
}

function main() {
  const opts = parseArgs(process.argv.slice(2));
  const inputsPath = opts.inputs;
  const runs = opts.runs;
  const runsV2 = opts['runs-v2'];
  const runsV3 = opts['runs-v3'] || runs;
  const recRoot = opts['rec-root'] || '.scratch/cross-shape-diff';
  const outDir = opts.out;
  const offset = Number(opts.offset || 1000);
  if (!inputsPath || !runs || !runsV2 || !outDir) {
    die('用法：--inputs <json> --runs <dir> --runs-v2 <dir> --out <dir>');
  }
  const inputs = JSON.parse(fs.readFileSync(inputsPath, 'utf8'));
  fs.mkdirSync(outDir, { recursive: true });
  const geoKeys = ['x0', 'y0', 'x1', 'y1', 'x2', 'y2', 'x3', 'y3'];
  const paintKeys = ['px0', 'py0', 'px1', 'py1', 'px2', 'py2', 'px3', 'py3'];

  const m1 = ['label,k,t_ms,source,w,h,L,R'];
  const m2 = ['label,source,lag_max_ms,window_note'];
  const m3 = ['label,source,peak_h_px,peak_h_lines,peak_t_ms'];
  const m4 = ['label,source,duration_ms,t0_ms,note'];

  for (const inp of inputs) {
    const baseDir = (inp.label.startsWith('enter-') || inp.label.startsWith('R1-enter-'))
        ? runsV3
        : (inp.label.startsWith('drag-') || inp.label.startsWith('outview-'))
            ? runsV2 : runs;
    const runDir = path.join(baseDir, inp.label);
    const ticks = loadCsv(path.join(runDir, 'ticks.csv'));
    const pOld = loadCsv(path.join(runDir, 'p-old.csv'));
    const pClk = loadCsv(path.join(runDir, 'p-clk.csv'));
    const u240f = loadCsv(path.join(runDir, 'u-240-frames.csv'));
    const u240 = loadCsv(path.join(runDir, 'u-240-upstream.csv'));
    const u240s1 = loadCsv(path.join(runDir, 'u-240-s1-upstream.csv'));

    const realTrails = loadCsv(findDetail(inp.dir, 'trails'));
    const realTicks = loadCsv(findDetail(inp.dir, 'ticks'));
    const realTickBySeq = new Map(realTicks.map((t) => [Number(t.tick_seq), t]));
    const baseNs = Number(realTickBySeq.get(inp.startTick).start_ns);
    const realRows = realTrails
        .filter((r) => r.trail_ordinal === '0'
            && Number(r.tick_seq) >= inp.startTick && Number(r.tick_seq) <= inp.endTick)
        .map((r) => ({
          ...r,
          t_ms: (Number(realTickBySeq.get(Number(r.tick_seq)).start_ns) - baseNs) / 1e6,
        }));

    const samplers = {
      'U-S0': sampler(u240, 't_ms', geoKeys, offset),
      'U-S1': sampler(u240s1, 't_ms', geoKeys, offset),
      'P-old': sampler(pOld, 'wall_ms', geoKeys, 0),
      'P-clk': sampler(pClk, 'wall_ms', paintKeys, 0),
      'P-real': sampler(realRows, 't_ms', geoKeys, 0),
    };
    const tickWall = new Map(ticks.map((t) => [Number(t.tick_seq), Number(t.wall_ms)]));

    // ---------- M1 ----------
    if (inp.label.startsWith('enter-') || inp.label === 'outview-217-222'
        || inp.label.startsWith('R1-enter-')) {
      const jumpTick = inp.jumpTick;
      if (jumpTick === null || jumpTick === undefined) die(inp.label + ' 缺 jumpTick');
      // U 的第一个目标变化格
      let ji = -1;
      for (let i = 1; i < u240f.length; i++) {
        const a = u240f[i - 1], b = u240f[i];
        if (a.target_left !== b.target_left || a.target_top !== b.target_top
            || a.width !== b.width || a.height !== b.height) { ji = i; break; }
      }
      if (ji < 0) die(inp.label + ' U 帧文件没有目标变化');
      const t0 = Number(u240f[ji].t_ms);
      for (let k = 0; k < 12; k++) {
        const t = t0 + k * (1000 / 240);
        for (const [name, s] of Object.entries(samplers)) {
          const sh = shape(s(t));
          m1.push([inp.label, k, t.toFixed(3), name,
            sh.w.toFixed(3), sh.h.toFixed(3), sh.L.toFixed(3), sh.R.toFixed(3)].join(','));
        }
      }
    }

    // ---------- M2 ----------
    {
      const endT = Number(ticks[ticks.length - 1].wall_ms);
      let from = 0;
      if (inp.jumpTick !== null && inp.jumpTick !== undefined && tickWall.has(inp.jumpTick)) {
        from = tickWall.get(inp.jumpTick);
      }
      const note = '窗口 [' + from.toFixed(1) + ',' + endT.toFixed(1) + ']ms';
      m2.push([inp.label, 'P-old', maxLag(pOld, from, endT).toFixed(6), note].join(','));
      m2.push([inp.label, 'P-clk', maxLag(pClk, from, endT).toFixed(6), note].join(','));
      m2.push([inp.label, 'U-S0', '0.000000', '等间隔网格 dt<=1/30'].join(','));
      m2.push([inp.label, 'U-S1', '0.000000', '等间隔网格 dt<=1/30'].join(','));
      m2.push([inp.label, 'P-real', 'NA', '实机无模拟时间字段'].join(','));
    }

    // ---------- M3 ----------
    if (inp.label.startsWith('drag-')) {
      const lineH = Number(ticks[0].h);
      for (const [name, s] of Object.entries(samplers)) {
        let peak = 0, peakT = 0;
        const tEnd = Number(ticks[ticks.length - 1].wall_ms);
        const step = 1.0; // 1ms 采样
        for (let t = 0; t <= tEnd; t += step) {
          const sh = shape(s(t));
          if (sh.h > peak) { peak = sh.h; peakT = t; }
        }
        m3.push([inp.label, name, peak.toFixed(3), (peak / lineH).toFixed(3),
          peakT.toFixed(1)].join(','));
      }
    }

    // ---------- M4 ----------
    if (inp.label === 'outview-217-222') {
      let t0 = 0;
      if (inp.jumpTick !== null && tickWall.has(inp.jumpTick)) t0 = tickWall.get(inp.jumpTick);
      const tEnd = Number(ticks[ticks.length - 1].wall_ms);
      const series = [
        ['U-S0', u240, 't_ms', geoKeys, offset],
        ['U-S1', u240s1, 't_ms', geoKeys, offset],
        ['P-old', pOld, 'wall_ms', geoKeys, 0],
        ['P-clk', pClk, 'wall_ms', paintKeys, 0],
        ['P-real', realRows, 't_ms', geoKeys, 0],
      ];
      for (const [name, rowsIn, tKey, keys, off] of series) {
        const rows = rowsIn
            .filter((r) => Number(r[tKey]) >= t0 - 1e-9 && Number(r[tKey]) <= tEnd + 1e-9)
            .sort((a, b) => Number(a[tKey]) - Number(b[tKey]));
        let lastOver = null;
        for (const r of rows) {
          const g = keys.map((k) => Number(r[k]) - off);
          if (shape(g).h > 100) lastOver = Number(r[tKey]);
        }
        if (lastOver === null) {
          m4.push([inp.label, name, '0.000', t0.toFixed(3), '从未 >100px'].join(','));
        } else {
          m4.push([inp.label, name, (lastOver - t0).toFixed(3), t0.toFixed(3),
            '最后一行 h>100 的时刻 − t0（各路原始采样）'].join(','));
        }
      }
    }
  }

  for (const [name, rows] of [['m1.csv', m1], ['m2.csv', m2], ['m3.csv', m3], ['m4.csv', m4]]) {
    const p = path.join(outDir, name);
    if (fs.existsSync(p)) die('输出已存在，不覆盖：' + p);
    fs.writeFileSync(p, rows.join('\n') + '\n', 'utf8');
  }
  console.log('TIMELINE-METRICS RESULT: OK inputs=' + inputs.length + ' out=' + outDir);
}

main();
