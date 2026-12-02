# -*- coding: utf-8 -*-
"""把真实采集到的终端输出渲染成竖屏终端录屏（1280x720, 24fps, H.264）。"""
import json, os, subprocess, sys, glob
from PIL import Image, ImageDraw, ImageFont
import imageio_ffmpeg

W, H, FPS = 1280, 720, 24
HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.abspath(os.path.join(HERE, "..", "项目工作流演示.mp4"))

BG = (11, 18, 32)
WIN = (15, 23, 42)
BAR = (30, 41, 59)
TXT = (229, 231, 235)
DIM = (148, 163, 184)
GREEN = (74, 222, 128)
RED = (248, 113, 113)
YELLOW = (251, 191, 36)
CYAN = (34, 211, 238)
BLUE = (147, 197, 253)

F_ASCII = ImageFont.truetype(r"C:\Windows\Fonts\consola.ttf", 22)
F_CJK = ImageFont.truetype(r"C:\Windows\Fonts\msyh.ttc", 22)
F_TITLE = ImageFont.truetype(r"C:\Windows\Fonts\msyhbd.ttc", 46)
F_SUB = ImageFont.truetype(r"C:\Windows\Fonts\msyh.ttc", 22)
F_SMALL = ImageFont.truetype(r"C:\Windows\Fonts\consola.ttf", 15)
F_SMALL_CJK = ImageFont.truetype(r"C:\Windows\Fonts\msyh.ttc", 15)

LEFT = 82
TOP = 132
LH = 34
MAXW = 1080


def is_cjk(ch):
    return ord(ch) > 0x2E80


def draw_mixed(d, x, y, text, color, size=22):
    asc, f_a, f_c = None, F_ASCII, F_CJK
    if size == 15:
        f_a, f_c = F_SMALL, F_SMALL_CJK
    i = 0
    while i < len(text):
        j = i
        cjk = is_cjk(text[i])
        while j < len(text) and is_cjk(text[j]) == cjk:
            j += 1
        run = text[i:j]
        f = f_c if cjk else f_a
        d.text((x, y), run, font=f, fill=color)
        x += d.textlength(run, font=f)
        i = j
    return x


def text_width(d, text, size=22):
    w = 0.0
    i = 0
    while i < len(text):
        j = i
        cjk = is_cjk(text[i])
        while j < len(text) and is_cjk(text[j]) == cjk:
            j += 1
        f = F_CJK if cjk else F_ASCII
        if size == 15:
            f = F_SMALL_CJK if cjk else F_SMALL
        w += d.textlength(text[i:j], font=f)
        i = j
    return w


def wrap(d, text, width=MAXW):
    lines, cur = [], ""
    for ch in text:
        if text_width(d, cur + ch) > width:
            lines.append(cur)
            cur = ch
        else:
            cur += ch
    lines.append(cur)
    return lines


def color_for(line):
    if "SUCCESS" in line or "healthy" in line or '"status":"UP"' in line or "HTTP 200" in line:
        return GREEN
    if "FAILED" in line or "-> 401" in line or "无令牌 -> 401" in line:
        return YELLOW if "401" in line else RED
    return TXT


def load_shots():
    with open(os.path.join(HERE, "capture.json"), encoding="utf-8") as f:
        items = json.load(f)
    shots = [{"kind": "title"}]
    for idx, it in enumerate(items, 1):
        shots.append({"kind": "scene", "no": idx, "header": it["title"],
                      "cmd": it["cmd"], "out": [l for l in it["out"].splitlines() if l.strip()]})
    shots.append({"kind": "browser"})
    shots.append({"kind": "end"})
    return shots


def webm_path():
    files = glob.glob(os.path.join(HERE, "web", "*.webm"))
    return max(files, key=os.path.getmtime)


def probe_duration(path):
    ff = imageio_ffmpeg.get_ffmpeg_exe()
    txt = subprocess.run([ff, "-i", path], capture_output=True).stderr.decode("utf-8", "replace")
    for line in txt.splitlines():
        if "Duration:" in line:
            hms = line.split("Duration:")[1].split(",")[0].strip()
            h, m, s = hms.split(":")
            return int(h) * 3600 + int(m) * 60 + float(s)
    return 18.0


class WebFrames:
    """顺序读取浏览器录制帧（1184x572, 24fps）。"""

    def __init__(self, path, w, h, start=0.9):
        self.w, self.h = w, h
        self.size = w * h * 3
        ff = imageio_ffmpeg.get_ffmpeg_exe()
        self.p = subprocess.Popen(
            [ff, "-v", "error", "-ss", "%.2f" % start, "-i", path, "-vf", "fps=24",
             "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", "%dx%d" % (w, h), "-"],
            stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
        self.last = None

    def read(self):
        buf = self.p.stdout.read(self.size)
        if buf and len(buf) == self.size:
            self.last = Image.frombytes("RGB", (self.w, self.h), buf)
        return self.last

    def skip(self, frames):
        for _ in range(max(0, frames)):
            if not self.p.stdout.read(self.size):
                break

    def close(self):
        try:
            self.p.stdout.close()
            self.p.wait(timeout=5)
        except Exception:
            self.p.kill()


def scene_duration(d, shot, cps=52):
    n_cmd = sum(len(l) for l in wrap(d, shot["cmd"]))
    return max(3.4, n_cmd / cps + 0.35 + len(shot["out"]) * 0.12 + 2.8) + 0.9


def render():
    probe = ImageDraw.Draw(Image.new("RGB", (10, 10)))
    shots = load_shots()
    web = None
    web_dur = 0.0
    cut_at = 0.0
    skip_s = 0.0
    if any(s["kind"] == "browser" for s in shots):
        wp = webm_path()
        meta = json.load(open(os.path.join(HERE, "web", "meta.json"), encoding="utf-8"))
        src_dur = probe_duration(wp)
        start_off = max(0.5, meta["click"] - 2.6)
        cut_at = max(0.6, meta["click"] - 0.35 - start_off)
        resume = max(cut_at + 0.2, meta["ready"] - 0.25 - start_off)
        skip_s = resume - cut_at
        web_dur = max(9.0, min(src_dur - start_off, resume + 13.0))
        web = WebFrames(wp, 1184, 520, start_off)
        global CAPTIONS
        CAPTIONS = [
            (0.0, cut_at, "① 打开 http://localhost:8080/ ，输入管理令牌（X-Admin-Token）登录"),
            (cut_at, cut_at + 2.2, "② 登录成功后自动建立 WebSocket，2 秒推送一次快照"),
            (cut_at + 2.2, cut_at + 10.5, "③ 滚动查看最近任务，可刷新、分页；失败任务可直接取消"),
            (cut_at + 10.5, 99.0, "④ 回到顶部：KPI、趋势图与连接状态一屏掌握"),
        ]
    timeline, t = [], 0.0
    for s in shots:
        if s["kind"] == "title":
            dur = 4.5
        elif s["kind"] == "end":
            dur = 6.5
        elif s["kind"] == "browser":
            dur = web_dur
        else:
            dur = scene_duration(probe, s)
        timeline.append((t, t + dur, s))
        t += dur
    total = t
    print("total duration %.1fs" % total)

    ff = imageio_ffmpeg.get_ffmpeg_exe()
    cmd = [ff, "-y", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", "%dx%d" % (W, H),
           "-r", str(FPS), "-i", "-", "-an", "-c:v", "libx264", "-preset", "veryfast",
           "-crf", "21", "-pix_fmt", "yuv420p", "-movflags", "+faststart", OUT]
    proc = subprocess.Popen(cmd, stdin=subprocess.PIPE, stdout=subprocess.DEVNULL,
                            stderr=subprocess.DEVNULL)

    base = Image.new("RGB", (W, H), BG)
    d = ImageDraw.Draw(base)
    frames = int(total * FPS)
    cut_done = False
    for f in range(frames):
        now = f / FPS
        img = base.copy()
        d = ImageDraw.Draw(img)
        # 窗口
        d.rounded_rectangle([48, 48, W - 48, H - 52], radius=14, fill=WIN)
        d.rounded_rectangle([48, 48, W - 48, 92], radius=14, fill=BAR)
        d.rectangle([48, 78, W - 48, 92], fill=BAR)
        for i, c in enumerate([(239, 68, 68), (245, 158, 11), (34, 197, 94)]):
            d.ellipse([68 + i * 22, 64, 80 + i * 22, 76], fill=c)
        draw_mixed(d, 150, 63, "cs-app — PowerShell 7 — 项目工作流演示", DIM, 15)
        if int(now * 2) % 2 == 0:
            d.ellipse([W - 150, 65, W - 140, 75], fill=(239, 68, 68))
        draw_mixed(d, W - 132, 62, "REC %02d:%02d" % (int(now) // 60, int(now) % 60), DIM, 15)

        for (s0, s1, shot) in timeline:
            if s0 <= now < s1:
                if shot["kind"] == "title":
                    draw_title(d, now - s0)
                elif shot["kind"] == "end":
                    draw_end(d, now - s0)
                elif shot["kind"] == "browser":
                    if not cut_done and now - s0 >= cut_at:
                        web.skip(int(round(skip_s * FPS)))
                        cut_done = True
                    draw_browser(img, d, web.read(), now - s0)
                else:
                    draw_scene(d, shot, now - s0, s1 - s0)
                break

        # 进度条
        pg = int((W - 96) * min(1.0, now / total))
        d.rounded_rectangle([48, H - 48, W - 48, H - 44], radius=2, fill=(30, 41, 59))
        d.rounded_rectangle([48, H - 48, 48 + max(pg, 4), H - 44], radius=2, fill=CYAN)

        proc.stdin.write(img.tobytes())

    proc.stdin.close()
    proc.wait()
    if web:
        web.close()
    print("written", OUT, os.path.getsize(OUT))
    print("duration", frames / FPS, "s")


CAPTIONS = [
    (0.0, 3.4, "① 打开 http://localhost:8080/ ，输入管理令牌（X-Admin-Token）登录"),
    (3.4, 9.2, "② 登录成功自动建立 WebSocket，每 2 秒推送一次监控快照"),
    (9.2, 13.0, "③ KPI 卡片一屏看清任务状态、Stream/Outbox 积压、线程池队列"),
    (13.0, 17.6, "④ 滚动查看最近任务，可刷新、分页；失败任务可直接取消"),
    (17.6, 99.0, "⑤ 右上角显示连接状态、最近更新时间和实例 ID"),
]


def draw_browser(img, d, frame, el):
    if frame is not None:
        img.paste(frame, (48, 96))
    d.rectangle([140, 56, 700, 84], fill=BAR)
    draw_mixed(d, 150, 63, "localhost:8080 — 前端监控面板", DIM, 15)
    text = None
    for a, b, cap in CAPTIONS:
        if a <= el < b:
            text = cap
            break
    if text:
        layer = Image.new("RGBA", (1184, 40), (11, 18, 32, 235))
        ld = ImageDraw.Draw(layer)
        draw_mixed(ld, 16, 7, text, (229, 231, 235), 15)
        img.paste(layer, (48, 620), layer)


def draw_title(d, el):
    cx = W // 2
    d.text((cx, 210), "分布式爬虫调度平台", font=F_TITLE, fill=TXT, anchor="mm")
    d.text((cx, 278), "Spring Boot 3.2 · Redis Stream · RabbitMQ · MySQL · Vue3 + ECharts", font=F_SUB, fill=DIM, anchor="mm")
    d.text((cx, 330), "端到端操作演示：部署 → 鉴权 → 提交任务 → 执行 → 落库 → 实时监控", font=F_SUB, fill=CYAN, anchor="mm")
    if (el * 2) % 1 < 0.6:
        d.text((cx, 402), "开始", font=F_SUB, fill=YELLOW, anchor="mm")


def draw_end(d, el):
    lines = [
        ("部署", "docker compose up -d 一键拉起 4 个容器，全部 healthy"),
        ("安全", "管理令牌鉴权 + 60s/100 次限流 + WS 一次性票据"),
        ("链路", "提交 3 条任务，全部 SUCCESS，结果 3 行落库、Outbox 全部 SENT"),
        ("监控", "REST 快照与 WebSocket 推送同源，2 秒刷新"),
    ]
    draw_mixed(d, LEFT, 150, "# 演示结论", BLUE)
    for i, (k, v) in enumerate(lines):
        y = 205 + i * 92
        draw_mixed(d, LEFT, y, "● " + k, GREEN)
        draw_mixed(d, LEFT + 110, y, v, TXT)
    draw_mixed(d, LEFT, 610, "See you — thanks for watching", DIM)


def draw_scene(d, shot, el, dur):
    y = TOP
    draw_mixed(d, LEFT, y, "# %d. %s" % (shot["no"], shot["header"]), BLUE)
    y += LH + 6

    prompt = "PS C:\\dfp> "
    cx = draw_mixed(d, LEFT, y, prompt, CYAN)
    typed = shot["cmd"][: int(el * 52)]
    # 逐字输出（按像素宽度换行）
    line_x, line_y = cx, y
    for ch in typed:
        if text_width(d, ch) and line_x + text_width(d, ch) > LEFT + MAXW:
            line_x, line_y = LEFT + 24, line_y + LH
        line_x = draw_mixed(d, line_x, line_y, ch, TXT)
    if int(el * 2) % 2 == 0:
        d.rectangle([line_x + 2, line_y + 3, line_x + 12, line_y + 22], fill=TXT)

    if len(typed) >= len(shot["cmd"]):
        start_y = line_y + LH + 10
        wrapped = []
        for i, line in enumerate(shot["out"]):
            for seg in wrap(d, line):
                wrapped.append((i, seg))
        n_src = min(len(shot["out"]), max(0, int((el - len(shot["cmd"]) / 52 - 0.3) / 0.12) + 1))
        shown = 0
        for src, seg in wrapped:
            if src >= n_src:
                break
            draw_mixed(d, LEFT, start_y + shown * LH, seg, color_for(seg))
            shown += 1


if __name__ == "__main__":
    render()
