#!/usr/bin/env node
// ac2-sweep.mjs —— AC-2 旧口径 vs 修正口径对比表（2026-11-20，阶段 1）。
//
// 对 inputs.json 里每个 enter-* 输入：
//   * 旧口径：直接读旧脚本 .scratch/cross-shape-diff/<rec>/batch-<jump>/upstream.csv
//     的 frame 1（跳变帧，dt = 本机 tick 间隔）；
//   * 修正口径：调用 raf-grid.mjs 生成 240 / 120 / 60 Hz 等间隔网格，再跑 upstream-oracle；
//   * 首帧宽 = 该帧四角 x 的 max−min（与报告 §4.2 同口径）。
//
// 用法：
//   node tools\cross-shape-diff\ac2-sweep.mjs --inputs <inputs.json> `
//        --rec-root .scratch\cross-shape-diff --out <目录> [--raf 240,120,60]
//
// 输出目录已有同名文件时失败不覆盖（raf-grid / oracle 自身也遵守）。
// 失败打印原因并非零退出。

import fs from 'node:fs';
import path from 'node:path';
import { execFileSync } from 'node:child_process';

function die(msg) {
  console.error('AC2-SWEEP FAILED: ' + msg);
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

function widthOfRow(row, prefix = '') {
  const xs = [0, 1, 2, 3].map((i) => Number(row[prefix + 'x' + i]));
  return Math.max(...xs) - Math.min(...xs);
}

function jumpFrameIndex(frames) {
  for (let i = 1; i < frames.length; i++) {
    const a = frames[i - 1], b = frames[i];
    if (a.target_left !== b.target_left || a.target_top !== b.target_top
        || a.width !== b.width || a.height !== b.height) {
      return i;
    }
  }
  return -1;
}

function main() {
  const opts = parseArgs(process.argv.slice(2));
  const inputsPath = opts.inputs;
  const recRoot = opts['rec-root'] || '.scratch/cross-shape-diff';
  const outDir = opts.out;
  const rafList = (opts.raf || '240,120,60').split(',').map(Number);
  if (!inputsPath || !outDir) die('用法：--inputs <inputs.json> --out <目录>');
  const inputs = JSON.parse(fs.readFileSync(inputsPath, 'utf8'));
  const enters = inputs.filter((i) => i.label.startsWith('enter-'));
  if (enters.length === 0) die('inputs.json 里没有 enter-*');

  fs.mkdirSync(outDir, { recursive: true });
  const outPath = path.join(outDir, 'sweep.csv');
  if (fs.existsSync(outPath)) die('输出已存在，不覆盖：' + outPath);

  const rows = ['label,jump,old_dt_ms,old_w_1'];
  for (const hz of rafList) rows[0] += ',w_' + hz + 'Hz';
  rows[0] += ',dt_' + rafList[0] + '_ms';

  for (const inp of enters) {
    const jump = inp.jumpTick ?? inp.endTick;
    const recName = path.basename(inp.dir);
    const oldUp = path.join(recRoot, recName, 'batch-' + jump, 'upstream.csv');
    if (!fs.existsSync(oldUp)) die('缺旧口径输出：' + oldUp);
    const oldRows = loadCsv(oldUp);
    const oldFrame = oldRows.find((r) => Number(r.frame) === 1);
    if (!oldFrame) die('旧口径缺 frame 1：' + oldUp);
    const oldW = widthOfRow(oldFrame);
    // 旧口径跳变帧的 dt：batch 帧文件 frame 1 − frame 0
    const oldFrames = loadCsv(path.join(recRoot, recName, 'batch-' + jump, 'frames.csv'));
    const oldDt = Number(oldFrames[1].t_ms) - Number(oldFrames[0].t_ms);

    const rec = { label: inp.label, jump, oldDt, oldW, widths: {}, newDt: null };
    for (const hz of rafList) {
      const base = path.join(outDir, inp.label + '-' + hz + 'Hz');
      const framesPath = base + '-frames.csv';
      const upPath = base + '-upstream.csv';
      if (!fs.existsSync(framesPath)) {
        execFileSync(process.execPath, [
          'tools/cross-shape-diff/raf-grid.mjs',
          '--dir', inp.dir,
          '--start', String(inp.startTick),
          '--end', String(inp.endTick),
          '--raf-hz', String(hz),
          '--tail-ms', '100',
          '--out', framesPath,
        ], { encoding: 'utf8' });
      }
      if (!fs.existsSync(upPath)) {
        execFileSync(process.execPath, [
          'tools/cross-shape-diff/upstream-oracle.mjs',
          '--frames', framesPath,
          '--out', upPath,
        ], { encoding: 'utf8' });
      }
      const frames = loadCsv(framesPath);
      const ji = jumpFrameIndex(frames);
      if (ji < 0) die(inp.label + ' 的帧文件没有跳变帧');
      const upRows = loadCsv(upPath);
      const upRow = upRows.find((r) => Number(r.frame) === Number(frames[ji].frame));
      if (!upRow) die(inp.label + ' 上游输出缺跳变帧');
      rec.widths[hz] = widthOfRow(upRow);
      if (hz === rafList[0]) {
        rec.newDt = Number(frames[ji].t_ms) - Number(frames[ji - 1].t_ms);
      }
    }
    let line = [rec.label, rec.jump, rec.oldDt.toFixed(3), rec.oldW.toFixed(1)];
    for (const hz of rafList) line.push(rec.widths[hz].toFixed(1));
    line.push(rec.newDt.toFixed(6));
    rows.push(line.join(','));
  }

  fs.writeFileSync(outPath, rows.join('\n') + '\n', 'utf8');
  console.log('AC2-SWEEP RESULT: OK rows=' + enters.length + ' out=' + outPath);
  for (const r of rows) console.log('  ' + r);
}

main();
