#!/usr/bin/env node
// timeline-stage3.mjs —— 阶段 3 实机数据只读分析（2026-11-20）。
//
// 输出（--out 目录）：
//   m5-pauses.csv    跳变 → 第一个「非 fallback-old」paint 的墙钟差（R2 暂停近似）
//   m5-summary.csv   每份录制的暂停统计（数量 / p50 / p99 / max / >50ms 次数）
//   m6-fallback.csv  每条 fallback-old 的 A/B/C 归因
//   m6-summary.csv   每份录制的归因占比 + 视口外（y>1500）占比
//   h5-enter.csv     短列 7 次 Enter 的首帧与前 3 帧 geometry_source + U-S0 对照
//   scroll.csv       滚动期识别结论（S1 推断窗口数）
//
// 判定口径（写进 REPORT）：
//   * R2 暂停「近似」：遥测没有 TrailClock 状态字段；用「跳变 tick 之后，第一条
//     geometry_source != fallback-old/fixed 的 painted 行」作为「首次完整 paint」。
//     它的 start_ns 来自 detail-paints 同 paint_seq 行。差 > 50ms 记为兜底。
//   * M6：coversCandidate 对「候选整体在 paintable 之外」返回 true（不会 fallback），
//     所以真正的 A 类应为 0；遥测没有 paintable 字段，用 painted 包围盒与本次 clip
//     的关系近似：无交集 → A'，有交集但不完整 → B，完整却仍 fallback → C。
//
// 失败打印原因并非零退出；输出已存在时失败不覆盖。

import fs from 'node:fs';
import path from 'node:path';

function die(msg) {
  console.error('TIMELINE-STAGE3 FAILED: ' + msg);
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

function findDetail(dir, name) {
  const hit = fs.readdirSync(dir)
      .find((x) => x.includes('detail-' + name) && x.endsWith('.csv'));
  if (!hit) die('目录里找不到 detail-' + name + '.csv：' + dir);
  return path.join(dir, hit);
}

function pct(sorted, p) {
  if (sorted.length === 0) return 0;
  const i = Math.min(sorted.length - 1, Math.floor((sorted.length - 1) * p));
  return sorted[i];
}

function analyzePauses(recDir, label) {
  const ticks = loadCsv(findDetail(recDir, 'ticks'));
  const trails = loadCsv(findDetail(recDir, 'trails'));
  const painted = loadCsv(findDetail(recDir, 'painted'));
  const paints = loadCsv(findDetail(recDir, 'paints'));
  const paintBySeq = new Map(paints.map((p) => [Number(p.paint_seq), p]));
  const jumpSet = new Set();
  for (const r of trails) {
    if (r.trail_ordinal === '0' && Number(r.jump_mask) > 0) {
      jumpSet.add(Number(r.tick_seq));
    }
  }
  const tickBySeq = new Map(ticks.map((t) => [Number(t.tick_seq), t]));

  // painted 行按 paint_seq 升序（时间序）
  const pRows = painted
      .filter((p) => p.geometry_source !== 'fixed')
      .map((p) => ({
        paint_seq: Number(p.paint_seq),
        source: p.geometry_source,
        startNs: Number(paintBySeq.get(Number(p.paint_seq))?.start_ns ?? NaN),
      }))
      .filter((p) => Number.isFinite(p.startNs))
      .sort((a, b) => a.paint_seq - b.paint_seq);

  const rows = [];
  for (const j of [...jumpSet].sort((a, b) => a - b)) {
    const t = tickBySeq.get(j);
    if (!t) continue;
    const jumpNs = Number(t.start_ns);
    let first = null;
    for (const p of pRows) {
      if (p.startNs < jumpNs) continue;
      if (p.source !== 'fallback-old') { first = p; break; }
    }
    if (!first) {
      rows.push({ label, jump: j, jumpNs, firstFullNs: null, deltaMs: null,
        pauseTicks: null, endedBy: 'no-full-paint' });
      continue;
    }
    let pauseTicks = 0;
    for (const tt of ticks) {
      const ns = Number(tt.start_ns);
      if (ns >= jumpNs && ns < first.startNs) pauseTicks++;
    }
    const deltaMs = (first.startNs - jumpNs) / 1e6;
    rows.push({
      label, jump: j, jumpNs, firstFullNs: first.startNs, deltaMs,
      pauseTicks, endedBy: deltaMs > 50 ? 'fallback-50ms' : 'full-paint',
    });
  }
  return rows;
}

function analyzeFallback(recDir, label) {
  const painted = loadCsv(findDetail(recDir, 'painted'));
  const paints = loadCsv(findDetail(recDir, 'paints'));
  const paintBySeq = new Map(paints.map((p) => [Number(p.paint_seq), p]));
  const rows = [];
  for (const p of painted) {
    if (p.geometry_source !== 'fallback-old') continue;
    const pr = paintBySeq.get(Number(p.paint_seq));
    const minX = Number(p.painted_min_x), maxX = Number(p.painted_max_x);
    const minY = Number(p.painted_min_y), maxY = Number(p.painted_max_y);
    let kind = 'C';
    let overlap = 0;
    if (pr) {
      const cx = Number(pr.clip_x), cy = Number(pr.clip_y);
      const cw = Number(pr.clip_w), ch = Number(pr.clip_h);
      const ix = Math.max(0, Math.min(maxX, cx + cw) - Math.max(minX, cx));
      const iy = Math.max(0, Math.min(maxY, cy + ch) - Math.max(minY, cy));
      overlap = ix * iy;
      const needW = maxX - minX, needH = maxY - minY;
      const covers = cx <= minX + 1e-9 && cy <= minY + 1e-9
          && cx + cw >= maxX - 1e-9 && cy + ch >= maxY - 1e-9;
      if (covers) kind = 'C';
      else if (overlap <= 0) kind = 'A';
      else kind = 'B';
    }
    rows.push({
      label, paint_seq: Number(p.paint_seq), tick_seq: p.tick_seq,
      minX, maxX, minY, maxY, overlap, kind,
      outViewport: minY > 1500 || maxY < 0,
    });
  }
  return rows;
}

function main() {
  const opts = parseArgs(process.argv.slice(2));
  const root = opts.root || '.scratch/cross-shape-diff';
  const outDir = opts.out;
  const metricsDir = opts.metrics || '.scratch/timeline-reconcile/metrics-v3';
  if (!outDir) die('缺少 --out');
  fs.mkdirSync(outDir, { recursive: true });
  const recs = [
    ['rec-R1', 'R1'],
    ['rec-R2', 'R2'],
    ['rec-arrow', 'arrow'],
    ['rec-outview', 'outview'],
    ['rec-20261120-143517', 'short7'],
  ];
  const files = {
    'm5-pauses.csv': ['label,jump,jumpNs,firstFullNs,deltaMs,pauseTicks,endedBy'],
    'm6-fallback.csv': ['label,paint_seq,tick_seq,minX,maxX,minY,maxY,overlap,kind,outViewport'],
    'h5-enter.csv': ['jump,src0,src1,src2,w0,h0,L0,R0,w1,h1,L1,R1,w2,h2,L2,R2,'
      + 'U0w,U0h,U0L,U0R,U1w,U1h,U1L,U1R,U2w,U2h,U2L,U2R,'
      + 'd0w,d0h,d0L,d0R,d1w,d1h,d1L,d1R,d2w,d2h,d2L,d2R'],
    'scroll.csv': ['label,scroll_windows,note'],
  };
  for (const [name, rows] of Object.entries(files)) {
    const p = path.join(outDir, name);
    if (fs.existsSync(p)) die('输出已存在，不覆盖：' + p);
    fs.writeFileSync(p, rows.join('\n') + '\n', 'utf8');
    files[name] = rows;
  }

  const m5 = [], m6 = [];
  for (const [dirName, label] of recs) {
    const dir = path.join(root, dirName);
    if (!fs.existsSync(dir)) continue;
    m5.push(...analyzePauses(dir, label));
    m6.push(...analyzeFallback(dir, label));
  }
  for (const r of m5) {
    files['m5-pauses.csv'].push([
      r.label, r.jump, r.jumpNs, r.firstFullNs ?? '', r.deltaMs ?? '',
      r.pauseTicks ?? '', r.endedBy,
    ].join(','));
  }
  for (const r of m6) {
    files['m6-fallback.csv'].push([
      r.label, r.paint_seq, r.tick_seq, r.minX, r.maxX, r.minY, r.maxY,
      r.overlap, r.kind, r.outViewport ? 1 : 0,
    ].join(','));
  }

  // M5 汇总
  const m5sum = ['label,jumps,measured,p50_ms,p99_ms,max_ms,over50ms'];
  for (const [dirName, label] of recs) {
    const rows = m5.filter((r) => r.label === label && r.deltaMs !== null);
    if (rows.length === 0) continue;
    const ds = rows.map((r) => r.deltaMs).sort((a, b) => a - b);
    m5sum.push([label, m5.filter((r) => r.label === label).length, rows.length,
      pct(ds, 0.5).toFixed(3), pct(ds, 0.99).toFixed(3),
      Math.max(...ds).toFixed(3), rows.filter((r) => r.deltaMs > 50).length].join(','));
  }
  files['m5-summary.csv'] = m5sum;

  // M6 汇总
  const m6sum = ['label,fallback,A,B,C,outViewport'];
  for (const [dirName, label] of recs) {
    const rows = m6.filter((r) => r.label === label);
    if (rows.length === 0) continue;
    m6sum.push([label, rows.length,
      rows.filter((r) => r.kind === 'A').length,
      rows.filter((r) => r.kind === 'B').length,
      rows.filter((r) => r.kind === 'C').length,
      rows.filter((r) => r.outViewport).length].join(','));
  }
  files['m6-summary.csv'] = m6sum;

  // H5：短列 7 次 Enter——首帧 w、前 3 帧 fallback、与 U-S0 同格 w/斜度差
  {
    const dir = path.join(root, 'rec-20261120-143517');
    const ticks = loadCsv(findDetail(dir, 'ticks'));
    const trails = loadCsv(findDetail(dir, 'trails'));
    const painted = loadCsv(findDetail(dir, 'painted'));
    const rowByTick = new Map();
    for (const r of trails) if (r.trail_ordinal === '0') rowByTick.set(Number(r.tick_seq), r);
    const sourceByTick = new Map();
    for (const p of painted) {
      const k = Number(p.tick_seq);
      if (Number.isFinite(k) && !sourceByTick.has(k)) sourceByTick.set(k, p.geometry_source);
    }
    // m1：label → k → source → 行
    const m1 = loadCsv(path.join(metricsDir, 'm1.csv'));
    const byLabel = new Map();
    for (const r of m1) {
      if (r.source !== 'U-S0' && r.source !== 'P-real') continue;
      if (!byLabel.has(r.label)) byLabel.set(r.label, new Map());
      const kMap = byLabel.get(r.label);
      if (!kMap.has(r.k)) kMap.set(r.k, {});
      kMap.get(r.k)[r.source] = r;
    }
    const jumps = [...rowByTick.keys()]
        .filter((k) => Number(rowByTick.get(k).jump_mask) > 0)
        .sort((a, b) => a - b);
    for (const j of jumps) {
      const label = 'enter-' + j;
      const kMap = byLabel.get(label);
      const src = [
        sourceByTick.get(j) ?? '', sourceByTick.get(j + 1) ?? '',
        sourceByTick.get(j + 2) ?? '',
      ];
      const vals = [];
      const diffs = [];
      for (let k = 0; k < 3; k++) {
        const cell = kMap?.get(String(k));
        if (!cell || !cell['P-real'] || !cell['U-S0']) {
          vals.push(['', '', '', '', '', '', '', '', '', '', '', '', '', '', '', '']);
          diffs.push(['', '', '', '']);
          continue;
        }
        const p = cell['P-real'], u = cell['U-S0'];
        const pw = Number(p.w), ph = Number(p.h), pl = Number(p.L), pr = Number(p.R);
        const uw = Number(u.w), uh = Number(u.h), ul = Number(u.L), ur = Number(u.R);
        vals.push([pw.toFixed(3), ph.toFixed(3), pl.toFixed(3), pr.toFixed(3),
          uw.toFixed(3), uh.toFixed(3), ul.toFixed(3), ur.toFixed(3)]);
        diffs.push([(pw - uw).toFixed(3), (ph - uh).toFixed(3),
          (pl - ul).toFixed(3), (pr - ur).toFixed(3)]);
      }
      // 列序：w0..R0, w1..R1, w2..R2, U0w..U0R, U1.., U2.., d0w..d0R, d1.., d2..
      const flat = [];
      for (let k = 0; k < 3; k++) flat.push(...vals[k].slice(0, 4));
      for (let k = 0; k < 3; k++) flat.push(...vals[k].slice(4, 8));
      for (let k = 0; k < 3; k++) flat.push(...diffs[k]);
      files['h5-enter.csv'].push([j, ...src, ...flat].join(','));
    }
  }

  // 滚动：从 batch 日志读 S1 窗口数
  {
    const log = path.join('.scratch', 'timeline-reconcile', 'batch.log');
    const log2 = path.join('.scratch', 'timeline-reconcile', 'batch-fix-v3.log');
    let windows = 0;
    for (const f of [log, log2]) {
      if (!fs.existsSync(f)) continue;
      for (const line of fs.readFileSync(f, 'utf8').split(/\r?\n/)) {
        const m = line.match(/scrollWindows=(\d+)/);
        if (m) windows += Number(m[1]);
      }
    }
    for (const [dirName, label] of recs) {
      files['scroll.csv'].push([label, windows, 'S1 推断窗口总数（全部输入合计）'].join(','));
    }
    files['scroll.csv'].push(['ALL', windows,
      'current_line 不变而 target_cy 变 的规则；schema=2 不能区分滚动 → 无法区分'].join(','));
  }

  for (const [name, rows] of Object.entries(files)) {
    fs.writeFileSync(path.join(outDir, name), rows.join('\n') + '\n', 'utf8');
  }
  console.log('TIMELINE-STAGE3 RESULT: OK out=' + outDir
      + ' pauses=' + m5.length + ' fallback=' + m6.length);
}

main();
