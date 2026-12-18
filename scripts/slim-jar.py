#!/usr/bin/env python3
"""Windows 发布包瘦身：把 Spring Boot fat JAR 内嵌的 Playwright driver-bundle 裁到仅剩 Windows x64。

背景：Playwright 的 driver-bundle 同时带 win32_x64 / mac / mac-arm64 / linux / linux-arm64
五份 Node 运行时，未裁剪时约 205 MB，占整个 JAR 的三分之二；Windows 版只需要
driver/win32_x64/node.exe（约 35 MB）。

用法：
    python scripts/slim-jar.py target/XianYuSellerConsole-3.5.34.jar
    python scripts/slim-jar.py            # 自动找 target/XianYuSellerConsole-*.jar（排除 *.original）

脚本会原地改写 JAR（先写临时文件再原子替换），并重新生成同目录的 .jar.sha256。
重复执行是幂等的：已经裁过的 JAR 不会再改，只会重写校验文件。
"""

from __future__ import annotations

import glob
import hashlib
import io
import os
import re
import sys
import zipfile

DRIVER_BUNDLE_RE = re.compile(r"^BOOT-INF/lib/driver-bundle-[^/]+\.jar$")
# 仅保留 Windows x64 运行时与元数据
KEEP_IN_BUNDLE = re.compile(r"^(driver/win32_x64/.*|META-INF/.*)$")


def find_jar() -> str:
    candidates = [
        p for p in glob.glob(os.path.join("target", "XianYuSellerConsole-*.jar"))
        if not p.endswith(".original")
    ]
    if not candidates:
        raise SystemExit("找不到 target/XianYuSellerConsole-*.jar，请先执行 mvnw package")
    return max(candidates, key=os.path.getmtime)


def slim_bundle(orig: bytes) -> bytes:
    """把 driver-bundle jar 裁到仅剩 Windows x64，返回新的 jar 字节。"""
    buf = io.BytesIO()
    with zipfile.ZipFile(io.BytesIO(orig)) as zin, zipfile.ZipFile(buf, "w") as zout:
        for item in zin.infolist():
            if not KEEP_IN_BUNDLE.match(item.filename):
                continue
            data = zin.read(item.filename)
            zi = zipfile.ZipInfo(item.filename, date_time=item.date_time)
            zi.external_attr = item.external_attr
            zi.compress_type = zipfile.ZIP_STORED if item.is_dir() else zipfile.ZIP_DEFLATED
            zout.writestr(zi, data, compress_type=zi.compress_type, compresslevel=9)
    return buf.getvalue()


def sha256_of(path: str) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def main() -> int:
    jar = sys.argv[1] if len(sys.argv) > 1 else find_jar()
    if not os.path.isfile(jar):
        raise SystemExit(f"JAR 不存在: {jar}")

    with zipfile.ZipFile(jar) as zin:
        targets = [i for i in zin.infolist() if DRIVER_BUNDLE_RE.match(i.filename)]
        if len(targets) != 1:
            raise SystemExit(f"JAR 内应恰好有 1 个 driver-bundle，实际 {len(targets)} 个")
        target = targets[0]
        orig_bundle = zin.read(target.filename)

    with zipfile.ZipFile(io.BytesIO(orig_bundle)) as b:
        names = b.namelist()
        already_slim = not any(
            n.endswith("/node") or n.startswith("driver/linux") or n.startswith("driver/mac")
            for n in names
        )

    orig_size = os.path.getsize(jar)
    if already_slim:
        print(f"已是精简包，跳过改写: {jar}")
    else:
        slimmed = slim_bundle(orig_bundle)
        tmp = jar + ".slim.tmp"
        with zipfile.ZipFile(jar) as zin, zipfile.ZipFile(tmp, "w") as zout:
            zout.comment = zin.comment
            for item in zin.infolist():
                if item.filename == target.filename:
                    zi = zipfile.ZipInfo(item.filename, date_time=item.date_time)
                    zi.external_attr = item.external_attr
                    zi.compress_type = item.compress_type  # Spring Boot 嵌套 jar 用 STORED
                    zout.writestr(zi, slimmed, compress_type=zi.compress_type)
                else:
                    zout.writestr(item, zin.read(item.filename))
        with zipfile.ZipFile(tmp) as check:
            bad = check.testzip()
            if bad:
                os.remove(tmp)
                raise SystemExit(f"重写后校验失败: {bad}")
            if len(check.infolist()) != len(zipfile.ZipFile(jar).infolist()):
                os.remove(tmp)
                raise SystemExit("重写后条目数不一致，已放弃")
        os.replace(tmp, jar)
        new_size = os.path.getsize(jar)
        print(
            f"已瘦身: {os.path.basename(jar)} {orig_size:,} -> {new_size:,} B "
            f"(-{(orig_size - new_size) / 1024 / 1024:.1f} MB, "
            f"driver-bundle {len(orig_bundle):,} -> {len(slimmed):,} B)"
        )

    digest = sha256_of(jar)
    sidecar = jar + ".sha256"
    with open(sidecar, "w", encoding="ascii", newline="\n") as f:
        f.write(f"{digest} *{os.path.basename(jar)}\n")
    print(f"sha256: {digest}")
    print(f"校验文件: {sidecar}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
