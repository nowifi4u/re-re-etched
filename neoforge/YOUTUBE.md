# YouTube and YouTube Music for NeoForge 1.21.1

This fork streams individual public videos from a Linux x64 Minecraft server.
It uses Java 21 and NeoForge 21.1.265. Everyone needs the same build of this
fork. Windows, macOS and Linux players all use the same client JAR.

## Install on a private server

1. Stop the server and back up the world. Remove previous Etched or Re-Etched
   JARs from the server and clients. The mod ID is still `etched`.
2. Upload **only** the file ending in `-youtube-server-linux-x64.jar` to the
   server's `mods/` directory. [PteroHost](https://pterohost.ru/minecraft)
   supports SFTP, which is useful for the roughly 149 MiB file.
3. Give each friend the matching `-youtube-client.jar` for their instance's
   `mods/` directory. No separate program, account, port or client setting
   is needed.
4. Start the server. In the console run `etched youtubecheck`. An operator can
   also use `/etched youtubecheck` in game. This unpacks the tools and checks
   that yt-dlp and Deno start and FFmpeg can encode MP3. It makes no YouTube
   request. A successful check confirms local execution only.
5. Paste a public video link into a radio and press Play. For a disc, put a
   blank disc and label into the etching table, paste the link, and wait for
   the title and channel to load. Try the disc in a jukebox or boombox.

## Change quality and limits while the server is running

Edit the generated `[YouTube]` section of `config/etched-server.toml` on
the host. If the world has an override at `<world>/serverconfig/etched-server.toml`,
edit that file instead. Keep the other sections in the file. The defaults are
shown below.

```toml
[YouTube]
enabled = true
bitrateKbps = 128
sampleRateHz = 44100
stereo = true
maxDurationMinutes = 360
maxStreams = 4
maxListeners = 32
maxPerPlayer = 2
cooldownSeconds = 2
timeoutSeconds = 45
socketTimeoutSeconds = 10
```

Save the file and run **`etched reload`** in the server console or
**`/etched reload`** as an operator in game. The command validates the active
server file before applying it and reports the current quality. It does not
reload other mods or player preferences. A running conversion keeps its original
settings, including when a second listener joins it. To apply a quality change
to the current video, stop every device playing it and start it again.
Setting `enabled = false` blocks new playback and etching requests.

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

## Hosting requirements and troubleshooting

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
  this server connection. This can happen on a public video. No player login
  is involved. The mod never reads browser cookies or stores account credentials.
  Try another public recording. If YouTube blocks the host, direct MP3 and
  Ogg links and the existing providers are still available.
- **Resource limit** — Stop another stream or wait for the configured cooldown.
- **Playback failed** — Check the server log for the failed tool. YouTube
  changes can require a newer tool bundle. Replace the server JAR with a
  rebuilt copy to update it.

## Network and resource use

The server receives an 11-character video ID, constructs a fixed YouTube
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

On Windows use `gradlew.bat`. The two installable files and `SHA256SUMS`
are under `neoforge/build/youtube/`. The packaging task checks the pinned
downloads in [youtube-tools.json](scripts/youtube-tools.json). It does not
execute the Linux binaries. The standard `build/libs/` JAR omits the tools.

For a dedicated-server startup and restart test using the packaged JAR, run
`./gradlew -p neoforge runServerReopenSmoke -PyoutubeSmoke`. This creates
a disposable world and writes `eula=true` to its server directory.

On Linux x64, run `sh neoforge/scripts/check_youtube_bundle.sh` with a JDK
to verify extraction, tool execution and a synthetic WebM-to-MP3 conversion.
Set `YOUTUBE_TEST_ID` to the ID of an authorized public test video to also
try anonymous playback and discard the resulting audio.
