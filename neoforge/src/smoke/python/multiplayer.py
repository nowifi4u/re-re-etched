"""Run three JVMs with the installed port and exercise one shared jukebox."""
import json
import shutil
import socket
import subprocess
import sys
import tempfile
import time
from pathlib import Path


# Settings that existed before this fork. All six values differ from their defaults.
OLD_SERVER = """
[Boombox]
"Use boombox menu" = true
["Album Cover"]
"Use album cover menu" = true
["Etching Table"]
"Allow private media hosts" = true
"""
OLD_CLIENT = """
["Game Feel"]
"Display Note Particles" = false
"Force Stereo" = true
[Radio]
"Allow Private Network Stations" = true
"""


def verify_upgrade(path, server):
    import tomllib
    settings = tomllib.loads(path.read_text(encoding="utf-8"))
    old = tomllib.loads(OLD_SERVER if server else OLD_CLIENT)
    if any(settings.get(key) != value for key, value in old.items()):
        raise AssertionError(f"Existing preferences changed in {path}")
    youtube = settings["YouTube"]
    quality = youtube if server else youtube["Local"]
    if not youtube["enabled"] or not youtube["logPlayback"] or quality["bitrateKbps"] != 128:
        raise AssertionError(f"Missing YouTube defaults in {path}")
    print(f"Preserved original settings and added YouTube defaults in {path}", flush=True)


def main():
    spec = json.loads(Path(sys.argv[1]).read_text())
    root = Path(tempfile.mkdtemp(prefix="session-", dir=Path(sys.argv[1]).parent))
    print(f"Multiplayer smoke world and logs: {root}", flush=True)
    processes = {}
    finished = set()
    with socket.socket() as reservation:
        reservation.bind(("127.0.0.1", 0))
        port = reservation.getsockname()[1]

    def start(role):
        folder = root / role
        mods = folder / "mods"
        mods.mkdir(parents=True)
        server = role == "server"
        variant = "server" if server else "relay" if role == "A" else "local"
        jar = Path(spec.get(variant, spec["jar"]))
        shutil.copyfile(jar, mods / jar.name)
        launch = spec["serverSmoke" if server else "clientSmoke"]
        command = [spec["java"], "-XX:ActiveProcessorCount=3", "-Xmx1536m", f"-Detched.smoke.peer={role}",
                   f"-Detched.smoke.peerDirectory={root}", *launch["jvm"], "-cp", launch["classpath"],
                   launch["main"], *launch["args"]]
        if server:
            if "local" in spec:
                (folder / "config").mkdir()
                (folder / "config" / "etched-server.toml").write_text(OLD_SERVER)
            (folder / "eula.txt").write_text("eula=true\n")
            (folder / "server.properties").write_text(
                f"server-ip=127.0.0.1\nserver-port={port}\nonline-mode=false\nenforce-secure-profile=false\n"
                "spawn-protection=0\nsimulation-distance=3\nview-distance=3\nlevel-type=minecraft:flat\ngenerate-structures=false\n")
        else:
            (folder / "config").mkdir()
            if "local" in spec:
                (folder / "config" / "etched-client.toml").write_text(OLD_CLIENT)
            (folder / "config" / "fml.toml").write_text("earlyWindowControl=false\n")
            (folder / "options.txt").write_text("onboardAccessibility:false\nnarrator:0\npauseOnLostFocus:false\nrenderDistance:3\n")
            username = "EtchedA" if role == "A" else "EtchedB"
            command.extend(["--username", username, "--quickPlayMultiplayer", f"127.0.0.1:{port}", "--width", "720", "--height", "480"])
        if sys.platform == "win32":
            # Java argfiles avoid the Windows command-line limit for the full development classpath.
            argfile = folder / "classpath.args"
            argfile.write_text("-cp " + json.dumps(launch["classpath"], ensure_ascii=False), encoding="utf-8")
            index = command.index("-cp")
            command[index:index + 2] = ["@" + str(argfile)]
        with (folder / "console.log").open("w") as log:
            processes[role] = subprocess.Popen(command, cwd=folder, stdout=log, stderr=subprocess.STDOUT)

    def wait(marker):
        deadline = time.monotonic() + 180
        while not (root / marker).is_file():
            for role, process in processes.items():
                if role not in finished and process.poll() is not None:
                    raise RuntimeError(f"{role} exited before {marker}, see {root / role / 'console.log'}")
            if time.monotonic() > deadline:
                raise TimeoutError(f"Timed out waiting for {marker} in {root}")
            time.sleep(0.2)
        print(marker, flush=True)

    def acknowledge(role):
        if processes[role].wait(timeout=45) or not (root / role / "result.txt").read_text().startswith("PASS "):
            raise RuntimeError(f"{role} did not complete successfully")
        if "local" in spec:
            name = "etched-server.toml" if role == "server" else "etched-client.toml"
            verify_upgrade(root / role / "config" / name, role == "server")
        finished.add(role)

    try:
        start("server")
        wait("ready-server")
        start("A")
        wait("joined-A")
        start("B")
        wait("joined-B")
        for turn, observer in [(1, "B"), (2, "B"), (3, "B2")]:
            if turn == 3:
                (root / "leave-B").touch()
                acknowledge("B")
                wait("disconnected-B")
                start("B2")
                wait("joined-B2")
            (root / f"prepare-{turn}").touch()
            for role in ["A", observer]:
                wait(f"heard-{turn}-{role}")
            (root / f"eject-{turn}").touch()
            for role in ["A", observer]:
                wait(f"stopped-{turn}-{role}")
        (root / "finish").touch()
        for role in ["A", "B2", "server"]:
            acknowledge(role)
    finally:
        for process in processes.values():
            if process.poll() is None:
                process.terminate()
        for process in processes.values():
            try:
                process.wait(timeout=10)
            except subprocess.TimeoutExpired:
                process.kill()
                process.wait()


if __name__ == "__main__":
    main()
