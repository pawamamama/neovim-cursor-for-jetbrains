#!/usr/bin/env node
// timeline-batch.mjs —— 时间轴对账阶段 2 批处理（2026-11-20）。
//
// 对 inputs.json 的每个输入，生成：
//   ticks.csv                   统一 tick 序列（timeline-ticks.mjs）
//   p-old.csv                   0.9.162 旧类 + update(dt)（TimelineReplay --mode update）
//   p-clk.csv                   现行类 + updateClocked + 同刻完整 paint
//   u-<hz>-frames.csv / -upstream.csv      U 的 240/120/60 Hz 等间隔网格（S0）
//   u-240-s1-frames.csv / -upstream.csv    U 的滚动窗口推断版（S1）
//
// 用法（PowerShell 7，仓库根）：
//   node tools\cross-shape-diff\timeline-batch.mjs --inputs <inputs.json> --out-root <目录> `
//        [--raf 240,120,60] [--old-cp <classpath>] [--cur-cp <classpath>]
//
// 默认 classpath：
//   old = .scratch/timeline-reconcile/old-classes;.scratch/timeline-reconcile/tools-classes;<idea-libs>
//   cur = build/v2-probe/classes;.scratch/timeline-reconcile/tools-classes;<idea-libs>
//
// 输出目录已有同名文件时失败不覆盖（子工具自身也遵守）。
// 失败打印原因并非零退出。

import fs from 'node:fs';
import path from 'node:path';
import { execFileSync } from 'node:child_process';

const IDEA_LIBS = 'D:\\deepseekwork\\_idea-anim\\idea-libs';

function die(msg) {
  console.error('TIMELINE-BATCH FAILED: ' + msg);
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

function jars() {
  return fs.readdirSync(IDEA_LIBS)
      .filter((x) => x.endsWith('.jar'))
      .map((x) => path.join(IDEA_LIBS, x))
      .join(';');
}

function run(cmd, args) {
  const out = execFileSync(cmd, args, { encoding: 'utf8' });
  process.stdout.write(out);
}

function main() {
  const opts = parseArgs(process.argv.slice(2));
  const inputsPath = opts.inputs;
  const outRoot = opts['out-root'];
  const rafList = (opts.raf || '240,120,60').split(',').map(Number);
  if (!inputsPath || !outRoot) die('用法：--inputs <inputs.json> --out-root <目录>');
  const inputs = JSON.parse(fs.readFileSync(inputsPath, 'utf8'));
  const libJars = jars();
  const toolsClasses = path.join('.scratch', 'timeline-reconcile', 'tools-classes');
  const oldCp = opts['old-cp'] || [
    path.join('.scratch', 'timeline-reconcile', 'old-classes'),
    toolsClasses, libJars,
  ].join(';');
  const curCp = opts['cur-cp'] || ['build/v2-probe/classes', toolsClasses, libJars].join(';');

  for (const inp of inputs) {
    const dir = path.join(outRoot, inp.label);
    fs.mkdirSync(dir, { recursive: true });
    const ticks = path.join(dir, 'ticks.csv');
    if (!fs.existsSync(ticks)) {
      run(process.execPath, [
        'tools/cross-shape-diff/timeline-ticks.mjs',
        '--dir', inp.dir,
        '--start', String(inp.startTick),
        '--end', String(inp.endTick),
        '--out', ticks,
      ]);
    }
    const oldCsv = path.join(dir, 'p-old.csv');
    if (!fs.existsSync(oldCsv)) {
      run('java', ['-cp', oldCp, 'TimelineReplay',
        '--input', ticks, '--mode', 'update', '--out', oldCsv]);
    }
    const clkCsv = path.join(dir, 'p-clk.csv');
    if (!fs.existsSync(clkCsv)) {
      run('java', ['-cp', curCp, 'TimelineReplay',
        '--input', ticks, '--mode', 'clocked', '--out', clkCsv]);
    }
    for (const hz of rafList) {
      const frames = path.join(dir, 'u-' + hz + '-frames.csv');
      if (!fs.existsSync(frames)) {
        run(process.execPath, [
          'tools/cross-shape-diff/raf-grid.mjs',
          '--dir', inp.dir,
          '--start', String(inp.startTick),
          '--end', String(inp.endTick),
          '--raf-hz', String(hz),
          '--tail-ms', '500',
          '--out', frames,
        ]);
      }
      const up = path.join(dir, 'u-' + hz + '-upstream.csv');
      if (!fs.existsSync(up)) {
        run(process.execPath, [
          'tools/cross-shape-diff/upstream-oracle.mjs',
          '--frames', frames, '--out', up,
        ]);
      }
    }
    const s1Frames = path.join(dir, 'u-240-s1-frames.csv');
    if (!fs.existsSync(s1Frames)) {
      run(process.execPath, [
        'tools/cross-shape-diff/raf-grid.mjs',
        '--dir', inp.dir,
        '--start', String(inp.startTick),
        '--end', String(inp.endTick),
        '--raf-hz', '240',
        '--tail-ms', '500',
        '--scroll', 'infer',
        '--out', s1Frames,
      ]);
    }
    const s1Up = path.join(dir, 'u-240-s1-upstream.csv');
    if (!fs.existsSync(s1Up)) {
      run(process.execPath, [
        'tools/cross-shape-diff/upstream-oracle.mjs',
        '--frames', s1Frames, '--out', s1Up,
      ]);
    }
  }
  console.log('TIMELINE-BATCH RESULT: OK inputs=' + inputs.length + ' outRoot=' + outRoot);
}

main();
