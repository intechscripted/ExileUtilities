"""Stage a tested build locally, or verify the assets for a GitHub release tag."""
import argparse
import hashlib
import json
import re
import shutil
from pathlib import Path
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("action", choices=["stage", "check"])
parser.add_argument("tag", nargs="?")
args = parser.parse_args()
source = json.loads((ROOT / "src/main/resources/fabric.mod.json").read_text(encoding="utf-8"))
version = source["version"]
if not re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+", version):
    parser.error("Expected a numeric major.minor.patch version.")
tag = "v" + version
if args.action == "check" and args.tag != tag:
    parser.error(f"The source version requires tag {tag}.")
folder = ROOT / "release"
name = f"ExileUtilities-{version}.jar"
jar = (ROOT / "build" if args.action == "stage" else folder) / name
with ZipFile(jar) as archive:
    if archive.testzip() or json.loads(archive.read("fabric.mod.json")) != source:
        parser.error("The JAR is damaged or its Fabric metadata differs from the source.")
notes = (folder / "Release-notes.md").read_text(encoding="utf-8")
if not notes.splitlines() or notes.splitlines()[0] != f"# ExileUtilities {version}" or not notes.partition("\n")[2].strip():
    parser.error("Update release/Release-notes.md with the version heading and player-facing changes.")
digest = hashlib.sha256(jar.read_bytes()).hexdigest() + "  " + name
checksum = folder / "SHA256SUMS.txt"
if args.action == "stage":
    shutil.copyfile(jar, folder / name)
    checksum.write_text(digest + "\n", encoding="ascii")
    for previous in folder.glob("ExileUtilities-*.jar"):
        if previous.name != name and re.fullmatch(r"ExileUtilities-[0-9]+\.[0-9]+\.[0-9]+\.jar", previous.name):
            previous.unlink()
elif checksum.read_text(encoding="ascii").strip() != digest:
    parser.error("The tested JAR and the recorded checksum differ.")
print(f"Release assets ready for {tag}.")
