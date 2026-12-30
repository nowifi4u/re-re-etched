"""Make a portable client JAR and a self-contained Linux x64 server JAR."""
import argparse
import fnmatch
import hashlib
import json
from pathlib import Path
import shutil
import urllib.request
import zipfile

HERE = Path(__file__).resolve().parent
BUILD = HERE.parent / "build"
PREFIX = "META-INF/etched-youtube/linux-x64/"
MANIFEST = HERE / "youtube-tools.json"


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def verified_package(spec):
    cache = BUILD / "youtube-cache"
    cache.mkdir(parents=True, exist_ok=True)
    package = cache / spec["url"].split("/")[-1]
    if package.is_file() and digest(package) == spec["sha256"]:
        return package
    print("Downloading", package.name, flush=True)
    partial = package.with_suffix(".part")
    with urllib.request.urlopen(spec["url"], timeout=90) as response, partial.open("wb") as target:
        shutil.copyfileobj(response, target)
    if digest(partial) != spec["sha256"]:
        raise ValueError(f"SHA-256 mismatch for {package.name}")
    partial.replace(package)
    return package


def write_tool(jar, name, spec):
    package = verified_package(spec)
    checksum = hashlib.sha256()

    def copy(source):
        with jar.open(PREFIX + name, "w") as target:
            while block := source.read(1024 * 1024):
                checksum.update(block)
                target.write(block)

    if "member" in spec:
        with zipfile.ZipFile(package) as archive:
            member, = fnmatch.filter(archive.namelist(), spec["member"])
            with archive.open(member) as binary:
                copy(binary)
    else:
        with package.open("rb") as binary:
            copy(binary)
    return checksum.hexdigest()


def bundle(original):
    out = BUILD / "youtube"
    out.mkdir(exist_ok=True)
    client = out / (original.stem + "-youtube-client.jar")
    server = out / (original.stem + "-youtube-server-linux-x64.jar")
    temporary = server.with_suffix(".part")
    shutil.copyfile(original, temporary)
    with zipfile.ZipFile(temporary, "a", compression=zipfile.ZIP_DEFLATED, compresslevel=4) as jar:
        tools = json.loads(MANIFEST.read_text(encoding="utf-8"))
        for name, spec in tools.pop("licenses").items():
            jar.write(verified_package(spec), PREFIX + "licenses/" + name)
        hashes = [f"{name}={write_tool(jar, name, spec)}\n" for name, spec in tools.items()]
        jar.writestr(PREFIX + "sha256.properties", "".join(hashes))
        jar.write(MANIFEST, PREFIX + MANIFEST.name)
    temporary.replace(server)
    shutil.copyfile(original, client)
    checksums = [f"{digest(path)}  {path.name}\n" for path in (client, server)]
    (out / "SHA256SUMS").write_text("".join(checksums), encoding="utf-8")
    print("".join(checksums), end="")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("jar", type=Path, help="NeoForge shadowJar output")
    bundle(parser.parse_args().jar)
