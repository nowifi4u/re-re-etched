# YouTube and YouTube Music for NeoForge 1.21.1

This fork plays individual public videos on radios and discs with Java 21 and
NeoForge 21.1.265. Players on the same server can choose where to process
YouTube audio. Use matching releases and **one Re-Etched JAR per installation**.

| Where audio comes from | JAR filename ending | Approx. size |
|---|---|---:|
| Minecraft server, any player OS | `-youtube-client.jar` | 1.4 MiB |
| Local Windows 10/11 x64 | `-youtube-local-windows-x64.jar` | 104 MiB |
| Local macOS, Apple Silicon | `-youtube-local-macos-arm64.jar` | 97 MiB |
| Local macOS, Intel | `-youtube-local-macos-x64.jar` | 107 MiB |
| Local Linux x64 | `-youtube-local-linux-x64.jar` | 149 MiB |
| Local Linux ARM64 | `-youtube-local-linux-arm64.jar` | 138 MiB |

Match the local JAR to the architecture of the Java runtime used by Minecraft.
Linux bundles require glibc. All native tools are included. Switching modes
means replacing the client JAR and restarting the game.

**Local playback contacts YouTube directly from the player's IP** when a
nearby radio or disc starts playing. Use it on servers you trust. The client
downloads and converts each track on its own computer. No YouTube audio
requests or audio chunks travel through the Minecraft server for that player.
Normal station and disc synchronization still uses the server. The server
also looks up the title and channel when etching a disc. Local playback errors
never trigger a fallback to the relay.

## Upgrading an existing Re-Etched installation

Stop Minecraft and the server, back up your world and config files, and
replace just the mod JAR on each machine. **Keep the existing TOML files**.
The mod ID is still `etched`. On the first startup NeoForge fills in missing
YouTube settings in `config/etched-client.toml` and the active
`etched-server.toml`. A world-specific server file in
`<world>/serverconfig/` takes precedence. No manual copying of sections
or renaming is needed.

Existing radio, note particle, stereo, boombox, album cover and etching table
preferences keep their values. NeoForge may log a config correction when it
adds missing keys. Check the first startup log for `Etched YouTube settings`
and confirm the expected mode. If an older YouTube build already has custom
quality settings, valid values are preserved.

## Install on a private server

1. Stop the server and back up the world. Remove previous Etched or Re-Etched
   JARs from the server and clients. The mod ID is still `etched`.
2. Upload **only** the file ending in `-youtube-server-linux-x64.jar` to the
   server's `mods/` directory. [PteroHost](https://pterohost.ru/minecraft)
   supports SFTP, which is useful for the roughly 149 MiB file.
3. Give each friend one of the client JARs above for their instance's
   `mods/` directory. No separate program, account or extra port is needed.
4. Start the server. For relay playback, run `etched youtubecheck` in the
   console to test the bundled tools. Use `etched youtubecheck online` to
   test anonymous audio from the host. See the diagnostic commands below.
5. Paste a public video link into a radio and press Play. For a disc, put a
   blank disc and label into the etching table, paste the link, and wait for
   the title and channel to load. Try the disc in a jukebox or boombox.

## Check playback from the server or a player's computer

| Where to run it | Offline tool check | Optional live check |
|---|---|---|
| Server console | `etched youtubecheck` | `etched youtubecheck online` |
| Operator in chat | `/etched youtubecheck` | `/etched youtubecheck online` |
| Player using a local JAR | `/etchedclient youtubecheck` | `/etchedclient youtubecheck online` |

The server commands require permission level 2. A player can run the
client command without operator privileges. The portable client points
players to the server operator and makes no YouTube request.

The offline check unpacks and checks yt-dlp, Deno and the FFmpeg MP3
encoder. The **online** check also contacts YouTube for the short public
speech clip [Me at the zoo](https://www.youtube.com/watch?v=jNQXAC9IVRw).
It uses the regular download and conversion pipeline, verifies that the
first chunk decodes to PCM, then closes the stream. It saves no media and
plays no sound. A pass confirms anonymous access to that clip at that time.
The host and each local client can get different results.

Checks run in the background. Wait for the second message in chat or the
server console. Only one check runs per side at a time. The online check
honors `enabled`, request spacing, stream timeout and the shared pause after
a bot check or rate limit. No checks are sent automatically on startup.

| Result | What to check |
|---|---|
| `TOOLS` | JAR platform, executable permissions and available space. |
| `BOT_CHECK` | YouTube requested bot verification. No audio was returned. Repeated checks during the pause send no requests. |
| `RATE_LIMIT` | Wait for the cooldown and reduce the frequency of new downloads. |
| `SIGN_IN_REQUIRED` | Anonymous playback was refused. The mod never requests an account. |
| `PO_TOKEN` | yt-dlp reported formats that require Proof of Origin. See the compatibility notes below. |
| `HTTP 403` or `NO_FORMAT` | The media request was forbidden or no supported HTTPS format was found. Neither result alone establishes the cause. |
| `NETWORK` or timeout | Check DNS, TLS, outbound HTTPS and the host's network policy. |
| `DECODE` | Audio bytes arrived but did not decode as MP3. Check the bundle and the client or server log. |

### Proof of Origin compatibility

The pinned yt-dlp executables include [EJS](https://github.com/yt-dlp/yt-dlp/wiki/EJS)
and the JAR supplies Deno. This handles player JavaScript. YouTube can
separately require [Proof of Origin](https://github.com/yt-dlp/yt-dlp/wiki/PO-Token-Guide)
for particular formats. This build bundles no token provider and disables
external plugin discovery. A missing provider alone does not establish a
token failure. yt-dlp's [known issues](https://github.com/yt-dlp/yt-dlp/issues/3766)
explain why a provider cannot clear an existing anonymous-access block.
The checks leave network routing and account settings untouched.

## Change client settings in game

Open **Mods → Re-Etched → Config → Client → YouTube**. Use **Done** to
save changes. The next playback uses the new settings. Stop and restart
the current track to apply a quality change. No reload command is needed.
The same settings are stored in the instance's `config/etched-client.toml`.

```toml
[YouTube]
enabled = true
logPlayback = true

[YouTube.Local]
bitrateKbps = 128
sampleRateHz = 44100
stereo = true
maxDurationMinutes = 360
maxStreams = 2
cooldownSeconds = 2
startIntervalSeconds = 5
backoffSeconds = 120
timeoutSeconds = 45
socketTimeoutSeconds = 10
```

Both clients honor `enabled` and `logPlayback`. Disable YouTube to prevent new
playback on your own client. The **Local playback** section applies only to
platform-specific clients. Its values stay in the file when swapping builds.
The portable client receives MP3 at the server's quality. Local playback
uses the same quality choices and limits described below, with two simultaneous
conversions by default and a cap of 16 listening devices.

## Change quality and limits while the server is running

Edit the generated `[YouTube]` section of `config/etched-server.toml` on
the host. If the world has an override at `<world>/serverconfig/etched-server.toml`,
edit that file instead. Keep the other sections in the file. The defaults are
shown below.

```toml
[YouTube]
enabled = true
logPlayback = true
bitrateKbps = 128
sampleRateHz = 44100
stereo = true
maxDurationMinutes = 360
maxStreams = 4
maxListeners = 32
maxPerPlayer = 2
cooldownSeconds = 2
startIntervalSeconds = 5
backoffSeconds = 120
timeoutSeconds = 45
socketTimeoutSeconds = 10
```

Save the file and run **`etched reload`** in the server console or
**`/etched reload`** as an operator in game. The command validates the active
server file before applying it and reports the current quality. It does not
reload other mods or player preferences. A running conversion keeps its original
settings, including when a second listener joins it. To apply a quality change
to the current video, stop every device playing it and start it again.
Server `enabled = false` blocks new relay and etching requests. Clients with
local playback use their own settings for audio from existing links.

| Setting | Accepted values | Effect |
|---|---|---|
| `bitrateKbps` | 64, 80, 96, 112, 128, 160, 192, 224, 256, 320 | Higher values increase upload per listener. Try 192 for stereo or 96 for mono. |
| `sampleRateHz` | 32000, 44100, 48000 | MP3 output sample rate. |
| `stereo` | true or false | Positional playback can still mix stereo down to mono on the client. |
| `maxDurationMinutes` | 1–1440 | Longest video accepted by the media worker. |
| `maxStreams` | 1–16 | Concurrent conversions. Lower this if the host is short on CPU or memory. |
| `maxListeners` | 1–128 | Total active listening devices. |
| `maxPerPlayer` | 1–16 | Active listening devices per player. |
| `cooldownSeconds` | 0–60 | Delay between conversions started by the same player. |
| `startIntervalSeconds` | 0–30 | Minimum seconds between new downloads in this game process. Joining a shared stream takes no extra slot. |
| `backoffSeconds` | 0–3600 | Pause new downloads on this connection after a bot check or rate limit. Existing streams continue. |
| `timeoutSeconds` | 10–55 | Stalled stream timeout at 20 server ticks per second. |
| `socketTimeoutSeconds` | 1–45 | Timeout for each yt-dlp network operation. |

## What plays

You can share `youtube.com/watch?v=…`, `music.youtube.com/watch?v=…`,
`youtu.be/…`, mobile, Shorts, embed and archived live video links. Paste the
full HTTP or HTTPS link. A watch link with a playlist plays its selected video
once from the beginning. Playlist-only links, ongoing broadcasts, videos over
the configured duration, private or account-restricted media, and paid content are unsupported.
Use media you have permission to play.

The table uses YouTube's public oEmbed endpoint. If metadata is unavailable,
the table rejects the link. A successful metadata lookup does not guarantee
that the video can be streamed. The disc stores a canonical page URL and label.

## Logs and troubleshooting

Check `logs/latest.log` on the machine processing the audio. Look for
`Etched YouTube settings` to confirm the mode and quality. New client streams
log their route, and the server logs the start of each conversion. Set
`logPlayback = false` on either side to suppress those activity messages.
Configuration changes and warnings remain visible. Playback logs omit video
IDs, URLs, titles, credentials and raw downloader output.

On local clients the first playback verifies and extracts the packaged tools
to `re-etched/youtube/<platform>/` inside the game directory. The instance
must have free space, write access and permission to run child processes.
If the log mentions a missing bundle, check the installed JAR and Java architecture.

The host needs Linux x86-64 with glibc, outbound HTTPS, writable storage and
permission to execute child processes. Allow about 1 GiB of free space for the
server JAR, unpacked tools and temporary files. The first check or playback
verifies the packaged SHA-256 hashes and unpacks the tools under
`re-etched/youtube/linux-x64/` in the server directory. A restart rechecks
existing files on first use. There are no runtime tool downloads.

- **Tool check failed** — Check the server console for a missing server
  package, incompatible architecture, insufficient space, missing libraries
  or denied execution. Ask the host whether the game container permits
  yt-dlp, Deno and FFmpeg as child processes.
- **YouTube blocked anonymous playback** — YouTube requested sign-in from
  the connection doing the download. This can happen on a public video. No player login
  is involved. The mod never reads browser cookies or stores account credentials.
  Look for `BOT_CHECK` or `RATE_LIMIT` in the log. The default pause is two
  minutes, with no automatic retry. Age or account restrictions on one video
  do not pause other videos. Wait before retrying. Even the first request can
  be challenged. yt-dlp recommends [spacing downloads](https://github.com/yt-dlp/yt-dlp/wiki/Extractors#common-youtube-errors)
  to reduce rate limiting. This cannot guarantee anonymous access. Direct MP3
  and Ogg links and the existing providers remain available.
- **Resource limit** — Stop another stream or wait for the configured cooldown.
- **Playback failed** — Check the log for the failed tool. YouTube changes can
  require a newer tool bundle on the machine handling playback.

## Network and resource use

For relay clients the server receives an 11-character video ID, constructs a fixed YouTube
watch URL and pipes yt-dlp output through FFmpeg. Each listener pulls 16 KiB
MP3 chunks over the Minecraft connection at the configured bitrate plus overhead
after initial buffering. No music file is kept. Other providers still use
the original client-side HTTP transport.

Listeners starting together share one conversion and have independent
playback positions. A late listener starts a new conversion if the beginning
has left the 1 MiB buffer. By default the server allows four concurrent conversions,
32 listening devices in total and two per player. Stop, disconnect, stalled
requests and server shutdown release resources. Very slow listeners may
fall behind the buffer. This is intended for a trusted, allowlisted group.
Any connected modded client can request a supported video ID within those
limits. The media tools use their own network stack and the server's IP.

## Build and verify

Run this command from the repository root with JDK 21 and Python 3.11+ installed.

```sh
./gradlew -p neoforge test build youtubeJars
```

On Windows use `gradlew.bat`. The seven installable files and `SHA256SUMS`
are under `neoforge/build/youtube/`. The packaging task checks the pinned
downloads in [youtube-tools.json](scripts/youtube-tools.json). It does not
execute the packaged binaries. The standard `build/libs/` JAR omits the tools.

For a dedicated-server startup and restart test using the packaged JAR, run
`./gradlew -p neoforge runServerReopenSmoke -PyoutubeSmoke`. This creates
a disposable world and writes `eula=true` to its server directory.
Use `runClientSmoke -PyoutubeLocalSmoke=windows-x64` to exercise the local
client and NeoForge configuration screen. With the same property,
`runMultiplayerSmoke` runs one portable and one local client against the
packaged server on localhost. It starts with pre-YouTube client and server
files and verifies the migrated files after shutdown. This also creates a
disposable EULA-accepted world. Substitute another platform suffix as needed.
For a JAR matching the test machine, set `ETCHED_TEST_YOUTUBE_CHECK=offline`
to exercise the local tool check in multiplayer. Setting it to `online`
also tests live command reporting on one local client. This test accepts
either verified audio or a correctly reported bot check. Only verified
audio establishes successful playback.

On Linux x64, run `sh neoforge/scripts/check_youtube_bundle.sh` with a JDK
to verify extraction, tool execution and a synthetic WebM-to-MP3 conversion.
Pass the path to a matching local client JAR to test that package instead.
For an optional network test, set `YOUTUBE_TEST_ID` to the ID of an authorized
short public test video before running the native check or the local
`runClientSmoke` test. The native check discards the resulting audio. The
Minecraft check requires the record loader to open the video and the OpenAL
channel to stay active for two seconds. Clear the variable for offline checks.
To test music independently of YouTube, set `ETCHED_TEST_MP3` to an absolute
path to an authorized stereo 44.1 kHz MP3 of at least ten seconds. The
pipeline test passes that audio through the relay codecs. The client test
serves it on loopback and checks eight seconds of playback through the
record loader. Both variables affect tests only.
