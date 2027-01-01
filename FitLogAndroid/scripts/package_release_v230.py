# -*- coding: utf-8 -*-
"""
FitLog V2.3.0 release packaging & hash backfill script (clean UTF-8, handover canonical).
Run AFTER `gradlew.bat assembleOwnerRelease assembleFriendRelease` succeeds:
    python -X utf8 FitLogAndroid/scripts/package_release_v230.py
What it does:
  1. Uses aapt dump badging to assert versionCode='5', versionName='2.3.0' and exact applicationId of each APK (never mislabel!).
  2. Copies owner/friend release APKs to workspace root as FitLog-v2.3.0-*.apk (never touches V1/V2.0/V2.1/V2.2 historical APKs).
  3. Verifies both APKs are signed with cert SHA-256 bc4b85d2... (same cert since V1, enables install -r overwrite).
  4. Verifies debug-only preview Activity is NOT present in release dex.
  5. Updates size & SHA-256 in `安装与使用说明-V2.3.md` and verifies by re-reading the file and re-hashing the APKs.
"""
import hashlib
import os
import re
import shutil
import subprocess
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
PROJ = os.path.dirname(HERE)
ROOT = os.path.dirname(PROJ)

OWNER_SRC = os.path.join(PROJ, r"app\build\outputs\apk\owner\release\app-owner-release.apk")
FRIEND_SRC = os.path.join(PROJ, r"app\build\outputs\apk\friend\release\app-friend-release.apk")
OWNER_DST = os.path.join(ROOT, "FitLog-v2.3.0-owner.apk")
FRIEND_DST = os.path.join(ROOT, "FitLog-v2.3.0-friend.apk")
EXPECTED_CERT = "bc4b85d2fbf31de51c43508c1cf6f274c1060d49f7b1497815790ea90f0a1a41"
DOC_P = os.path.join(ROOT, "安装与使用说明-V2.3.md")


def sha256_file(p: str) -> str:
    h = hashlib.sha256()
    with open(p, "rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def find_tool(name: str) -> str:
    bt_root = r"D:\Android\Sdk\build-tools"
    for v in sorted(os.listdir(bt_root), reverse=True):
        for cand in (os.path.join(bt_root, v, name + ".bat"), os.path.join(bt_root, v, name + ".exe"), os.path.join(bt_root, v, name)):
            if os.path.exists(cand):
                return cand
    raise FileNotFoundError(f"{name} not found under D:\\Android\\Sdk\\build-tools")


def assert_release_clean(apk: str, expected_pkg: str):
    with zipfile.ZipFile(apk) as z:
        for n in z.namelist():
            if n.startswith("classes") and n.endswith(".dex"):
                data = z.read(n)
                assert b"DebugFoodPreviewActivity" not in data, f"Debug preview leaked into {apk}"
                assert b"SafeDialogDbg" not in data, f"Temporary diagnostic log leaked into {apk}"
    aapt = find_tool("aapt")
    r = subprocess.run([aapt, "dump", "badging", apk], capture_output=True, text=True, env=dict(os.environ, JAVA_HOME=r"D:\dev-tools\jdk-21"))
    assert r.returncode == 0, f"aapt dump badging failed: {r.stderr}"
    first = r.stdout.splitlines()[0]
    assert f"name='{expected_pkg}'" in first, f"Package mismatch on {apk}: {first}"
    assert "versionCode='5'" in first and "versionName='2.3.0'" in first, f"Version mismatch on {apk} (expected 5 / 2.3.0): {first}"
    print(f"[OK] badging verified ({expected_pkg}): {first[:110]}")


def main():
    for p in (OWNER_SRC, FRIEND_SRC):
        assert os.path.exists(p), f"Missing release APK: {p} (run assembleOwnerRelease assembleFriendRelease first)"
    assert_release_clean(OWNER_SRC, "com.personal.fitlog")
    assert_release_clean(FRIEND_SRC, "com.personal.fitlog.friend")
    shutil.copyfile(OWNER_SRC, OWNER_DST)
    shutil.copyfile(FRIEND_SRC, FRIEND_DST)

    apksigner = find_tool("apksigner")
    env = dict(os.environ, JAVA_HOME=r"D:\dev-tools\jdk-21")
    for label, p in (("owner", OWNER_DST), ("friend", FRIEND_DST)):
        r = subprocess.run([apksigner, "verify", "--print-certs", p], capture_output=True, text=True, env=env)
        assert r.returncode == 0, f"apksigner failed: {r.stderr}"
        m = re.search(r"SHA-256 digest:\s*([0-9a-fA-F]+)", r.stdout)
        assert m and m.group(1).lower() == EXPECTED_CERT, f"Cert mismatch on {label}: {r.stdout}"
        print(f"[OK] {label} signature cert verified: {m.group(1).lower()}")

    o_b, f_b = os.path.getsize(OWNER_DST), os.path.getsize(FRIEND_DST)
    o_sha, f_sha = sha256_file(OWNER_DST), sha256_file(FRIEND_DST)
    o_mb, f_mb = f"{o_b / (1024 * 1024):.2f} MB", f"{f_b / (1024 * 1024):.2f} MB"

    doc = open(DOC_P, encoding="utf-8").read()
    doc, n1 = re.subn(
        r"自用版 `FitLog-v2\.3\.0-owner\.apk`：大小 `[^`]*`，文件 SHA-256：`[0-9a-f]+`",
        f"自用版 `FitLog-v2.3.0-owner.apk`：大小 `{o_mb}（{o_b:,} 字节）`，文件 SHA-256：`{o_sha}`",
        doc,
    )
    doc, n2 = re.subn(
        r"朋友版 `FitLog-v2\.3\.0-friend\.apk`：大小 `[^`]*`，文件 SHA-256：`[0-9a-f]+`",
        f"朋友版 `FitLog-v2.3.0-friend.apk`：大小 `{f_mb}（{f_b:,} 字节）`，文件 SHA-256：`{f_sha}`",
        doc,
    )
    assert n1 == 1 and n2 == 1, "Hash lines not found or ambiguous in 安装与使用说明-V2.3.md"
    open(DOC_P, "w", encoding="utf-8").write(doc)

    re_doc = open(DOC_P, encoding="utf-8").read()
    assert o_sha in re_doc and f_sha in re_doc and sha256_file(OWNER_DST) == o_sha and sha256_file(FRIEND_DST) == f_sha
    print(f"[OK] OWNER  {o_b:,} bytes  SHA-256={o_sha}")
    print(f"[OK] FRIEND {f_b:,} bytes  SHA-256={f_sha}")
    print("[OK] 安装与使用说明-V2.3.md hashes updated and independently verified.")
    for old in ("FitLog-v1.0.0-release.apk", "FitLog-v2.0.0-release.apk", "FitLog-v2.1.0-owner.apk", "FitLog-v2.1.0-friend.apk", "FitLog-v2.2.0-owner.apk", "FitLog-v2.2.0-friend.apk"):
        p = os.path.join(ROOT, old)
        print(f"[INFO] Old APK {old}: exists={os.path.exists(p)}")


if __name__ == "__main__":
    main()
