"""Build a local unsigned test APK or run the portable JVM checks. No downloads."""
import argparse
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import zipfile


ROOT = Path(__file__).resolve().parent
SRC = ROOT / "src"
TESTS = ROOT / "tests"


def run(*args):
    subprocess.run([str(x) for x in args], cwd=ROOT, check=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--sdk", type=Path, default=os.getenv("ANDROID_SDK_ROOT")
                        or os.getenv("ANDROID_HOME") or Path.home() / "Android/Sdk")
    parser.add_argument("--jvm-only", type=Path, metavar="ANDROID_JAR",
                        help="portable subset with an older platform, no APK")
    parser.add_argument("--json", type=Path, default=os.getenv("JSON_JAR"),
                        help="existing JVM org.json jar for HermesStatusTest")
    parser.add_argument("--zxing", type=Path, default=os.getenv("ZXING_JAR"),
                        help="local ZXing Core 3.5.3 jar")
    opts = parser.parse_args()
    if not opts.zxing or not opts.zxing.is_file():
        parser.error("Set ZXING_JAR to the local core-3.5.3.jar")
    qr = opts.zxing.resolve()
    if hashlib.sha256(qr.read_bytes()).hexdigest() != "8d8064c1636fdaef7189dd9055c7d59950a8940a12f2293956446ec3c109fd82":
        parser.error("Unexpected ZXing Core digest")
    sdk = opts.sdk.resolve()
    api = opts.jvm_only.resolve() if opts.jvm_only else sdk / "platforms/android-36/android.jar"
    tools = sdk / "build-tools/36.0.0"
    exe = ".exe" if os.name == "nt" else ""
    aapt = tools / ("aapt2" + exe)
    align = tools / ("zipalign" + exe)
    d8 = tools / "lib/d8.jar"
    if os.getenv("JAVA_HOME"):
        os.environ["PATH"] = str(Path(os.environ["JAVA_HOME"]) / "bin") + os.pathsep + os.environ["PATH"]
    if not all(shutil.which(x) for x in ("java", "javac", "jar")):
        parser.error("Set JAVA_HOME to a local JDK 17")
    required = [api] if opts.jvm_only else [api, aapt, align, d8]
    if opts.json:
        opts.json = opts.json.resolve()
        required.append(opts.json)
    elif opts.jvm_only:
        parser.error("--jvm-only needs --json or JSON_JAR")
    for path in required:
        if not path.is_file():
            parser.error("Missing local dependency: " + str(path))

    build = ROOT / "build"
    build.mkdir(exist_ok=True)
    out = Path(tempfile.mkdtemp(prefix="hermes-", dir=build))
    classes, tests, gen, dex = (out / n for n in ("classes", "tests", "gen", "dex"))
    for folder in (classes, tests, gen, dex):
        folder.mkdir()
    run("javac", "-version")
    javac = ("javac", "-encoding", "UTF-8", "-source", "8", "-target", "8")
    resources = out / "resources.zip"
    package = out / "package.zip"
    if not opts.jvm_only:
        run(aapt, "compile", "--dir", "res", "-o", resources)
        run(aapt, "link", "-I", api, "--manifest", "AndroidManifest.xml",
            "-A", "assets", "--java", gen, "-o", package, resources)
        run(*javac, "-classpath", os.pathsep.join(map(str, (api, qr))), "-d", classes, *sorted(SRC.rglob("*.java")),
            *sorted(gen.rglob("*.java")))

    files = sorted(TESTS.glob("*Test.java"))
    if opts.jvm_only:
        # Both need Android notification methods absent from platform 29.
        files = [p for p in files if p.stem not in ("CategoryPreviewTest", "NotificationReportTest")]
        print("Portable subset, skipping CategoryPreviewTest and NotificationReportTest", flush=True)
    cp = os.pathsep.join(map(str, (tests, classes, api, qr)))
    run(*javac, "-classpath", cp, "-sourcepath", SRC, "-d", tests, *files)
    for path in files:
        runtime = cp
        if path.stem == "HermesStatusTest":
            if not opts.json:
                print("SKIP HermesStatusTest runtime, set JSON_JAR to an existing org.json jar", flush=True)
                continue
            runtime = str(opts.json) + os.pathsep + cp
        prefix = "local.notificationpanel." if "package local.notificationpanel;" in path.read_text(
            encoding="utf-8") else ""
        run("java", "-Djava.io.tmpdir=" + str(out), "-cp", runtime, prefix + path.stem)
    if opts.jvm_only:
        return

    jar = out / "classes.jar"
    run("jar", "cf", jar, "-C", classes, ".")
    run("java", "-cp", d8, "com.android.tools.r8.D8", "--lib", api, "--min-api", "28",
        "--output", dex, jar, qr)
    with zipfile.ZipFile(package, "a") as apk:
        apk.write(dex / "classes.dex", "classes.dex", compress_type=zipfile.ZIP_DEFLATED)
    unsigned = out / "Hermes-test-unsigned.apk"
    run(align, "4", package, unsigned)
    run(align, "-c", "4", unsigned)
    run(aapt, "dump", "badging", unsigned)
    print("Unsigned test build only:", unsigned)


if __name__ == "__main__":
    main()
