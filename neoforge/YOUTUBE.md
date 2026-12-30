# YouTube and YouTube Music

Use a single public video link in a radio or etching table. Playlist-only links, live broadcasts and account-restricted videos are unsupported. YouTube can also block anonymous playback of public videos.

## Choose a JAR

Follow the [upgrade steps](../README.md#install-or-update). Install one matching build per machine from `neoforge/build/youtube/`.

| Machine | JAR filename ending |
|---|---|
| Windows x64 server | `-youtube-server-windows-x64.jar` |
| Linux x64 server | `-youtube-server-linux-x64.jar` |
| Player using the server stream on any OS | `-youtube-client.jar` |
| Player streaming directly on Windows | `-youtube-local-windows-x64.jar` |
| Player streaming directly on macOS or Linux | `-youtube-local-<os>-<cpu>.jar` |

For `<os>` use `macos` or `linux`. Match `<cpu>` to Minecraft's Java runtime, either `arm64` or `x64`.

Both server JARs stream YouTube audio to relay clients and include Yandex Music support. Players can mix modes. Local playback uses the player's network and never falls back to the server.

The machine processing audio needs outbound HTTPS, writable storage and permission to run bundled programs. Linux requires glibc. Allow about 1 GiB free on the host.

## Check playback

| Where | Test the tools | Test live access |
|---|---|---|
| Server console | `etched youtubecheck` | `etched youtubecheck online` |
| Local client chat | `/etchedclient youtubecheck` | `/etchedclient youtubecheck online` |

Operators can prefix server commands with `/` in chat. The online check silently decodes a short speech sample. Wait for the result in chat or `logs/latest.log`.

- **TOOLS** — Check the JAR, platform and executable permissions.
- **BOT_CHECK / RATE_LIMIT** — Wait for the cooldown, two minutes by default.
- **SIGN_IN_REQUIRED / PO_TOKEN** — The mod has no YouTube login or token provider. Try another source.

## Quality and limits

For relay audio, edit `[YouTube]` in the [server config](../README.md#settings) and run `etched reload`. For local audio, open **Client → YouTube → Local playback**.

Defaults are 128 kbps, 44.1 kHz stereo. Adjust `bitrateKbps`, `sampleRateHz`, `stereo` and `maxStreams` as needed. Restart the stream after changing quality.

## Build

With JDK 21 and Python 3.11+, run `./gradlew -p neoforge youtubeJars` from the repository root. On Windows use `.\gradlew.bat -p neoforge youtubeJars`. The output folder includes `SHA256SUMS`.
