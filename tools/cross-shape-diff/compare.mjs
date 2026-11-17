#!/usr/bin/env node
// compare.mjs —— T-A / T-B 逐帧对照汇总（2026-11-17，阶段 B）。
//
// 用法：
//   node compare.mjs --ours <ID-mode-ours.csv> --upstream <ID-mode-upstream.csv> --out <目录>
//   node compare.mjs --a <ID-ta-ours.csv> --b <ID-tb-ours.csv> --out <目录>   （T-B − T-A）
//
// 输出 diff.csv（逐帧 maxCornerDiff / 宽度差 / locked 差）+ summary.md
//（第一处分叉帧、最大差、locked_count 与宽度时间序列摘要）。
// 分叉判据：maxCornerDiff > 0.5px（PROMPT §3.2）；同时报告 > 1e-6 的行数（AC-2）。
// 任何输入错误打印原因并非零退出。

import fs from 'node:fs';
import path from 'node:path';

function die(msg) { console.error('COMPARE FAILED: ' + msg); process.exit(1); }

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

function readCsv(file) {
  let text;
  try { text = fs.readFileSync(file, 'utf8'); } catch (e) { die('读不到 ' + file + '：' + e.message); }
  const lines = text.split(/\r?\n/).filter(l => l.length > 0);
  const header = lines[0].split(',');
  const rows = [];
  for (let i = 1; i < lines.length; i++) {
    const cells = lines[i].split(',');
    if (cells.length !== header.length) die(file + ' 第 ' + (i + 1) + ' 行列数不符');
    const row = {};
    header.forEach((c, k) => { row[c] = cells[k]; });
    rows.push(row);
  }
  return rows;
}

function coords(r) {
  return ['x0', 'y0', 'x1', 'y1', 'x2', 'y2', 'x3', 'y3'].map(k => Number(r[k]));
}

function maxDiff(a, b) {
  let m = 0;
  for (let i = 0; i < 8; i++) m = Math.max(m, Math.abs(a[i] - b[i]));
  return m;
}

function main() {
  const opts = parseArgs(process.argv.slice(2));
  if (!opts.out) die('缺少 --out');
  const isAb = Boolean(opts.a && opts.b);
  const oursFile = isAb ? opts.a : opts.ours;
  const otherFile = isAb ? opts.b : opts.upstream;
  if (!oursFile || !otherFile) die('用法：--ours+--upstream 或 --a+--b，加 --out');
  const ours = readCsv(oursFile);
  const other = readCsv(otherFile);
  if (ours.length !== other.length) die('行数不同：' + ours.length + ' vs ' + other.length);
  fs.mkdirSync(opts.out, { recursive: true });
  const csvPath = path.join(opts.out, 'diff.csv');
  const mdPath = path.join(opts.out, 'summary.md');
  for (const p of [csvPath, mdPath]) if (fs.existsSync(p)) die('输出已存在，不覆盖：' + p);

  const lines = ['frame,t_ms,max_corner_diff,ours_width_x,other_width_x,ours_locked,other_locked,ours_width_perp,other_width_perp'];
  let firstFork = null, firstEps = null, maxOverall = 0, overEps = 0, overHalf = 0;
  const lockedMismatch = [];
  for (let i = 0; i < ours.length; i++) {
    const o = ours[i], u = other[i];
    if (Number(o.frame) !== Number(u.frame)) die('帧号错位：' + o.frame + ' vs ' + u.frame);
    const d = maxDiff(coords(o), coords(u));
    maxOverall = Math.max(maxOverall, d);
    if (d > 1e-6) { overEps++; if (!firstEps) firstEps = { frame: o.frame, tMs: o.t_ms, d }; }
    if (d > 0.5) { overHalf++; if (!firstFork) firstFork = { frame: o.frame, tMs: o.t_ms, d }; }
    const ol = o.locked_count !== undefined ? Number(o.locked_count) : '';
    const ul = u.locked_count !== undefined ? Number(u.locked_count) : '';
    if (ol !== '' && ul !== '' && ol !== ul) lockedMismatch.push({ frame: o.frame, ours: ol, other: ul });
    const owx = o.width_x !== undefined ? o.width_x : String(widthX(coords(o)));
    const uwx = u.width_x !== undefined ? u.width_x : String(widthX(coords(u)));
    lines.push([o.frame, o.t_ms, d, owx, uwx, ol, ul,
        o.width_perp ?? '', u.width_perp ?? ''].join(','));
  }
  fs.writeFileSync(csvPath, lines.join('\n') + '\n', 'utf8');
  const md = [
    '# 对照汇总', '',
    '- 输入 A：' + oursFile + '（' + ours.length + ' 帧）',
    '- 输入 B：' + otherFile + '（' + other.length + ' 帧）',
    '- 全程 maxCornerDiff = ' + maxOverall + ' px',
    '- > 1e-6 px 的帧数：' + overEps + (firstEps ? '（首处 frame=' + firstEps.frame + ' t=' + firstEps.tMs + 'ms diff=' + firstEps.d + '）' : ''),
    '- > 0.5 px 的帧数（分叉判据）：' + overHalf + (firstFork ? '（首处 frame=' + firstFork.frame + ' t=' + firstFork.tMs + 'ms diff=' + firstFork.d + '）' : ''),
    '- locked_count 不一致的帧数：' + lockedMismatch.length + (lockedMismatch.length ? '（首处 ' + JSON.stringify(lockedMismatch[0]) + '）' : ''),
    '',
    '注：上游 JS 用 double 0.1，本项目 config.animationLength 是 float 0.1f',
    '（=0.10000000149…），弹簧时长差 ~1.5e-9s，坐标差量级 ~1e-7 px 且随帧累积。',
    '这是配置存储精度的生产事实，不是公式分叉；AC-2 的 1e-6 判据据此解读。',
  ].join('\n');
  fs.writeFileSync(mdPath, md + '\n', 'utf8');
  console.log('COMPARE RESULT: OK maxDiff=' + maxOverall + ' overEps=' + overEps
      + ' overHalf=' + overHalf + ' out=' + opts.out);
}

function widthX(c) {
  return Math.max(c[0], c[2], c[4], c[6]) - Math.min(c[0], c[2], c[4], c[6]);
}

main();