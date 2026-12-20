# -*- coding: utf-8 -*-
"""
XianyuConsole Guardian - Windows watchdog, account health monitor and safe backups.

This script is optional and lives beside the console JAR (deploy directory), e.g.:

    D:\\xianyu-console\\
      XianYuSellerConsole-3.5.27.jar
      guardian.pyw
      dbdata\\...

It has no third-party dependencies (stdlib only). Run headless with pythonw.exe,
or schedule it at logon (see ops/README.md).

What it does every 60s
  1. Probe http://127.0.0.1:<port>/ ; if the service is down, clean up stray console
     JVMs, relaunch javaw and wait until it is back.
  2. Account watchdog for --watch accounts (default 2):
       - read xianyu_cookie.cookie_status from SQLite (read-only)
       - scan today's app log for offline / token failure / reconnect markers
       - on offline or repeated failures: desktop popup, beep, log to guardian-alerts.log
       - re-alert at most every 2h per unresolved problem; log recovery
Every 6h
  3. Consistent SQLite snapshot (online backup API) + delivery-content.txt + secret keys
     into dbdata/backups, pruned per family.
Every 24h
  4. Remove logs/<date> older than 14 days; rotate guardian.log above 1 MiB.

CLI
  python guardian.pyw --console-dir D:\\xianyu-console --watch 2
  python guardian.pyw --console-dir D:\\xianyu-console --check
  python guardian.pyw --self-test
"""
import argparse
import ctypes
import glob
import os
import re
import shutil
import sqlite3
import subprocess
import sys
import threading
import time
import urllib.request
from datetime import datetime, timedelta

DEFAULTS = {
    "port": 12400,
    "watch": "2",
    "interval": 60,
    "fail_window_s": 15 * 60,
    "offline_window_s": 30 * 60,
    "online_window_s": 10 * 60,
    "fail_threshold": 3,
    "alert_repeat_s": 2 * 3600,
    "min_popup_gap_s": 30 * 60,
    "snapshot_interval_s": 6 * 3600,
    "maintenance_interval_s": 24 * 3600,
    "log_retention_days": 14,
    "log_tail_bytes": 400 * 1024,
    "guardian_log_max_bytes": 1024 * 1024,
}

TS_RE = re.compile(r"^(\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2})")
ACC_STATE = {}


class Guardian:
    def __init__(self, console_dir, args):
        self.dir = os.path.abspath(console_dir)
        self.port = args.port
        self.watch = [int(x) for x in str(args.watch).split(",") if x.strip().isdigit()]
        self.interval = args.interval
        self.no_popup = args.no_popup
        self.log_file = os.path.join(self.dir, "guardian.log")
        self.alert_log = os.path.join(self.dir, "guardian-alerts.log")
        self.lock_file = os.path.join(self.dir, "guardian.pid")
        self.jar = self._find_jar()
        self.java = self._find_java()

    # ---------- discovery / logging ----------
    def _find_jar(self):
        candidates = sorted(
            glob.glob(os.path.join(self.dir, "XianYuSellerConsole-*.jar")),
            key=os.path.getmtime,
        )
        return candidates[-1] if candidates else None

    def _find_java(self):
        cands = glob.glob(r"C:\Program Files\Eclipse Adoptium\jdk-21*\bin\javaw.exe")
        if cands:
            return sorted(cands)[-1]
        return "javaw"

    def log(self, msg):
        line = f"[{datetime.now().strftime('%Y-%m-%d %H:%M:%S')}] {msg}"
        try:
            with open(self.log_file, "a", encoding="utf-8") as f:
                f.write(line + "\n")
        except OSError:
            pass
        try:
            print(line)
        except Exception:
            pass

    def alert_log_write(self, msg):
        line = f"[{datetime.now().strftime('%Y-%m-%d %H:%M:%S')}] {msg}"
        try:
            with open(self.alert_log, "a", encoding="utf-8") as f:
                f.write(line + "\n")
        except OSError:
            pass

    # ---------- single instance ----------
    def acquire_lock(self):
        if os.path.exists(self.lock_file):
            try:
                with open(self.lock_file) as f:
                    old = int(f.read().strip())
                out = subprocess.run(
                    ["tasklist", "/FI", f"PID eq {old}"],
                    capture_output=True, text=True,
                )
                if "pythonw" in (out.stdout or "").lower():
                    return False
            except (ValueError, OSError):
                pass
        try:
            with open(self.lock_file, "w") as f:
                f.write(str(os.getpid()))
        except OSError:
            pass
        return True

    # ---------- service control ----------
    def service_alive(self):
        try:
            urllib.request.urlopen(f"http://127.0.0.1:{self.port}/", timeout=5)
            return True
        except Exception:
            return False

    @staticmethod
    def _no_window():
        return getattr(subprocess, "CREATE_NO_WINDOW", 0)

    def _kill_stale_console(self):
        cmd = (
            "Get-CimInstance Win32_Process | "
            "Where-Object { $_.CommandLine -match 'XianYuSellerConsole|XianYuAssistant' } | "
            "ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }"
        )
        try:
            subprocess.run(
                ["powershell", "-NoProfile", "-Command", cmd],
                capture_output=True, timeout=25, creationflags=self._no_window(),
            )
        except Exception as e:
            self.log(f"WARN clean stray JVMs failed: {type(e).__name__}")

    def relaunch(self):
        if not self.jar or not os.path.exists(self.jar):
            self.log(f"ERROR jar not found under {self.dir}")
            return
        self._kill_stale_console()
        time.sleep(1)
        env = os.environ.copy()
        env.setdefault("XIANYU_ASSISTANT_AUTO_UPDATE_ENABLED", "false")
        heap = os.path.join(self.dir, "logs")
        flags = [
            "-Xms256m", "-Xmx1024m",
            "-Djava.net.preferIPv4Stack=true",
            "-XX:+ExitOnOutOfMemoryError",
            "-XX:+HeapDumpOnOutOfMemoryError",
            f"-XX:HeapDumpPath={heap}",
            f"-Dserver.port={self.port}",
            "-jar", self.jar,
        ]
        subprocess.Popen(
            [self.java] + flags, cwd=self.dir,
            creationflags=self._no_window(), close_fds=True, env=env,
        )
        self.log(f"RELAUNCH triggered via {self.java} jar={os.path.basename(self.jar)}")

    def wait_until_up(self, max_wait=120):
        deadline = time.time() + max_wait
        while time.time() < deadline:
            if self.service_alive():
                self.log(f"SERVICE RECOVERED on port {self.port}")
                return True
            time.sleep(5)
        self.log("ERROR service did not come back within 120s")
        return False

    # ---------- snapshots & maintenance ----------
    @staticmethod
    def _uri(path):
        return path.replace("\\", "/")

    def snapshot(self):
        ts = datetime.now().strftime("%Y%m%d-%H%M")
        dst_dir = os.path.join(self.dir, "dbdata", "backups")
        os.makedirs(dst_dir, exist_ok=True)
        saved = []
        src_db = os.path.join(self.dir, "dbdata", "xianyu_assistant.db")
        if os.path.exists(src_db):
            tmp = os.path.join(dst_dir, f"db-snapshot-{ts}.db.tmp")
            dst = os.path.join(dst_dir, f"db-snapshot-{ts}.db")
            try:
                src = sqlite3.connect(f"file:{self._uri(src_db)}?mode=ro", uri=True, timeout=10)
                out = sqlite3.connect(tmp)
                try:
                    with out:
                        src.backup(out)
                finally:
                    out.close()
                    src.close()
                os.replace(tmp, dst)
                saved.append("db")
            except Exception as e:
                self.log(f"ERROR db snapshot failed: {e}")
                try:
                    os.remove(tmp)
                except OSError:
                    pass
        for rel, name in (
            ("delivery-content.txt", f"delivery-content.{ts}.bak"),
            (os.path.join("dbdata", "credential-secret.key"), f"credential-secret.{ts}.key"),
            (os.path.join("dbdata", "jwt-secret.key"), f"jwt-secret.{ts}.key"),
        ):
            src = os.path.join(self.dir, rel)
            if os.path.exists(src):
                try:
                    shutil.copy2(src, os.path.join(dst_dir, name))
                    saved.append(name.split(".")[0])
                except OSError:
                    pass
        self.log(f"SNAPSHOT saved ({ts}): {','.join(saved) if saved else 'nothing found'}")

    @staticmethod
    def _prune(pattern, keep):
        files = sorted(glob.glob(pattern), key=os.path.getmtime, reverse=True)
        removed = 0
        for old in files[keep:]:
            try:
                os.remove(old)
                removed += 1
            except OSError:
                pass
        return removed

    def maintenance(self):
        cutoff = datetime.now() - timedelta(days=DEFAULTS["log_retention_days"])
        logs_dir = os.path.join(self.dir, "logs")
        removed = 0
        if os.path.isdir(logs_dir):
            for name in os.listdir(logs_dir):
                path = os.path.join(logs_dir, name)
                if os.path.isdir(path) and re.fullmatch(r"\d{4}-\d{2}-\d{2}", name):
                    try:
                        if datetime.strptime(name, "%Y-%m-%d") < cutoff:
                            shutil.rmtree(path)
                            removed += 1
                    except (ValueError, OSError):
                        pass
        bdir = os.path.join(self.dir, "dbdata", "backups")
        pruned = 0
        if os.path.isdir(bdir):
            pruned += self._prune(os.path.join(bdir, "db-snapshot-*"), 20)
            pruned += self._prune(os.path.join(bdir, "delivery-content.*"), 6)
            pruned += self._prune(os.path.join(bdir, "credential-secret.*"), 4)
            pruned += self._prune(os.path.join(bdir, "jwt-secret.*"), 4)
        rotated = False
        try:
            if os.path.exists(self.log_file) and os.path.getsize(self.log_file) > DEFAULTS["guardian_log_max_bytes"]:
                with open(self.log_file, "r", encoding="utf-8", errors="ignore") as f:
                    tail = f.readlines()[-200:]
                with open(self.log_file, "w", encoding="utf-8") as f:
                    f.writelines(tail)
                rotated = True
        except OSError:
            pass
        self.log(f"MAINTENANCE done: old log dirs removed={removed}, "
                 f"backups pruned={pruned}, guardian.log rotated={rotated}")

    # ---------- alerts ----------
    def popup(self, title, text, timeout_ms=0):
        if self.no_popup or sys.platform != "win32":
            return

        def _show():
            try:
                user32 = ctypes.windll.user32
                flags = 0x30 | 0x40000 | 0x10000  # ICONWARNING | TOPMOST | SETFOREGROUND
                user32.MessageBoxW.argtypes = [ctypes.c_void_p, ctypes.c_wchar_p, ctypes.c_wchar_p, ctypes.c_uint]
                if timeout_ms:
                    user32.MessageBoxTimeoutW.argtypes = [
                        ctypes.c_void_p, ctypes.c_wchar_p, ctypes.c_wchar_p,
                        ctypes.c_uint, ctypes.c_uint16, ctypes.c_uint32,
                    ]
                    user32.MessageBoxTimeoutW(0, text, title, flags, 0, int(timeout_ms))
                else:
                    user32.MessageBoxW(0, text, title, flags)
            except Exception as e:
                self.log(f"WARN popup failed: {type(e).__name__}")

        threading.Thread(target=_show, daemon=True).start()
        try:
            import winsound
            winsound.MessageBeep(winsound.MB_ICONEXCLAMATION)
        except Exception:
            pass

    # ---------- account watchdog ----------
    def _read_log_tail(self):
        now = datetime.now()
        days = [now.strftime("%Y-%m-%d")]
        if now.hour == 0 and now.minute < 10:
            days.append((now - timedelta(days=1)).strftime("%Y-%m-%d"))
        lines = []
        for d in days:
            p = os.path.join(self.dir, "logs", d, "all.log")
            if not os.path.exists(p):
                continue
            try:
                size = os.path.getsize(p)
                with open(p, "rb") as f:
                    if size > DEFAULTS["log_tail_bytes"]:
                        f.seek(size - DEFAULTS["log_tail_bytes"])
                        chunk = f.read().decode("utf-8", "replace").split("\n", 1)[-1]
                    else:
                        chunk = f.read().decode("utf-8", "replace")
                lines.extend(chunk.splitlines())
            except OSError:
                pass
        return lines

    def _account_info(self, aid):
        db = os.path.join(self.dir, "dbdata", "xianyu_assistant.db")
        status, nickname = None, f"account{aid}"
        try:
            con = sqlite3.connect(f"file:{self._uri(db)}?mode=ro", uri=True, timeout=3)
            row = con.execute(
                "select cookie_status from xianyu_cookie where xianyu_account_id=?", (aid,)
            ).fetchone()
            if row:
                status = row[0]
            row = con.execute("select nickname from xianyu_account where id=?", (aid,)).fetchone()
            if row and row[0]:
                nickname = row[0]
            con.close()
        except Exception:
            pass
        return status, nickname

    def evaluate(self, aid, lines):
        now = datetime.now()
        tag = f"账号{aid}"
        fail, offline_ev, online_ev = 0, False, False
        for line in lines:
            if tag not in line:
                continue
            m = TS_RE.match(line)
            if not m:
                continue
            try:
                ts = datetime.strptime(m.group(1), "%Y-%m-%d %H:%M:%S")
            except ValueError:
                continue
            age = max(0.0, (now - ts).total_seconds())
            if age <= DEFAULTS["online_window_s"] and any(
                    k in line for k in ("重连成功", "注册成功", "已发送初始心跳")):
                online_ev = True
            if age <= DEFAULTS["offline_window_s"] and any(k in line for k in (
                    "停止保活重连", "Cookie已确认无法自动续期", "Cookie状态已更新为2",
                    "Cookie已过期", "Cookie 已过期")):
                offline_ev = True
            if age <= DEFAULTS["fail_window_s"] and any(k in line for k in (
                    "重连失败", "启动WebSocket失败", "获取accessToken失败", "accessToken获取失败",
                    "Token刷新失败")):
                fail += 1
        cookie_status, nickname = self._account_info(aid)
        if cookie_status == 2 or offline_ev:
            state = "offline"
        elif fail >= DEFAULTS["fail_threshold"]:
            state = "unstable"
        elif cookie_status == 1 or online_ev:
            state = "online"
        else:
            state = "unknown"
        return {"account": aid, "nickname": nickname, "state": state,
                "cookie_status": cookie_status, "fail_count": fail}

    def check_accounts(self):
        lines = self._read_log_tail()
        for aid in self.watch:
            info = self.evaluate(aid, lines)
            state = info["state"]
            st = ACC_STATE.setdefault(aid, {"state": None, "last_alert": 0.0, "last_popup": 0.0})
            prev = st["state"]
            now = time.time()
            if state in ("offline", "unstable"):
                # 防抖：Cookie 过期时 cookie_status 可能在 1↔2 间反复跳变（自动续期循环），
                # "状态变化即弹窗"会绕过 2h 冷却导致每个轮询周期弹一次。
                # 规则：任何两次弹窗至少间隔 min_popup_gap_s；Cookie 过期(=2)重复期只写日志。
                expired = info["cookie_status"] == 2
                first_seen = prev != state
                due_repeat = (now - st["last_alert"]) >= DEFAULTS["alert_repeat_s"]
                gap_ok = (now - st["last_popup"]) >= DEFAULTS["min_popup_gap_s"]
                if (first_seen or due_repeat) and gap_ok:
                    if state == "offline":
                        title = f"闲鱼控制台：账号 {aid} 已离线"
                        body = (
                            f"账号 {aid} 已离线：Cookie 过期或自动重连已停止。\n"
                            "从此刻起买家下单不会自动发货，请尽快处理：\n\n"
                            f"1. 打开 http://localhost:{self.port}\n"
                            "2. 进入账号管理/连接管理重新扫码登录\n\n"
                            "（本提醒来自 guardian，每 2 小时最多弹一次）"
                        )
                    else:
                        title = f"闲鱼控制台：账号 {aid} 连接异常"
                        body = (
                            f"账号 {aid} 近 15 分钟有 {info['fail_count']} 次 Token/重连失败，"
                            "可能即将掉线。\n\n"
                            f"请打开 http://localhost:{self.port} 查看连接状态；"
                            "若已掉线请重新扫码。\n"
                            "（本提醒来自 guardian，每 2 小时最多弹一次）"
                        )
                    msg = (f"ALERT {state.upper()} account={aid} "
                           f"cookie_status={info['cookie_status']} fails={info['fail_count']}")
                    self.log(msg)
                    self.alert_log_write(msg)
                    # Cookie 过期是慢过程：首次发现弹一次即可，重复期只写日志；
                    # 意外掉线/连接异常保持周期性弹窗
                    if first_seen or not expired:
                        self.popup(title, body)
                    st["last_popup"] = now
                    st["last_alert"] = now
            if prev != state:
                self.log(f"ACCOUNT STATE account {aid}: {prev} -> {state} "
                         f"(cookie_status={info['cookie_status']}, fails={info['fail_count']})")
                if prev == "offline" and state == "online":
                    self.log(f"ACCOUNT RECOVERED account {aid}")
            if state == "online":
                st["last_alert"] = 0.0
            st["state"] = state

    # ---------- main loop ----------
    def run(self):
        if not self.acquire_lock():
            self.log("another live guardian detected, exiting silently")
            return
        self.log(f"=== Guardian started (pid={os.getpid()}, dir={self.dir}, "
                 f"port={self.port}, watch={self.watch}) ===")
        if not self.service_alive():
            self.log("Cold start: service is down, launching...")
            self.relaunch()
            self.wait_until_up()
        next_maint = 0.0
        next_snap = time.time() + DEFAULTS["snapshot_interval_s"]
        while True:
            now = time.time()
            if now >= next_maint:
                try:
                    self.maintenance()
                except Exception as e:
                    self.log(f"ERROR maintenance failed: {e}")
                next_maint = now + DEFAULTS["maintenance_interval_s"]
            if now >= next_snap:
                try:
                    self.snapshot()
                except Exception as e:
                    self.log(f"ERROR snapshot failed: {e}")
                next_snap = now + DEFAULTS["snapshot_interval_s"]
            if not self.service_alive():
                self.log(f"DETECTED port {self.port} not responding, service is DOWN")
                self.relaunch()
                self.wait_until_up()
            else:
                try:
                    self.check_accounts()
                except Exception as e:
                    self.log(f"ERROR account watchdog failed: {e}")
            time.sleep(self.interval)


def parse_args(argv=None):
    parser = argparse.ArgumentParser(description="XianyuConsole Windows guardian")
    parser.add_argument("--console-dir", default=os.path.dirname(os.path.abspath(__file__)))
    parser.add_argument("--port", type=int, default=DEFAULTS["port"])
    parser.add_argument("--watch", default=DEFAULTS["watch"], help="comma separated account ids")
    parser.add_argument("--interval", type=int, default=DEFAULTS["interval"])
    parser.add_argument("--no-popup", action="store_true")
    parser.add_argument("--check", action="store_true", help="evaluate accounts once and exit")
    parser.add_argument("--self-test", action="store_true", help="show a 3s test popup and exit")
    return parser.parse_args(argv)


if __name__ == "__main__":
    ns = parse_args()
    g = Guardian(ns.console_dir, ns)
    if ns.check:
        log_lines = g._read_log_tail()
        for account_id in g.watch:
            print(g.evaluate(account_id, log_lines))
    elif ns.self_test:
        g.popup("Guardian self-test", "Popup channel works (auto-closes in 3s).", timeout_ms=3000)
        time.sleep(4)
    else:
        g.run()
