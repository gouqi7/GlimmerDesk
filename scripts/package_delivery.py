#!/usr/bin/env python3
"""Package one GlimmerDesk APK with its release notes, visual asset, and SHA-256 checksum."""

import argparse
from datetime import date
import hashlib
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
PNG_SIGNATURE = b"\x89PNG\r\n\x1a\n"
DEFAULT_APP_ID = "app.glimmerdesk"


def apk_metadata(apk: Path, aapt: Path) -> tuple[str, str, str, str]:
    badging = subprocess.check_output([str(aapt), "dump", "badging", str(apk)]).decode("utf-8", errors="replace")
    package_line = next(line for line in badging.splitlines() if line.startswith("package: "))
    package = re.search(r"\bname='([^']+)'", package_line).group(1)
    version = re.search(r"\bversionName='([^']+)'", package_line).group(1)
    version_code = re.search(r"\bversionCode='(\d+)'", package_line).group(1)
    min_sdk = re.search(r"^sdkVersion:'(\d+)'", badging, re.MULTILINE).group(1)
    return package, version, version_code, min_sdk


def resolve_build_tools(sdk: Path) -> tuple[Path, Path]:
    build_tools_root = sdk.resolve() / "build-tools"
    if not build_tools_root.is_dir():
        raise FileNotFoundError(f"Android build-tools directory missing: {build_tools_root}")
    candidates = sorted(build_tools_root.iterdir(), reverse=True)
    for folder in candidates:
        aapt = folder / ("aapt.exe" if os.name == "nt" else "aapt")
        signer = folder / ("apksigner.bat" if os.name == "nt" else "apksigner")
        if aapt.is_file() and signer.is_file():
            return aapt, signer
    raise FileNotFoundError(f"aapt / apksigner not found under {build_tools_root}")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", type=Path, required=True)
    parser.add_argument("--notes", type=Path, required=True, help="UTF-8 Markdown release notes")
    parser.add_argument("--image", type=Path, required=True, help="PNG screenshot or icon/preview")
    parser.add_argument("--image-kind", choices=("screenshot", "preview"), required=True)
    parser.add_argument("--video", type=Path, help="Optional MP4 demo")
    parser.add_argument("--date", required=True, help="Build date YYYY-MM-DD")
    parser.add_argument("--expected-package", default=DEFAULT_APP_ID, help="Enforce permanent applicationId")
    parser.add_argument("--output", type=Path, default=ROOT / "dist")
    parser.add_argument("--sdk", type=Path, default=os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT"))
    parser.add_argument("--overwrite", action="store_true", help="Replace an existing directory of the same version/date")
    args = parser.parse_args()

    try:
        stamp = date.fromisoformat(args.date).isoformat()
    except ValueError:
        parser.error("--date must be YYYY-MM-DD")
    if stamp != args.date:
        parser.error("--date must be YYYY-MM-DD")
    if args.sdk is None:
        parser.error("provide --sdk or set ANDROID_HOME")
    aapt, signer = resolve_build_tools(args.sdk)
    args.apk = args.apk.resolve()
    if not args.apk.is_file():
        parser.error(f"APK not found: {args.apk}")
    with args.image.open("rb") as image:
        if image.read(8) != PNG_SIGNATURE:
            parser.error("--image must be a PNG")
    notes = args.notes.read_text(encoding="utf-8-sig").strip()
    if not notes:
        parser.error("--notes cannot be empty")
    if args.video and (not args.video.is_file() or args.video.suffix.lower() != ".mp4"):
        parser.error("--video must be an existing MP4")

    package, version, code, min_sdk = apk_metadata(args.apk, aapt)
    if args.expected_package and package != args.expected_package:
        parser.error(f"APK package {package} != expected {args.expected_package} (breaks in-place upgrade!)")
    version_label, _, _ = version.partition("+")
    if not re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+(?:-[0-9A-Za-z.-]+)?", version_label):
        parser.error(f"unsupported APK versionName: {version}")
    subprocess.run([str(signer), "verify", str(args.apk)], check=True)

    stem = f"GlimmerDesk-v{version_label}-{stamp}"
    apk_name = f"{stem}.apk"
    image_name = f"{args.image_kind}.png"
    args.output.mkdir(parents=True, exist_ok=True)
    dest = args.output.resolve() / stem
    if dest.exists():
        if args.overwrite:
            shutil.rmtree(dest)
        else:
            parser.error(f"already archived: {dest}")

    image_caption = (
        "应用运行截图（来源见版本说明）" if args.image_kind == "screenshot" else "应用图标／效果示意"
    )
    video_link = "\n- [演示视频](demo.mp4)" if args.video else ""
    with tempfile.TemporaryDirectory(prefix=".glimmerdesk-", dir=args.output) as temp:
        bundle = Path(temp) / stem
        bundle.mkdir()
        packaged_apk = bundle / apk_name
        shutil.copyfile(args.apk, packaged_apk)
        with packaged_apk.open("rb") as stream:
            digest = hashlib.file_digest(stream, "sha256").hexdigest()
        (bundle / f"{apk_name}.sha256").write_text(f"{digest}  {apk_name}\n", encoding="ascii", newline="\n")
        shutil.copyfile(args.image, bundle / image_name)
        if args.video:
            shutil.copyfile(args.video, bundle / "demo.mp4")
        (bundle / "README.md").write_text(
            f"# {stem}\n\n"
            f"- [安装包]({apk_name}) · [SHA-256]({apk_name}.sha256)\n"
            f"- 构建日期：{stamp}\n"
            f"- APK 版本：`{version}`（`versionCode {code}`）\n"
            f"- 固定应用 ID：`{package}` · 最低 Android API：{min_sdk}{video_link}\n\n"
            f"![{image_caption}]({image_name})\n\n{notes}\n",
            encoding="utf-8",
            newline="\n",
        )
        bundle.rename(dest)
    print(dest)


if __name__ == "__main__":
    main()
