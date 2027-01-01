# -*- coding: utf-8 -*-
"""
Universal FitLog release packaging & hash backfill script (clean UTF-8, version-auto-detect).
Run AFTER `gradlew.bat assembleOwnerRelease assembleFriendRelease` succeeds:
    python -X utf8 FitLogAndroid/scripts/package_release.py
What it does:
  1. Reads versionCode & versionName directly from app/build.gradle.kts (single source of truth, never hardcoded in script!).
  2. Asserts via `aapt dump badging` that each APK has expected applicationId, exact versionCode & versionName.
  3. Copies to workspace root as `FitLog-v<versionName>-owner.apk` / `FitLog-v<versionName>-friend.apk` (never overwrites any other version's APKs).
  4. Verifies release dex contains no DebugFoodPreviewActivity or SafeDialogDbg, and cert SHA-256 == bc4b85d2....
  5. Backfills size & SHA-256 in `安装与使用说明-V<versionName>.md` and independently re-verifies by re-reading & re-hashing.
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
EXPECTED_CERT = "bc4b85d2fbf31de51c43508c1cf6f274c1060d49f7b1497815790ea90f0a1a41"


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


def read_version():
    bg = open(os.path.join(PROJ, r"app\build.gradle.kts"), encoding="utf-8").read()
    vc = re.search(r"^\s*versionCode\s*=\s*(\d+)", bg, re.M)
    vn = re.search(r'^\s*versionName\s*=\s*"([^"]+)"', bg, re.M)
    assert vc and vn, "Cannot parse versionCode/versionName from build.gradle.kts"
    return int(vc.group(1)), vn.group(1)


def assert_clean_and_badging(apk: str, expected_pkg: str, vc: int, vn: str):
    with zipfile.ZipFile(apk) as z:
        for n in z.namelist():
            if n.startswith("classes") and n.endswith(".dex"):
                data = z.read(n)
                assert b"DebugFoodPreviewActivity" not in data, f"Debug preview leaked into {apk}"
                assert b"SafeDialogDbg" not in data, f"Temporary log leaked into {apk}"
    aapt = find_tool("aapt")
    r = subprocess.run([aapt, "dump", "badging", apk], capture_output=True, text=True)
    assert r.returncode == 0, f"aapt failed: {r.stderr}"
    first = r.stdout.splitlines()[0]
    assert f"name='{expected_pkg}'" in first, f"Package mismatch: {first}"
    assert f"versionCode='{vc}'" in first and f"versionName='{vn}'" in first, f"Version mismatch (expected {vc}/{vn}): {first}"
    print(f"[OK] badging verified: {first[:115]}")


def main():
    vc, vn = read_version()
    doc_p = os.path.join(ROOT, f"安装与使用说明-V{vn}.md")
    assert os.path.exists(doc_p), f"Missing user guide for V{vn}: {doc_p} (create it with hash placeholder lines before packaging)"

    pairs = [
        ("owner", os.path.join(PROJ, r"app\build\outputs\apk\owner\release\app-owner-release.apk"),
         os.path.join(ROOT, f"FitLog-v{vn}-owner.apk"), "com.personal.fitlog"),
        ("friend", os.path.join(PROJ, r"app\build\outputs\apk\friend\release\app-friend-release.apk"),
         os.path.join(ROOT, f"FitLog-v{vn}-friend.apk"), "com.personal.fitlog.friend"),
    ]
    for _, src, dst, pkg in pairs:
        assert os.path.exists(src), f"Missing release APK: {src}"
        assert_clean_and_badging(src, pkg, vc, vn)
        shutil.copyfile(src, dst)

    apksigner = find_tool("apksigner")
    env = dict(os.environ, JAVA_HOME=r"D:\dev-tools\jdk-21")
    for label, _, dst, _ in pairs:
        r = subprocess.run([apksigner, "verify", "--print-certs", dst], capture_output=True, text=True, env=env)
        assert r.returncode == 0, f"apksigner failed: {r.stderr}"
        m = re.search(r"SHA-256 digest:\s*([0-9a-fA-F]+)", r.stdout)
        assert m and m.group(1).lower() == EXPECTED_CERT, f"Cert mismatch on {label}: {r.stdout}"
        print(f"[OK] {label} signature cert verified: {m.group(1).lower()}")

    doc = open(doc_p, encoding="utf-8").read()
    for label_cn, label, src, dst, pkg in [
        ("自用版", "owner", pairs[0][1], pairs[0][2], pairs[0][3]),
        ("朋友版", "friend", pairs[1][1], pairs[1][2], pairs[1][3]),
    ]:
        b = os.path.getsize(dst)
        sha = sha256_file(dst)
        mb = f"{b / (1024 * 1024):.2f} MB"
        pattern = rf"{label_cn} `FitLog-v{re.escape(vn)}-{label}\.apk`：大小 `[^`]*`，文件 SHA-256：`[0-9a-f]+`"
        repl = f"{label_cn} `FitLog-v{vn}-{label}.apk`：大小 `{mb}（{b:,} 字节）`，文件 SHA-256：`{sha}`"
        doc, n = re.subn(pattern, repl, doc)
        assert n == 1, f"Hash line for {label} matched {n} times in {doc_p}"
    open(doc_p, "w", encoding="utf-8").write(doc)

    re_doc = open(doc_p, encoding="utf-8").read()
    for _, _, dst, _ in pairs:
        s = sha256_file(dst)
        assert s in re_doc and sha256_file(dst) == s
    print(f"[OK] V{vn} (versionCode={vc}) packages verified & hashes written to {os.path.basename(doc_p)}")
    for label, _, dst, _ in pairs:
        print(f"  {label}: {os.path.basename(dst)}  {os.path.getsize(dst):,} bytes  SHA-256={sha256_file(dst)}")


if __name__ == "__main__":
    main()
