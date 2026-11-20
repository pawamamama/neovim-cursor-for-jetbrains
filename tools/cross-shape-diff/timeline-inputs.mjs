#!/usr/bin/env node
// timeline-inputs.mjs —— 时间轴对账四类输入集的起止 tick 界定（2026-11-20）。
//
// 只读实机录制目录（detail-ticks / detail-trails / detail-events），输出机器可读清单，
// 供 raf-grid.mjs 批量生成帧文件。界定的理由写在 REPORT 与下方注释里。
//
// 用法：
//   node tools\cross-shape-diff\timeline-inputs.mjs --root .scratch\cross-shape-diff --out <清单.json>
//
// 输出 JSON 数组，每项：
//   { label, dir, startTick, endTick, jumpTick, note }
//
// 四类输入（PROMPT §3.2）：
//   1. enter7：rec-20261120-143517 的 7 个 jump tick，每个从「跳变前 100 ms 内的第一个 tick」起；
//   2. R1-enter：rec-R1 里第一个跨行 jump（|Δtarget_cy| > 10px），同样前 100 ms 起；
//   3. drag：rec-R2 里 target_cy 连续变化、相邻 tick 间隔 < 100 ms、长度 >= 10 tick 的段，
//      取纵向峰值 h 最大的 3 段；起点取段首前一个 tick（静止），终点取段尾；
//   4. outview：rec-outview 的 tick 217（静止）到 222（最后一次跳变），尾由 raf-grid 补 500 ms；
//   5. arrow：rec-arrow 的每个 manual-e01 事件，取事件前 2 s 到事件后 2 s。
//
// 失败打印原因并非零退出；--out 已存在时失败不覆盖。

import fs from 'node:fs';
import path from 'node:path';

function die(msg) {
  console.error('TIMELINE-INPUTS FAILED: ' + msg);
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

function loadRec(root, name) {
  const dir = path.join(root, name);
  if (!fs.existsSync(dir)) die('录制目录不存在：' + dir);
  const ticks = loadCsv(findDetail(dir, 'ticks'));
  const trails = loadCsv(findDetail(dir, 'trails'));
  const tickBySeq = new Map(ticks.map((t) => [Number(t.tick_seq), t]));
  const nums = [...tickBySeq.keys()].sort((a, b) => a - b);
  const rowByTick = new Map();
  for (const r of trails) {
    if (r.trail_ordinal === '0') rowByTick.set(Number(r.tick_seq), r);
  }
  const jumps = nums.filter((k) => rowByTick.get(k) && Number(rowByTick.get(k).jump_mask) > 0);
  return { dir, tickBySeq, nums, rowByTick, jumps };
}

function startWithin100ms(rec, tick) {
  const t = Number(rec.tickBySeq.get(tick).start_ns);
  const from = t - 100e6;
  const i = rec.nums.findIndex((k) => Number(rec.tickBySeq.get(k).start_ns) >= from);
  if (i < 0) die('找不到 tick ' + tick + ' 前 100ms 内的起始 tick');
  return rec.nums[i];
}

/** 从 tick 起向后延伸 ms 毫秒，返回窗口内最后一个 tick。 */
function extendByMs(rec, tick, ms) {
  const base = Number(rec.tickBySeq.get(tick).start_ns);
  let end = tick;
  for (const k of rec.nums) {
    if (Number(rec.tickBySeq.get(k).start_ns) <= base + ms * 1e6) {
      end = k;
    } else {
      break;
    }
  }
  return end;
}

function main() {
  const opts = parseArgs(process.argv.slice(2));
  const root = opts.root || '.scratch/cross-shape-diff';
  const out = opts.out;
  if (!out) die('缺少 --out');
  if (fs.existsSync(out)) die('输出已存在，不覆盖：' + out);

  const inputs = [];

  // 1. 短列 7 次 Enter/Backspace
  {
    const rec = loadRec(root, 'rec-20261120-143517');
    for (const j of rec.jumps) {
      inputs.push({
        label: 'enter-' + j,
        dir: rec.dir,
        startTick: startWithin100ms(rec, j),
        endTick: extendByMs(rec, j, 100),
        jumpTick: j,
        note: '短列 Enter/Backspace；起点=跳变前 100ms 内第一个 tick，窗口含跳变后 100ms',
      });
    }
    if (rec.jumps.length !== 7) die('短列录制应有 7 个 jump，实际 ' + rec.jumps.length);
  }

  // 2. R1 的第一个跨行 jump
  {
    const rec = loadRec(root, 'rec-R1');
    let pick = null;
    for (const j of rec.jumps) {
      const i = rec.nums.indexOf(j);
      if (i <= 0) continue;
      const prev = rec.rowByTick.get(rec.nums[i - 1]);
      const cur = rec.rowByTick.get(j);
      if (prev && cur && Math.abs(Number(cur.target_cy) - Number(prev.target_cy)) > 10) {
        pick = j;
        break;
      }
    }
    if (pick === null) die('rec-R1 找不到跨行 jump');
    inputs.push({
      label: 'R1-enter-' + pick,
      dir: rec.dir,
      startTick: startWithin100ms(rec, pick),
      endTick: extendByMs(rec, pick, 100),
      jumpTick: pick,
      note: 'R1 第一个跨行 jump（|Δtarget_cy|>10px）；窗口含跳变后 100ms',
    });
  }

  // 3. 拖选：连续变化段，取跨度最大的 3 段
  {
    const rec = loadRec(root, 'rec-R2');
    const segs = [];
    let cur = null;
    for (let i = 1; i < rec.nums.length; i++) {
      const a = rec.nums[i - 1], b = rec.nums[i];
      const ra = rec.rowByTick.get(a), rb = rec.rowByTick.get(b);
      if (!ra || !rb) { cur = null; continue; }
      const dy = Math.abs(Number(rb.target_cy) - Number(ra.target_cy));
      const gapMs = (Number(rec.tickBySeq.get(b).start_ns)
          - Number(rec.tickBySeq.get(a).start_ns)) / 1e6;
      if (dy > 0.01 && gapMs < 100) {
        if (!cur) { cur = { first: a, ticks: [] }; segs.push(cur); }
        cur.ticks.push(b);
      } else {
        cur = null;
      }
    }
    const ranked = segs.filter((s) => s.ticks.length >= 10).map((s) => {
      let maxH = 0;
      for (const k of s.ticks) {
        const r = rec.rowByTick.get(k);
        const ys = ['y0', 'y1', 'y2', 'y3'].map((n) => Number(r[n]));
        maxH = Math.max(maxH, Math.max(...ys) - Math.min(...ys));
      }
      return { ...s, maxH };
    }).sort((a, b) => b.maxH - a.maxH).slice(0, 3);
    if (ranked.length !== 3) die('rec-R2 合格拖选段不足 3 段，实际 ' + ranked.length);
    for (const s of ranked) {
      const i = rec.nums.indexOf(s.first);
      const startTick = i > 0 ? rec.nums[i - 1] : s.first;
      const lastTick = s.ticks[s.ticks.length - 1];
      // 目标变化结束后弹簧还会继续拉伸（R2 的 452.5px 峰值出现在段尾下一 tick），
      // 所以窗口延伸到段尾后 300ms 的最后一个 tick；峰值与收敛段都计入 M3。
      const lastNs = Number(rec.tickBySeq.get(lastTick).start_ns);
      let endTick = lastTick;
      for (const k of rec.nums) {
        if (Number(rec.tickBySeq.get(k).start_ns) <= lastNs + 300e6) {
          endTick = k;
        } else {
          break;
        }
      }
      inputs.push({
        label: 'drag-' + s.first + '-' + lastTick,
        dir: rec.dir,
        startTick,
        endTick,
        jumpTick: null,
        note: '拖选段；峰值 h=' + s.maxH.toFixed(1) + 'px（段内）；窗口含段尾后 300ms 收敛段',
      });
    }
  }

  // 4. 越界大跳：217（静止）..222，窗口延伸到 222 后 500ms（含收敛段）
  {
    const rec = loadRec(root, 'rec-outview');
    if (rec.tickBySeq.has(217) && rec.tickBySeq.has(222)) {
      const lastNs = Number(rec.tickBySeq.get(222).start_ns);
      let endTick = 222;
      for (const k of rec.nums) {
        if (Number(rec.tickBySeq.get(k).start_ns) <= lastNs + 500e6) {
          endTick = k;
        } else {
          break;
        }
      }
      inputs.push({
        label: 'outview-217-222',
        dir: rec.dir,
        startTick: 217,
        endTick,
        jumpTick: 218,
        note: '越界大跳 218/220/221/222；起点 217（静止），窗口含 222 后 500ms',
      });
    } else {
      die('rec-outview 缺 tick 217 或 222');
    }
  }

  // 5. 方向键：每个 manual-e01 ±2 s
  {
    const rec = loadRec(root, 'rec-arrow');
    const events = loadCsv(findDetail(rec.dir, 'events'))
        .filter((e) => e.event_kind === 'manual-e01');
    if (events.length === 0) die('rec-arrow 没有 manual-e01');
    let n = 0;
    for (const e of events) {
      const ns = Number(e.event_ns);
      const start = rec.nums.find((k) => Number(rec.tickBySeq.get(k).start_ns) >= ns - 2e9);
      let end = null;
      for (let i = rec.nums.length - 1; i >= 0; i--) {
        if (Number(rec.tickBySeq.get(rec.nums[i]).start_ns) <= ns + 2e9) { end = rec.nums[i]; break; }
      }
      if (start === undefined || end === null) die('manual-e01 时间窗超出 tick 范围');
      n++;
      inputs.push({
        label: 'arrow-' + n + '-' + e.event_seq,
        dir: rec.dir,
        startTick: start,
        endTick: end,
        jumpTick: null,
        note: 'manual-e01 event_ns=' + e.event_ns + '，窗口 ±2 s',
      });
    }
  }

  fs.mkdirSync(path.dirname(out), { recursive: true });
  fs.writeFileSync(out, JSON.stringify(inputs, null, 2) + '\n', 'utf8');
  console.log('TIMELINE-INPUTS RESULT: OK inputs=' + inputs.length + ' out=' + out);
  for (const i of inputs) {
    console.log('  ' + i.label + ' start=' + i.startTick + ' end=' + i.endTick
        + ' dir=' + i.dir + ' note=' + i.note);
  }
}

main();
