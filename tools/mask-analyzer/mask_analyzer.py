#!/usr/bin/env python3
"""mask_analyzer.py —— 光标拖尾的逐帧几何分析（ffmpeg + PIL 掩膜）。

用途：对 Neovide Cursor 的录屏做逐帧量化，区分「形状」与「时序」，
支持两段视频的开/关对比。

依赖：ffmpeg/ffprobe 在 PATH；Python 3.8+；Pillow。

示例：
  python mask_analyzer.py analyze 视频.mp4 --crop 250,60,1250,960 --mode pink
  python mask_analyzer.py compare 关.mp4 开.mp4 --crop 250,60,1250,960 --mode pink
  python mask_analyzer.py analyze 视频.mp4 --mode purple --json out.json
  python mask_analyzer.py analyze 视频.mp4 --mode color --color FFC0CB

颜色模式：
  pink    预设：浅粉拖尾（r>225, 150<=g<=220, 170<=b<=235, r-g>30）
  purple  预设：淡紫拖尾（165<=r<=225, 150<=g<=210, b>=220, b-r>25, b-g>30）
  color   自定义：--color RRGGBB + --tol（默认 28）

输出：
  analyze  每个运动事件的峰值面积/宽/高、上下边宽、收敛帧数、重复帧；
           末尾给汇总（中位/均值）。
  compare  两段视频并排汇总，并给出差值（B-A）。
"""

import argparse
import json
import statistics
import subprocess

from PIL import Image, ImageChops, ImageFilter

PRESETS = {
    "pink": dict(r=(225, 255), g=(150, 220), b=(170, 235), r_minus_g=30),
    "purple": dict(r=(165, 225), g=(150, 210), b=(220, 255), b_minus_r=25, b_minus_g=30),
}


def _band(ch, lo, hi):
    return ch.point(lambda v: 255 if lo <= v <= hi else 0)


def build_mask(im, mode, color=None, tol=28):
    r, g, b = im.split()
    if mode == "color":
        if color is None:
            raise SystemExit("--mode color 需要 --color RRGGBB")
        cr, cg, cb = color

        def near(ch, v):
            return ch.point(lambda x: 255 if abs(x - v) <= tol else 0)

        m = ImageChops.multiply(ImageChops.multiply(near(r, cr), near(g, cg)), near(b, cb))
    else:
        p = PRESETS[mode]
        m = ImageChops.multiply(ImageChops.multiply(_band(r, *p["r"]), _band(g, *p["g"])), _band(b, *p["b"]))
        if "r_minus_g" in p:
            m = ImageChops.multiply(m, ImageChops.subtract(r, g).point(lambda v: 255 if v > p["r_minus_g"] else 0))
        if "b_minus_r" in p:
            m = ImageChops.multiply(m, ImageChops.subtract(b, r).point(lambda v: 255 if v > p["b_minus_r"] else 0))
        if "b_minus_g" in p:
            m = ImageChops.multiply(m, ImageChops.subtract(b, g).point(lambda v: 255 if v > p["b_minus_g"] else 0))
    return m.filter(ImageFilter.MinFilter(3))


def probe(video):
    out = subprocess.run(
        ["ffprobe", "-v", "error", "-select_streams", "v:0",
         "-show_entries", "stream=width,height,r_frame_rate",
         "-show_entries", "format=duration", "-of", "json", video],
        capture_output=True, text=True)
    try:
        d = json.loads(out.stdout)
        st = d["streams"][0]
        fps = st.get("r_frame_rate", "0/1")
        num, den = (fps.split("/") + ["1"])[:2]
        return dict(width=st["width"], height=st["height"],
                    fps=float(num) / float(den or 1),
                    duration=float(d.get("format", {}).get("duration", 0)))
    except Exception:
        return dict(width=0, height=0, fps=0, duration=0)


def frames(video, crop):
    x, y, w, h = crop
    cmd = ["ffmpeg", "-v", "error", "-i", video,
           "-vf", "crop=%d:%d:%d:%d" % (w, h, x, y),
           "-fps_mode", "passthrough", "-f", "rawvideo", "-pix_fmt", "rgb24", "-"]
    p = subprocess.Popen(cmd, stdout=subprocess.PIPE)
    size = w * h * 3
    i = 0
    while True:
        buf = p.stdout.read(size)
        if len(buf) < size:
            break
        yield i, Image.frombytes("RGB", (w, h), buf)
        i += 1
    p.wait()


def analyze(video, crop, mode, color, min_area=250, gap=10, tol=28):
    rows = []
    for idx, im in frames(video, crop):
        m = build_mask(im, mode, color, tol)
        bb = m.getbbox()
        if not bb:
            continue
        x0, y0, x1, y1 = bb
        area = m.histogram()[255]
        if area < min_area:
            continue
        hh = max(1, y1 - y0)
        tb = m.crop((0, y0, im.width, y0 + max(1, hh // 5))).getbbox()
        bb2 = m.crop((0, y1 - max(1, hh // 5), im.width, y1)).getbbox()
        tw = (tb[2] - tb[0]) if tb else 0
        bw = (bb2[2] - bb2[0]) if bb2 else 0
        rows.append(dict(i=idx, area=area, x0=x0 + crop[0], y0=y0 + crop[1],
                         x1=x1 + crop[0], y1=y1 + crop[1], tw=tw, bw=bw, h=hh))
    events, cur = [], []
    for r in rows:
        if cur and r["i"] - cur[-1]["i"] > gap:
            events.append(cur); cur = []
        cur.append(r)
    if cur:
        events.append(cur)
    out = []
    for e in events:
        pk = max(e, key=lambda r: r["area"])
        idx = e.index(pk)
        dec = 1
        for r in e[idx + 1:]:
            dec += 1
            if r["area"] < pk["area"] * 0.12:
                break
        dup = sum(1 for a, b in zip(e, e[1:]) if a["area"] == b["area"] and a["i"] + 1 == b["i"])
        # 连续相同帧的最长长度（停帧）与随后单帧最大跌幅（撕裂的直接指标）
        hold_max, run = 1, 1
        for a, b in zip(e, e[1:]):
            if a["area"] == b["area"] and a["i"] + 1 == b["i"]:
                run += 1
                hold_max = max(hold_max, run)
            else:
                run = 1
        drops = [(a["area"] - b["area"]) / max(a["area"], 1)
                 for a, b in zip(e, e[1:]) if b["i"] - a["i"] == 1 and a["area"] > b["area"]]
        max_drop = max(drops) if drops else 0.0
        jumps = sum(1 for d in drops if d > 0.35)
        out.append(dict(start=e[0]["i"], end=e[-1]["i"], frames=len(e), peak_frame=pk["i"],
                        peak_area=pk["area"], width=pk["x1"] - pk["x0"], height=pk["h"],
                        top_w=pk["tw"], bot_w=pk["bw"], converge_frames=dec, duplicates=dup,
                        hold_max=hold_max, max_drop=round(max_drop, 3), jumps=jumps,
                        seq=[r["area"] for r in e]))
    return rows, out


def summarize(events):
    if not events:
        return {}
    def med(k):
        return statistics.median([e[k] for e in events])
    def mean(k):
        return statistics.mean([e[k] for e in events])
    return {k: dict(median=med(k), mean=mean(k))
            for k in ("peak_area", "width", "height", "converge_frames", "duplicates",
                      "hold_max", "max_drop", "jumps")}


def print_report(name, meta, events, summ, show_seq=False):
    print("== %s" % name)
    print("   %dx%d @ %.1ffps  时长 %.2fs" % (meta["width"], meta["height"], meta["fps"], meta["duration"]))
    print("   事件=%d  运动帧合计=%d" % (len(events), sum(e["frames"] for e in events)))
    for e in events:
        print("   f%4d-%4d %3d帧 峰值f%4d area=%5d w=%3d h=%2d topW=%3d botW=%3d 收敛=%2d帧 重复=%d 停帧=%d 最大跌幅=%.0f%% 跳变=%d"
              % (e["start"], e["end"], e["frames"], e["peak_frame"], e["peak_area"],
                 e["width"], e["height"], e["top_w"], e["bot_w"], e["converge_frames"],
                 e["duplicates"], e["hold_max"], e["max_drop"] * 100, e["jumps"]))
        if show_seq:
            print("        seq=%s" % e["seq"])
    if summ:
        print("   汇总: 峰值面积中位=%.0f 均值=%.0f | 宽中位=%.0f | 高中位=%.0f | 收敛帧中位=%.1f | 重复合计=%d | 停帧中位=%.1f | 最大跌幅中位=%.0f%% | 跳变合计=%d"
              % (summ["peak_area"]["median"], summ["peak_area"]["mean"], summ["width"]["median"],
                 summ["height"]["median"], summ["converge_frames"]["median"],
                 sum(e["duplicates"] for e in events), summ["hold_max"]["median"],
                 summ["max_drop"]["median"] * 100, sum(e["jumps"] for e in events)))


def main():
    ap = argparse.ArgumentParser(description="拖尾逐帧几何分析")
    sub = ap.add_subparsers(dest="cmd", required=True)

    def common(p):
        p.add_argument("--crop", default="250,60,1250,960", help="x,y,w,h（默认 250,60,1250,960）")
        p.add_argument("--mode", default="pink", choices=["pink", "purple", "color"])
        p.add_argument("--color", help="RRGGBB（mode=color 时必填）")
        p.add_argument("--tol", type=int, default=28)
        p.add_argument("--min-area", type=int, default=250)
        p.add_argument("--gap", type=int, default=10, help="事件分组间隔帧数")
        p.add_argument("--json", help="把结果写到 JSON")
        p.add_argument("--sequences", action="store_true", help="逐事件打印面积序列（看停帧/跳变）")

    a = sub.add_parser("analyze", help="分析单段视频")
    a.add_argument("video")
    common(a)

    c = sub.add_parser("compare", help="对比两段视频（A=关, B=开）")
    c.add_argument("video_a")
    c.add_argument("video_b")
    common(c)

    args = ap.parse_args()
    crop = tuple(int(v) for v in args.crop.split(","))
    color = None
    if args.color:
        color = tuple(int(args.color[k:k + 2], 16) for k in (0, 2, 4))

    if args.cmd == "analyze":
        meta = probe(args.video)
        rows, events = analyze(args.video, crop, args.mode, color, args.min_area, args.gap, args.tol)
        print_report(args.video, meta, events, summarize(events), args.sequences)
        if args.json:
            with open(args.json, "w", encoding="utf-8") as f:
                json.dump(dict(video=args.video, meta=meta, events=events,
                               summary=summarize(events)), f, ensure_ascii=False, indent=2)
        return

    meta_a, meta_b = probe(args.video_a), probe(args.video_b)
    _, ea = analyze(args.video_a, crop, args.mode, color, args.min_area, args.gap, args.tol)
    _, eb = analyze(args.video_b, crop, args.mode, color, args.min_area, args.gap, args.tol)
    print_report("A(关): " + args.video_a, meta_a, ea, summarize(ea), args.sequences)
    print()
    print_report("B(开): " + args.video_b, meta_b, eb, summarize(eb), args.sequences)
    print()
    sa, sb = summarize(ea), summarize(eb)
    if sa and sb:
        print("== 差值 (B-A)")
        for k in ("peak_area", "width", "height", "converge_frames", "hold_max", "max_drop", "jumps"):
            print("   %-16s %+8.2f" % (k, sb[k]["median"] - sa[k]["median"]))
    if args.json:
        with open(args.json, "w", encoding="utf-8") as f:
            json.dump(dict(a=dict(video=args.video_a, meta=meta_a, events=ea, summary=sa),
                           b=dict(video=args.video_b, meta=meta_b, events=eb, summary=sb)),
                      f, ensure_ascii=False, indent=2)


if __name__ == "__main__":
    main()
