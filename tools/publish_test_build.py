#!/usr/bin/env python3
"""Put a finished build on the Releases page, as a public pre-release.

It publishes the very file that the automated try-out ran, so that a device's
browser can download it without signing in to GitHub. It refuses a build that
didn't pass everything or wasn't made from main in this repository. The text
comes from docs/TEST_BUILD_NOTES.md.

.github/workflows/publish.yml runs this. It needs GitHub's gh tool and the
Android build tools.

Usage:
    python3 tools/publish_test_build.py --repo OWNER/NAME              # the newest build
    python3 tools/publish_test_build.py --repo OWNER/NAME --build 33
"""
import argparse
import hashlib
import json
import os
import re
import string
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.request
from pathlib import Path

NOTES = Path(__file__).resolve().parent.parent / "docs" / "TEST_BUILD_NOTES.md"
APP_ID = "com.aotr.app"
# The try-out is allowed to fail without failing the build, so look at each job
JOBS = {"build", "Try the launcher on Android 13"}


def gh(*args) -> str:
    return subprocess.run(["gh", *args], check=True, stdout=subprocess.PIPE, text=True).stdout


def refuse(reason: str):
    print(f"::error title=Not published::{reason}")
    sys.exit(1)


def find_build(repo: str, number: int | None) -> dict:
    """The build with this number, or the newest one."""
    page = 1
    while True:
        path = f"repos/{repo}/actions/workflows/build.yml/runs?branch=main&per_page=100&page={page}"
        runs = json.loads(gh("api", path))["workflow_runs"]
        for run in runs:
            # A pull request from someone else's copy can come from a branch called main too
            source = (run["head_repository"] or {}).get("full_name")
            if run["event"] == "pull_request" or source != repo:
                continue
            if number in (None, run["run_number"]):
                return run
        if len(runs) < 100:
            refuse(f"There is no build {number} of main." if number else "There is no build of main.")
        page += 1


def check_build(repo: str, run: dict):
    number = run["run_number"]
    if run["status"] != "completed":
        refuse(f"Build {number} is still running. Try again when it is done.")
    jobs = json.loads(gh("api", f"repos/{repo}/actions/runs/{run['id']}/jobs"))["jobs"]
    not_passed = JOBS - {job["name"] for job in jobs if job["conclusion"] == "success"}
    if not_passed:
        refuse(f"Build {number} did not pass: {', '.join(sorted(not_passed))}.")


def check_workflows(repo: str, run: dict):
    """GitHub doesn't let a workflow tag a commit whose workflow files are different from the ones on main."""
    files = json.loads(gh("api", f"repos/{repo}/compare/{run['head_sha']}...main"))["files"]
    changed = sorted(file["filename"] for file in files if file["filename"].startswith(".github/workflows/"))
    if changed:
        refuse(f"These files are newer than build {run['run_number']}, so GitHub wouldn't allow it. Start a new build first: {', '.join(changed)}")


def read_version(apk: Path) -> str:
    """The version that Android shows for this app."""
    folders = (Path(os.environ["ANDROID_HOME"]) / "build-tools").iterdir()
    newest = max(folders, key=lambda folder: [int(part) for part in re.findall(r"\d+", folder.name)])
    facts = subprocess.run([newest / "aapt2", "dump", "badging", apk],
                           check=True, stdout=subprocess.PIPE, text=True).stdout
    match = re.search(r"^package: name='([^']*)' versionCode='\d+' versionName='([^']*)'", facts, re.M)
    if not match or match[1] != APP_ID:
        refuse(f"{apk.name} is not this app.")
    return match[2]


def write_notes(**names) -> str:
    text = re.sub(r"\A<!--.*?-->\s*", "", NOTES.read_text(encoding="utf-8"), flags=re.S)
    return string.Template(text).substitute(names)


def checksum(stream) -> str:
    result = hashlib.sha256()
    while block := stream.read(1 << 20):
        result.update(block)
    return result.hexdigest()


def download_checksum(url: str) -> str:
    """Download the way a visitor does, without signing in."""
    for attempt in range(6):
        try:
            with urllib.request.urlopen(url, timeout=60) as reply:
                return checksum(reply)
        except urllib.error.URLError as error:
            problem = error
            time.sleep(10)
    print(f"::error title=Published, but the download fails::{url}: {problem}")
    sys.exit(1)


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--repo", required=True, help="OWNER/NAME")
    parser.add_argument("--build", type=int, help="build number")
    args = parser.parse_args()
    repo = args.repo

    run = find_build(repo, args.build)
    number, commit = run["run_number"], run["head_sha"]
    for tag in gh("api", "--paginate", f"repos/{repo}/releases", "--jq", ".[].tag_name").split():
        if tag.endswith(f"-dev.{number}"):
            print(f"::notice title=Build {number} is published already::https://github.com/{repo}/releases/tag/{tag}")
            return
    check_build(repo, run)
    check_workflows(repo, run)

    with tempfile.TemporaryDirectory() as folder:
        gh("run", "download", str(run["id"]), "--repo", repo, "--name", f"aotr-android-dev-{number}", "--dir", folder)
        [apk] = Path(folder).glob("*.apk")
        version = read_version(apk)
        tag = f"v{version}"
        apk = apk.rename(apk.with_name(f"aotr-android-{version}.apk"))
        with open(apk, "rb") as file:
            expected = checksum(file)
        page = f"https://github.com/{repo}/releases/tag/{tag}"
        url = f"https://github.com/{repo}/releases/download/{tag}/{apk.name}"
        size = f"{apk.stat().st_size / 1e6:.0f} MB"
        notes = Path(folder) / "notes.md"
        notes.write_text(write_notes(repo=repo, build=number, commit=commit, run=run["html_url"],
                                     file=apk.name, url=url, size=size), encoding="utf-8")
        gh("release", "create", tag, str(apk), "--repo", repo, "--target", commit, "--prerelease",
           "--title", f"Test build {number}", "--notes-file", str(notes))

    if download_checksum(url) != expected:
        print(f"::error title=Published, but the download is damaged::{url}")
        sys.exit(1)
    print(f"::notice title=Published test build {number}::{page}%0A{url}%0A{size}, SHA-256 {expected}")


if __name__ == "__main__":
    main()
