"""Build the relay client, dedicated servers and optional local-playback clients."""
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
PREFIX = "META-INF/etched-youtube/"
MANIFEST = HERE / "youtube-tools.json"
SERVER_PLATFORMS = ("linux-x64", "windows-x64")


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


def write_tool(jar, entry, spec):
    package = verified_package(spec)
    checksum = hashlib.sha256()

    def copy(source):
        with jar.open(entry, "w") as target:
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


def write_bundle(original, output, platform, tools, licenses, local):
    print("Packaging", output.name, flush=True)
    temporary = output.with_suffix(".part")
    shutil.copyfile(original, temporary)
    root = PREFIX + platform + "/"
    with zipfile.ZipFile(temporary, "a", compression=zipfile.ZIP_DEFLATED, compresslevel=4) as jar:
        for name, spec in licenses.items():
            jar.write(verified_package(spec), root + "licenses/" + name)
        hashes = [f"{name}={write_tool(jar, root + name, spec)}\n" for name, spec in tools.items()]
        jar.writestr(root + "sha256.properties", "".join(hashes))
        jar.write(MANIFEST, root + MANIFEST.name)
        if local:
            jar.writestr(PREFIX + "local-client", platform)
    temporary.replace(output)


def bundle(original):
    out = BUILD / "youtube"
    out.mkdir(exist_ok=True)
    client = out / (original.stem + "-youtube-client.jar")
    shutil.copyfile(original, client)
    manifest = json.loads(MANIFEST.read_text(encoding="utf-8"))
    platforms = manifest["platforms"]
    outputs = [client]
    servers = {}
    for platform in SERVER_PLATFORMS:
        server = out / (original.stem + "-youtube-server-" + platform + ".jar")
        write_bundle(original, server, platform, platforms[platform], manifest["licenses"], False)
        servers[platform] = server
        outputs.append(server)
    for platform, tools in platforms.items():
        local = out / (original.stem + "-youtube-local-" + platform + ".jar")
        if platform in servers:
            # Reuse the verified, compressed server tools. Only local clients have the marker.
            temporary = local.with_suffix(".part")
            shutil.copyfile(servers[platform], temporary)
            with zipfile.ZipFile(temporary, "a") as jar:
                jar.writestr(PREFIX + "local-client", platform)
            temporary.replace(local)
        else:
            write_bundle(original, local, platform, tools, manifest["licenses"], True)
        outputs.append(local)
    checksums = [f"{digest(path)}  {path.name}\n" for path in outputs]
    (out / "SHA256SUMS").write_text("".join(checksums), encoding="utf-8")
    print("".join(checksums), end="")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("jar", type=Path, help="NeoForge shadowJar output")
    bundle(parser.parse_args().jar)
