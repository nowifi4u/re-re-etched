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

## What plays

You can share `youtube.com/watch?v=…`, `music.youtube.com/watch?v=…`,
`youtu.be/…`, mobile, Shorts, embed and archived live video links. Paste the
full HTTP or HTTPS link. A watch link with a playlist plays its selected video
once from the beginning. Playlist-only links, ongoing broadcasts, videos over
six hours, private or account-restricted media, and paid content are unsupported.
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
- **Resource limit** — Stop another stream or wait a few seconds. A new
  conversion can start once every 40 server ticks per player.
- **Playback failed** — Check the server log for the failed tool. YouTube
  changes can require a newer tool bundle. Replace the server JAR with a
  rebuilt copy to update it.

## Network and resource use

The server receives an 11-character video ID, constructs a fixed YouTube
watch URL and pipes yt-dlp output through FFmpeg. Each listener pulls 16 KiB
MP3 chunks over the Minecraft connection at about 128 kbps plus overhead
after initial buffering. No music file is kept. Other providers still use
the original client-side HTTP transport.

Listeners starting together share one conversion and have independent
playback positions. A late listener starts a new conversion if the beginning
has left the 1 MiB buffer. The server allows four concurrent conversions,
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
