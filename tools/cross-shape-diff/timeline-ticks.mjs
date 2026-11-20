#!/usr/bin/env node
// timeline-ticks.mjs —— 实机 rec 的一段 tick → TimelineReplay 统一输入 CSV（2026-11-20）。
//
// 用法：
//   node tools\cross-shape-diff\timeline-ticks.mjs --dir <rec 目录> --start <tick> --end <tick> --out <csv>
//
// 输出列：
//   tick_seq,wall_ms,prev_line,line,cx,cy,w,h,jump_mask
//   wall_ms 相对 --start tick 的 start_ns；prev_line 是上一个 tick 的 current_line
//   （第一个 tick 取自身）；jump_mask 取 trail_ordinal=0 的 jump_mask。
//
// 失败打印原因并非零退出；--out 已存在时失败不覆盖。

import fs from 'node:fs';
import path from 'node:path';

function die(msg) {
  console.error('TIMELINE-TICKS FAILED: ' + msg);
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

function main() {
  const opts = parseArgs(process.argv.slice(2));
  const dir = opts.dir;
  const out = opts.out;
  const start = Number(opts.start);
  const end = Number(opts.end);
  if (!dir || !out || !Number.isFinite(start) || !Number.isFinite(end)) {
    die('用法：--dir <rec> --start <tick> --end <tick> --out <csv>');
  }
  if (fs.existsSync(out)) die('输出已存在，不覆盖：' + out);

  const ticks = loadCsv(findDetail(dir, 'ticks'));
  const trails = loadCsv(findDetail(dir, 'trails'));
  const tickBySeq = new Map(ticks.map((t) => [Number(t.tick_seq), t]));
  const rowByTick = new Map();
  for (const r of trails) {
    if (r.trail_ordinal === '0') rowByTick.set(Number(r.tick_seq), r);
  }
  const nums = [...tickBySeq.keys()].sort((a, b) => a - b);
  const i0 = nums.indexOf(start);
  const i1 = nums.indexOf(end);
  if (i0 < 0 || i1 < 0 || i1 < i0) die('--start / --end 不在 tick 序列里');
  const used = nums.slice(i0, i1 + 1);
  const baseNs = Number(tickBySeq.get(start).start_ns);

  const rows = ['tick_seq,wall_ms,prev_line,line,cx,cy,w,h,jump_mask'];
  let prevLine = null;
  for (const seq of used) {
    const r = rowByTick.get(seq);
    if (!r) die('tick ' + seq + ' 没有 trail_ordinal=0 的行');
    const t = tickBySeq.get(seq);
    const line = Number(r.current_line);
    const wallMs = (Number(t.start_ns) - baseNs) / 1e6;
    rows.push([
      seq,
      wallMs.toFixed(6),
      prevLine === null ? line : prevLine,
      line,
      Number(r.target_cx).toFixed(6),
      Number(r.target_cy).toFixed(6),
      Number(r.target_w).toFixed(6),
      Number(r.target_h).toFixed(6),
      Number(r.jump_mask) || 0,
    ].join(','));
    prevLine = line;
  }

  fs.mkdirSync(path.dirname(out), { recursive: true });
  fs.writeFileSync(out, rows.join('\n') + '\n', 'utf8');
  console.log('TIMELINE-TICKS RESULT: OK ticks=' + used.length + ' out=' + out);
}

main();
