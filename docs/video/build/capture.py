# -*- coding: utf-8 -*-
"""采集真实命令输出，供录屏渲染使用。"""
import json, subprocess, time, urllib.request, urllib.error

BASE = "http://127.0.0.1:8080"


def load_env():
    env = {}
    with open(r"c:\Users\lenovo\Desktop\dfp\.env", "r", encoding="utf-8") as f:
        for line in f:
            if "=" in line and not line.strip().startswith("#"):
                k, v = line.strip().split("=", 1)
                env[k.strip()] = v.strip()
    return env


ENV = load_env()
TOKEN = ENV["CS_ADMIN_TOKEN"]
MYSQL_PWD = ENV["MYSQL_ROOT_PASSWORD"]


def sh(args, timeout=60):
    if isinstance(args, str):
        p = subprocess.run(args, shell=True, capture_output=True, timeout=timeout)
    else:
        p = subprocess.run(args, capture_output=True, timeout=timeout)
    return (p.stdout + p.stderr).decode("utf-8", "replace").strip()


def mysql(sql):
    out = sh(["docker", "exec", "cs-mysql", "mysql", "-uroot", "-p" + MYSQL_PWD,
              "-N", "-e", sql])
    return "\n".join(l for l in out.splitlines() if "Using a password" not in l).strip()


def http(method, path, body=None, token=None, timeout=20):
    req = urllib.request.Request(BASE + path, method=method)
    if token:
        req.add_header("X-Admin-Token", token)
    data = None
    if body is not None:
        data = json.dumps(body).encode()
        req.add_header("Content-Type", "application/json")
    try:
        with urllib.request.urlopen(req, data, timeout=timeout) as r:
            return r.status, r.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as e:
        return e.code, e.read().decode("utf-8", "replace")


items = []


def add(title, cmd, out):
    items.append({"title": title, "cmd": cmd, "out": out})


add("环境健康", "docker compose ps --format \"table {{.Name}}\\t{{.Status}}\"",
    sh('docker compose ps --format "table {{.Name}}\\t{{.Status}}"'))

st, body = http("GET", "/actuator/health")
add("健康检查", "curl -s http://localhost:8080/actuator/health", body)

st1, _ = http("GET", "/api/tasks?page=1&size=1")
st2, _ = http("GET", "/api/tasks?page=1&size=1", token=TOKEN)
add("管理鉴权", "curl -o /dev/null -w \"%{http_code}\" http://localhost:8080/api/tasks",
    "无令牌 -> %d\n携带 X-Admin-Token -> %d" % (st1, st2))

ts = int(time.time())
urls = ["https://example.com/?run=%d&i=%d" % (ts, i) for i in range(1, 4)]
st3, body3 = http("POST", "/api/tasks", {"urls": urls}, token=TOKEN)
submit_items = json.loads(body3)["data"]["items"]
accepted = [i for i in submit_items if i["accepted"]]
ids = [i["taskId"] for i in accepted]
add("提交任务", "curl -X POST .../api/tasks -H \"X-Admin-Token: ***\" -d '{\"urls\":[...3 条]}'",
    "HTTP %d  accepted=%d  ids=%s" % (st3, len(accepted), ",".join(map(str, ids))))

start = time.time()
rows = []
while time.time() - start < 40:
    rows = [json.loads(http("GET", "/api/tasks/" + str(i), token=TOKEN)[1])["data"] for i in ids]
    if all(r["status"] in ("SUCCESS", "FAILED") for r in rows):
        break
    time.sleep(1)
add("任务执行", "curl \".../api/tasks/{id}\" -H \"X-Admin-Token: ***\"",
    "\n".join("#%s  %-8s  %s" % (r["id"], r["status"], r["canonicalUrl"].split("://")[1][:42]) for r in rows))

sql1 = "select status,count(*) from crawler_scheduler.crawl_task group by status;"
cnt1 = mysql(sql1)
cnt2 = mysql("select status,count(*) from crawler_scheduler.outbox_event group by status;")
res = mysql("select count(*) from crawler_scheduler.crawl_result;")
add("数据落库", "docker exec cs-mysql mysql -uroot -p*** -e \"select status,count(*) ...\"",
    "crawl_task:\n" + "\n".join("  " + x for x in cnt1.splitlines()) +
    "\noutbox_event:\n" + "\n".join("  " + x for x in cnt2.splitlines()) +
    "\ncrawl_result: " + res.strip() + " 行")

st5, snap = http("GET", "/api/monitor/snapshot", token=TOKEN)
d = json.loads(snap)["data"]
compact = "connections=%s  pool=%s/%s  active=%s\nqueue=%s  rejected=%s\nSUCCESS=%s FAILED=%s RUNNING=%s\nstreamPending=%s outboxPending=%s" % (
    d["connections"], d["executor"]["poolSize"], d["executor"]["maxPoolSize"], d["executor"]["activeCount"],
    d["executor"]["queueSize"], d["executor"]["rejectedCount"],
    d["taskStatus"].get("SUCCESS"), d["taskStatus"].get("FAILED"), d["taskStatus"].get("RUNNING"),
    d["streamPending"], d["outboxPending"])
add("实时监控", "curl .../api/monitor/snapshot -H \"X-Admin-Token: ***\"", compact)

st6, tk = http("POST", "/api/admin/ws-ticket", token=TOKEN)
t = json.loads(tk)["data"]
add("WS 一次性票据", "curl -X POST .../api/admin/ws-ticket -H \"X-Admin-Token: ***\"",
    "HTTP %d  ticket=%s...  长度=%d  TTL=%ss" % (st6, t["ticket"][:10], len(t["ticket"]), t["expiresInSeconds"]))

st7, _ = http("GET", "/")
add("前端看板", "curl -o /dev/null -w \"%{http_code}\" http://localhost:8080/",
    "index.html HTTP %d\nhttp://localhost:8080/  (Vue3 + ECharts, 2s 推送)" % st7)

out = r"c:\Users\lenovo\Desktop\dfp\docs\video\build\capture.json"
with open(out, "w", encoding="utf-8") as f:
    json.dump(items, f, ensure_ascii=False, indent=1)
print("captured", len(items), "sections")
for it in items:
    print("---", it["title"])
    print(it["out"][:500])
