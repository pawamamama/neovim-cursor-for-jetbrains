#!/usr/bin/env node
// residue-check.mjs —— 离线「疑似残留」检测（2026-11-17，阶段 A）。
//
// 它回答的问题（PROMPT §3.1）：某次 paint 画出去的像素（含辉光的涂色包围盒 B_i），
// 是否被【后续任何一次 paint 的裁剪区】完整覆盖过？没有 → 屏幕上可能留着旧像素
//（用户说的「残影断在跨行中间」的候选机制 X7）。
//
// 输入（同一目录的 schema=2 流）：
//   --painted  <...-detail-painted.csv>   实际涂色包围盒（painted_min_x..max_y）
//   --paints   <...-detail-paints.csv>    每次 paint 的裁剪区（clip_x..clip_h）
//   --repaints <...-detail-repaints.csv>  重绘申请矩形（可选，只计行数进 summary）
//   --out      <输出目录>                 residue.csv + summary.md（已存在同名文件则失败）
//   --selftest                            合成数据自测（必残留序列必须报出；完全覆盖必须 0）
//
// 判定口径（保守，宁可多报不漏报）：
//   对每次 painted 行 i（时刻 = 对应 paints 行的 start_ns），把 B_i 减去
//   【它之后所有 paints 行的裁剪区】的并集；剩余面积 > 0 → 一次「疑似残留」。
//   部分覆盖也会擦掉被覆盖的那部分（Swing 重绘先清背景再画），所以按面积扣减。
//   持续时长 = 从 B_i 画出到「剩余部分第一次被完全覆盖」；测量结束仍未覆盖 →
//   记到测量末尾并标 never-covered。
//   位置分类：按该 trail 的 painted 行序，前 1/3 = 起点、中 1/3 = 中段、后 1/3 = 终点。
//
// 局限（写进 summary，不隐藏）：
//   * 裁剪区覆盖 ≠ 像素真被擦掉：后续 paint 画的新几何可能没盖住 B_i 的角落。
//     本算法只按裁剪区扣减，检出的是「重绘链没碰到」的部分 —— 下界证据。
//   * 编辑器自身的滚动 / 文本重绘会擦掉覆盖层像素，但那些 paint 不在本流里。
//   * 屏幕呈现 / 撕裂（X9）遥测测不到，只能录像。
//
// 任何输入错误都打印原因并非零退出（不静默）。

import fs from 'node:fs';
import path from 'node:path';

function die(msg) {
  console.error('RESIDUE-CHECK FAILED: ' + msg);
  process.exit(1);
}

function parseArgs(argv) {
  const opts = {};
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a === '--selftest') { opts.selftest = true; continue; }
    if (!a.startsWith('--')) die('未知参数：' + a);
    if (i + 1 >= argv.length) die('参数缺值：' + a);
    opts[a.slice(2)] = argv[++i];
  }
  return opts;
}

function readCsv(file) {
  let text;
  try { text = fs.readFileSync(file, 'utf8'); } catch (e) { die('读不到 ' + file + '：' + e.message); }
  const lines = text.split(/\r?\n/).filter(l => l.length > 0);
  if (lines.length < 1) die(file + ' 为空');
  const header = lines[0].split(',');
  if (header[0] !== 'schema=2') die(file + ' 不是 schema=2（首列=' + header[0] + '）');
  const cols = header.slice(1);
  const rows = [];
  for (let i = 1; i < lines.length; i++) {
    const cells = lines[i].split(',');
    if (cells.length !== header.length) die(file + ' 第 ' + (i + 1) + ' 行列数不符：' + cells.length + ' vs ' + header.length);
    const row = {};
    cols.forEach((c, k) => { row[c] = cells[k + 1]; });
    rows.push(row);
  }
  return rows;
}

function num(row, key, file) {
  const v = row[key];
  if (v === undefined || v === '') return null;
  const n = Number(v);
  if (!Number.isFinite(n)) die(file + ' 的 ' + key + ' 非有限值：' + v);
  return n;
}

// ---- 矩形集合减法：从 subject 里减去 clips 的并集，返回剩余矩形列表 ----
// 网格切分法：收集所有 x/y 边界，把 subject 切成小格，逐格判是否被任一 clip 覆盖。
function subtractRects(subject, clips) {
  const xs = new Set([subject.x1, subject.x2]);
  const ys = new Set([subject.y1, subject.y2]);
  for (const c of clips) {
    if (c.x1 > subject.x1 && c.x1 < subject.x2) xs.add(c.x1);
    if (c.x2 > subject.x1 && c.x2 < subject.x2) xs.add(c.x2);
    if (c.y1 > subject.y1 && c.y1 < subject.y2) ys.add(c.y1);
    if (c.y2 > subject.y1 && c.y2 < subject.y2) ys.add(c.y2);
  }
  const xa = [...xs].sort((a, b) => a - b);
  const ya = [...ys].sort((a, b) => a - b);
  const remaining = [];
  for (let i = 0; i + 1 < xa.length; i++) {
    for (let j = 0; j + 1 < ya.length; j++) {
      const cell = { x1: xa[i], x2: xa[i + 1], y1: ya[j], y2: ya[j + 1] };
      const cx = (cell.x1 + cell.x2) / 2, cy = (cell.y1 + cell.y2) / 2;
      let covered = false;
      for (const c of clips) {
        if (cx >= c.x1 && cx <= c.x2 && cy >= c.y1 && cy <= c.y2) { covered = true; break; }
      }
      if (!covered) remaining.push(cell);
    }
  }
  return remaining;
}

function area(rects) {
  let a = 0;
  for (const r of rects) a += (r.x2 - r.x1) * (r.y2 - r.y1);
  return a;
}

function bbox(rects) {
  let x1 = Infinity, y1 = Infinity, x2 = -Infinity, y2 = -Infinity;
  for (const r of rects) {
    x1 = Math.min(x1, r.x1); y1 = Math.min(y1, r.y1);
    x2 = Math.max(x2, r.x2); y2 = Math.max(y2, r.y2);
  }
  return { x1, y1, x2, y2 };
}

// ---- 核心检测 ----
function detectResidues(paintedRows, paintRows) {
  const paintBySeq = new Map();
  for (const p of paintRows) paintBySeq.set(p.seq, p);
  const sortedPaints = [...paintRows].sort((a, b) => a.startNs - b.startNs);
  const endNs = sortedPaints.length ? sortedPaints[sortedPaints.length - 1].startNs : 0;
  const findings = [];
  for (let i = 0; i < paintedRows.length; i++) {
    const row = paintedRows[i];
    const paint = paintBySeq.get(row.paintSeq);
    if (!paint) continue;   // 找不到对应 paint（截断等）：跳过，summary 有计数
    const B = { x1: row.minX, y1: row.minY, x2: row.maxX, y2: row.maxY };
    if (!(B.x2 > B.x1) || !(B.y2 > B.y1)) continue;
    let remaining = [B];
    let coveredAtNs = null;
    const acc = [];
    for (const p of sortedPaints) {
      if (p.startNs <= paint.startNs) continue;
      acc.push(p.clip);
      remaining = subtractRects(B, acc);
      if (remaining.length === 0) { coveredAtNs = p.startNs; break; }
    }
    if (remaining.length === 0) continue;
    findings.push({
      paintedIndex: i,
      paintSeq: row.paintSeq,
      trailOrdinal: row.trailOrdinal,
      geometrySource: row.source,
      paintedAtNs: paint.startNs,
      coveredAtNs,
      durationNs: (coveredAtNs ?? endNs) - paint.startNs,
      neverCovered: coveredAtNs === null,
      residueAreaPx2: area(remaining),
      residueBBox: bbox(remaining),
      paintedBBox: B,
    });
  }
  return { findings, endNs, unmatched: paintedRows.filter(r => !paintBySeq.has(r.paintSeq)).length };
}

function classifyPosition(findings, paintedRows) {
  const byTrail = new Map();
  paintedRows.forEach((r, i) => {
    if (!byTrail.has(r.trailOrdinal)) byTrail.set(r.trailOrdinal, []);
    byTrail.get(r.trailOrdinal).push(i);
  });
  for (const f of findings) {
    const idxs = byTrail.get(f.trailOrdinal) ?? [];
    const pos = idxs.indexOf(f.paintedIndex);
    const frac = idxs.length <= 1 ? 0 : pos / (idxs.length - 1);
    f.position = frac < 1 / 3 ? '起点' : (frac < 2 / 3 ? '中段' : '终点');
  }
  return findings;
}

function loadPainted(file) {
  return readCsv(file).map(r => ({
    paintSeq: num(r, 'paint_seq', file),
    trailOrdinal: num(r, 'trail_ordinal', file),
    source: r.geometry_source,
    minX: num(r, 'painted_min_x', file),
    minY: num(r, 'painted_min_y', file),
    maxX: num(r, 'painted_max_x', file),
    maxY: num(r, 'painted_max_y', file),
  }));
}

function loadPaints(file) {
  return readCsv(file).map(r => ({
    seq: num(r, 'paint_seq', file),
    startNs: num(r, 'start_ns', file),
    clip: {
      x1: num(r, 'clip_x', file),
      y1: num(r, 'clip_y', file),
      x2: num(r, 'clip_x', file) + num(r, 'clip_w', file),
      y2: num(r, 'clip_y', file) + num(r, 'clip_h', file),
    },
  }));
}

// ---- 自测（AC-6）----
function selftest() {
  let failures = 0;
  const t = (name, ok, detail) => {
    console.log((ok ? '  PASS  ' : '  FAIL  ') + name + '   [' + detail + ']');
    if (!ok) failures++;
  };
  // S1：必然残留 —— paint0 画 B=(100,100)-(140,160)，之后裁剪区都在别处
  const painted1 = [{ paintSeq: 0, trailOrdinal: 0, source: 'tick', minX: 100, minY: 100, maxX: 140, maxY: 160 }];
  const paints1 = [
    { seq: 0, startNs: 1000, clip: { x1: 90, y1: 90, x2: 150, y2: 170 } },
    { seq: 1, startNs: 2000, clip: { x1: 0, y1: 0, x2: 50, y2: 50 } },
    { seq: 2, startNs: 3000, clip: { x1: 0, y1: 0, x2: 50, y2: 50 } },
  ];
  const r1 = detectResidues(painted1, paints1);
  t('S1 必残留序列报出 1 次', r1.findings.length === 1, 'findings=' + r1.findings.length);
  t('S1 残留面积 = 40×60 = 2400', r1.findings[0]?.residueAreaPx2 === 2400,
      'area=' + r1.findings[0]?.residueAreaPx2);
  t('S1 never-covered 且持续到最后一次 paint', r1.findings[0]?.neverCovered === true
      && r1.findings[0]?.durationNs === 2000, 'dur=' + r1.findings[0]?.durationNs);
  // S2：完全覆盖 → 0
  const paints2 = [
    { seq: 0, startNs: 1000, clip: { x1: 90, y1: 90, x2: 150, y2: 170 } },
    { seq: 1, startNs: 2000, clip: { x1: 80, y1: 80, x2: 200, y2: 200 } },
  ];
  const r2 = detectResidues(painted1, paints2);
  t('S2 完全覆盖序列报 0', r2.findings.length === 0, 'findings=' + r2.findings.length);
  // S3：部分覆盖 → 右半边残留
  const paints3 = [
    { seq: 0, startNs: 1000, clip: { x1: 90, y1: 90, x2: 150, y2: 170 } },
    { seq: 1, startNs: 2000, clip: { x1: 100, y1: 100, x2: 120, y2: 160 } },
  ];
  const r3 = detectResidues(painted1, paints3);
  t('S3 部分覆盖：残留面积 = 20×60 = 1200', r3.findings.length === 1
      && r3.findings[0].residueAreaPx2 === 1200, 'area=' + r3.findings[0]?.residueAreaPx2);
  // S4：两次 paint 合起来完全覆盖 → 0
  const paints4 = [
    { seq: 0, startNs: 1000, clip: { x1: 90, y1: 90, x2: 150, y2: 170 } },
    { seq: 1, startNs: 2000, clip: { x1: 100, y1: 100, x2: 120, y2: 160 } },
    { seq: 2, startNs: 3000, clip: { x1: 120, y1: 100, x2: 140, y2: 160 } },
  ];
  const r4 = detectResidues(painted1, paints4);
  t('S4 两次合并覆盖报 0', r4.findings.length === 0, 'findings=' + r4.findings.length);
  // S5：位置分类（9 行全残留 → 各 3）
  const painted5 = [];
  const paints5 = [];
  for (let i = 0; i < 9; i++) {
    painted5.push({ paintSeq: i, trailOrdinal: 0, source: 'tick',
        minX: 500 + i, minY: 500, maxX: 510 + i, maxY: 520 });
    paints5.push({ seq: i, startNs: 1000 * (i + 1), clip: { x1: 0, y1: 0, x2: 10, y2: 10 } });
  }
  const r5 = classifyPosition(detectResidues(painted5, paints5).findings, painted5);
  t('S5 位置分类：起点/中段/终点各 3',
      r5.filter(f => f.position === '起点').length === 3
      && r5.filter(f => f.position === '中段').length === 3
      && r5.filter(f => f.position === '终点').length === 3,
      JSON.stringify(r5.map(f => f.position)));
  console.log(failures === 0 ? 'RESIDUE-CHECK SELFTEST: ALL PASS' : 'RESIDUE-CHECK SELFTEST: FAILED ' + failures);
  process.exit(failures === 0 ? 0 : 1);
}

function main() {
  const opts = parseArgs(process.argv.slice(2));
  if (opts.selftest) { selftest(); return; }
  for (const k of ['painted', 'paints', 'out']) {
    if (!opts[k]) die('缺少 --' + k + '（用法见文件头；自测用 --selftest）');
  }
  const paintedRows = loadPainted(opts.painted);
  const paintRows = loadPaints(opts.paints);
  let repaintCount = 0;
  if (opts.repaints) repaintCount = readCsv(opts.repaints).length;
  const { findings, endNs, unmatched } = detectResidues(paintedRows, paintRows);
  classifyPosition(findings, paintedRows);
  fs.mkdirSync(opts.out, { recursive: true });
  const csvPath = path.join(opts.out, 'residue.csv');
  const mdPath = path.join(opts.out, 'summary.md');
  for (const p of [csvPath, mdPath]) {
    if (fs.existsSync(p)) die('输出已存在，不覆盖：' + p);
  }
  const header = 'painted_index,paint_seq,trail_ordinal,geometry_source,painted_at_ns,'
      + 'covered_at_ns,never_covered,duration_ns,residue_area_px2,'
      + 'residue_min_x,residue_min_y,residue_max_x,residue_max_y,position';
  const lines = [header];
  for (const f of findings) {
    lines.push([f.paintedIndex, f.paintSeq, f.trailOrdinal, f.geometrySource, f.paintedAtNs,
        f.coveredAtNs ?? '', f.neverCovered ? 1 : 0, f.durationNs, f.residueAreaPx2,
        f.residueBBox.x1, f.residueBBox.y1, f.residueBBox.x2, f.residueBBox.y2,
        f.position].join(','));
  }
  fs.writeFileSync(csvPath, lines.join('\n') + '\n', 'utf8');
  const never = findings.filter(f => f.neverCovered).length;
  const byPos = { 起点: 0, 中段: 0, 终点: 0 };
  findings.forEach(f => byPos[f.position]++);
  const md = [
    '# 疑似残留检测（residue-check）', '',
    '- 输入 painted 行数：' + paintedRows.length + '（无对应 paint 行而跳过：' + unmatched + '）',
    '- 输入 paint 行数：' + paintRows.length,
    '- 输入 repaint 行数：' + repaintCount,
    '- 疑似残留次数：' + findings.length + '（其中测量结束仍未覆盖 ' + never + '）',
    '- 位置分布：起点 ' + byPos.起点 + ' / 中段 ' + byPos.中段 + ' / 终点 ' + byPos.终点,
    '- 总残留面积（px²，含重复计）：' + findings.reduce((a, f) => a + f.residueAreaPx2, 0),
    '', '## 口径与局限', '',
    '- 「疑似」= 本插件自己的重绘链没有覆盖到该涂色包围盒；编辑器滚动/文本重绘',
    '  也可能擦掉它，但那些 paint 不在遥测里。检出是下界证据，不是屏幕事实。',
    '- 屏幕撕裂（X9）遥测测不到，只能录像。',
    '- 持续时长到「第一次完全覆盖」或测量末尾（' + endNs + ' ns）。',
  ].join('\n');
  fs.writeFileSync(mdPath, md + '\n', 'utf8');
  console.log('RESIDUE-CHECK RESULT: OK findings=' + findings.length + ' neverCovered=' + never
      + ' out=' + opts.out);
}

main();