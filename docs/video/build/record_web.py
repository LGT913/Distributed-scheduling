# -*- coding: utf-8 -*-
"""用 Playwright 录制真实浏览器操作监控页面的过程。"""
import os, glob, json, time
from playwright.sync_api import sync_playwright

HERE = os.path.dirname(os.path.abspath(__file__))
VID_DIR = os.path.join(HERE, "web")
os.makedirs(VID_DIR, exist_ok=True)
for f in glob.glob(os.path.join(VID_DIR, "*.webm")):
    os.remove(f)


def token():
    with open(r"c:\Users\lenovo\Desktop\dfp\.env", encoding="utf-8") as f:
        for line in f:
            if line.startswith("CS_ADMIN_TOKEN="):
                return line.strip().split("=", 1)[1]
    raise SystemExit("no token")


TK = token()
VIEW = {"width": 1184, "height": 520}

with sync_playwright() as p:
    browser = p.chromium.launch(channel="chrome", headless=True,
                                args=["--disable-gpu", "--force-device-scale-factor=1"])
    ctx = browser.new_context(viewport=VIEW, record_video_dir=VID_DIR,
                              record_video_size=VIEW)
    page = ctx.new_page()
    t0 = time.monotonic()
    page.goto("http://127.0.0.1:8080/", wait_until="domcontentloaded")
    page.wait_for_timeout(1800)

    # 输入管理令牌（密码框显示为圆点）
    page.locator('input[type="password"]').click()
    page.keyboard.type(TK, delay=24)
    page.wait_for_timeout(500)
    page.get_by_role("button", name="进入监控面板").click()
    t_click = time.monotonic() - t0
    # 等首帧快照与任务表就绪，避免录到「暂不可用 / 加载中」
    page.wait_for_function(
        "() => { const e = document.querySelector('.kpi-value');"
        " return e && e.innerText.trim() !== '—' && e.innerText.trim() !== '暂不可用'; }",
        timeout=25000)
    t_ready = time.monotonic() - t0
    page.wait_for_timeout(1200)

    # 悬停 KPI 卡片
    card = page.locator(".kpi").first
    if card.count():
        card.hover()
    page.wait_for_timeout(1200)

    # 滚动到任务表
    table = page.locator(".table-wrap")
    if table.count():
        table.first.scroll_into_view_if_needed()
    page.wait_for_timeout(1800)

    # 刷新任务列表
    btn = page.get_by_role("button", name="刷新")
    if btn.count():
        btn.first.click()
        page.wait_for_timeout(2200)

    # 分页
    nxt = page.get_by_role("button", name="下一页")
    if nxt.count() and nxt.first.is_enabled():
        nxt.first.click()
        page.wait_for_timeout(2000)

    # 回到顶部看 KPI 与图表
    page.evaluate("window.scrollTo({top: 0, behavior: 'smooth'})")
    page.wait_for_timeout(2600)

    page.close()
    ctx.close()
    browser.close()

files = sorted(glob.glob(os.path.join(VID_DIR, "*.webm")), key=os.path.getmtime)
json.dump({"click": t_click, "ready": t_ready, "file": os.path.basename(files[-1])},
          open(os.path.join(VID_DIR, "meta.json"), "w", encoding="utf-8"))
print("recorded:", files[-1], os.path.getsize(files[-1]), "click=%.2f ready=%.2f" % (t_click, t_ready))
