"""Rebuild ExileUtilities from the source folders using a local Windows game install."""
import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parent
VERSION = json.loads((ROOT / "src/main/resources/fabric.mod.json").read_text(encoding="utf-8"))["version"]
RELEASE = f"ExileUtilities-{VERSION}.jar"
HELPER = "exiles-shared-waypoints-1.0.0.jar"


def require_file(path):
    if not path.is_file():
        raise SystemExit(f"Missing build dependency: {path}")
    return path


def compile_java(source, classes, dependencies, work):
    classes.mkdir(parents=True)
    args_file = work / "javac.args"
    args = ["--release", "25", "-encoding", "UTF-8", "-proc:none", "-d", classes,
            "-cp", os.pathsep.join(p.as_posix() for p in dependencies),
            *sorted(source.rglob("*.java"))]
    args_file.write_text("\n".join('"' + str(arg).replace("\\", "/") + '"' for arg in args),
                         encoding="utf-8")
    subprocess.run(["javac", "@" + str(args_file)], check=True)


def assemble(target, classes, resources):
    target.parent.mkdir(parents=True, exist_ok=True)
    subprocess.run(["jar", "--create", "--file", target, "-C", classes, ".", "-C", resources, "."],
                   check=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--install", required=True, type=Path, help="Folder containing versions and libraries")
    parser.add_argument("--mods", required=True, type=Path, help="Folder with the Fabric API and Charted JARs")
    parser.add_argument("--xaero", type=Path, help="Folder with the Xaero's Minimap and World Map JARs (defaults to --mods)")
    parser.add_argument("--webview", required=True, type=Path, help="Microsoft.Web.WebView2.Core.dll")
    parser.add_argument("--webview-loader", type=Path, help="x64 WebView2Loader.dll (defaults to the SDK DLL folder)")
    args = parser.parse_args()
    install = args.install.resolve()
    mods = args.mods.resolve()
    sdk = require_file(args.webview.resolve())
    loader = require_file(args.webview_loader.resolve() if args.webview_loader else sdk.with_name("WebView2Loader.dll"))
    with loader.open("rb") as binary:
        binary.seek(0x3C)
        binary.seek(int.from_bytes(binary.read(4), "little"))
        if binary.read(6) != b"PE\x00\x00\x64\x86":
            raise SystemExit("Use the Windows x64 WebView2Loader.dll for the x64 page host.")
    csc = require_file(Path(os.environ["WINDIR"]) / "Microsoft.NET/Framework64/v4.0.30319/csc.exe")
    libraries = [require_file(install / "libraries" / line) for line in
                 (ROOT / "compile-libraries.txt").read_text().splitlines() if line]
    client = require_file(install / "versions/26.4.1/26.4.1.jar")
    charted = require_file(mods / "charted-fabric-0.4.2-26.4.jar")
    fabric = require_file(mods / "fabric-api-0.170.0-26.4.1.jar")
    xaero = args.xaero.resolve() if args.xaero else mods
    minimap = require_file(xaero / "xaerominimap-fabric-26.4-26.6.4.jar")
    world_map = require_file(xaero / "xaeroworldmap-fabric-26.4-1.47.5.jar")
    with tempfile.TemporaryDirectory() as temp:
        work = Path(temp)
        dependencies = [client, charted, minimap, world_map, *libraries]
        for module in (fabric, charted, minimap):
            with ZipFile(module) as archive:
                for name in archive.namelist():
                    if name.startswith("META-INF/jars/") and name.endswith(".jar"):
                        dest = work / Path(name).name
                        dest.write_bytes(archive.read(name))
                        dependencies.append(dest)
        src = ROOT / "src"
        resources = work / "resources"
        shutil.copytree(src / "main/resources", resources)
        helper_classes = work / "waypoint-classes"
        compile_java(src / "waypoints/java", helper_classes, dependencies, work)
        assemble(resources / "META-INF/jars" / HELPER, helper_classes, src / "waypoints/resources")
        host = resources / "native/windows/PageHost.exe"
        host.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(sdk, host.parent / "Microsoft.Web.WebView2.Core.dll")
        shutil.copyfile(loader, host.parent / "WebView2Loader.dll")
        subprocess.run([csc, "/nologo", "/target:winexe", "/platform:x64", "/optimize-",
                        "/out:" + str(host), "/resource:Panel.js,Panel.js", "/r:System.Drawing.dll",
                        "/r:System.Windows.Forms.dll", "/r:" + str(sdk), "PageHost.cs"],
                       cwd=src / "pagehost", check=True)
        classes = work / "classes"
        compile_java(src / "main/java", classes, dependencies, work)
        candidate = work / RELEASE
        assemble(candidate, classes, resources)
        output = ROOT / "build" / RELEASE
        output.parent.mkdir(exist_ok=True)
        shutil.copyfile(candidate, output)
        print(f"Built {output}")


if __name__ == "__main__":
    main()

