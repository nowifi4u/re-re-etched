# Yandex Music on NeoForge 1.21.1

Install one matching Re-Etched JAR on the server and on each client. The
regular JAR in `neoforge/build/libs/` supports Yandex Music on all platforms
with Java 21. The optional [YouTube builds](YOUTUBE.md) also include this
provider. You do not need an extra process, native binaries or an open port
for Yandex Music.

## Playing a link

Paste the public page URL into a radio and press Play. For a permanent
recording, put a blank disc and label into an etching table, paste the URL,
and wait for the output. The resulting disc works in jukeboxes and
boomboxes. Album and playlist discs keep the track list as it was when
etched. A radio resolves the current list when it starts.

| Link | Supported paths on `music.yandex.ru` |
|---|---|
| Track | `/track/123`, `/album/456/track/123` |
| Album | `/album/456` |
| Public user playlist | `/users/name/playlists/123` |
| Public share link | `/playlists/lk.example`, `/playlist/lk.example` |

Use the full page address. The provider also accepts the regional domains
`.by`, `.com`, `.com.tr`, `.kz`, `.ua` and `.uz`. Extra share parameters
are removed from recordings. Artist pages, short links and private
playlists are unsupported. The existing radio limits apply, including
100 entries and 256 KiB per catalog response. A large album or playlist
can exceed the byte limit before reaching 100 tracks.

## Playback and account access

The server reads public catalog metadata for etching. Each listener's
client contacts Yandex directly for playback and artwork, regardless of
which YouTube build is installed. Each track gets a fresh MP3 link when
it starts. The disc stores page links, titles and artist names. Players
can hear different durations if their accounts have different access.

Anonymous access is the default. Yandex can offer a preview, deny access,
or make a different selection of tracks available depending on the
account and network. To use your own existing Yandex Music OAuth token
on a trusted server, follow these steps.

1. In your Minecraft instance, create `config/etched-yandex-token.txt`
   containing only your own token on one line. Keep it private. Do not
   include it in modpacks, exports, screenshots, logs or support requests.
2. Open **Mods → Re-Etched → Config → Client → Yandex Music**, enable
   **Use my Yandex Music account**, and save. The equivalent setting in
   `config/etched-client.toml` is `useYandexOAuth = true` under
   `["Yandex Music"]`. NeoForge adds this section to existing configs.
3. Restart the track. To stop using the account, turn the setting off
   and remove the private file.

The client reads the file only for a track's playback request to
`https://api.music.yandex.net/tracks/<id>/download-info`. It never sends
the token to the game server, players, artwork hosts or media hosts.
The client rejects redirects on the authenticated request. Anyone who
can read your instance files can read the token. Nearby players can
start playback through a radio or disc, so only enable the account on
servers you trust.

## Troubleshooting

- **HTTP 451** means the catalog or stream is unavailable on the network
  making the request. The etching table reports a server-side restriction.
  A radio or disc playback error concerns the listening client.
- **Authorization failed** means the local file is missing, malformed, or
  Yandex rejected authorization. Turn off account access to test anonymously.
- **No playable audio** can mean that a track is unavailable, the playlist
  is empty, or Yandex offered no supported MP3. Account access does not
  guarantee a full-length stream.

The integration is based on the [BazZziliuS/etched provider](https://github.com/BazZziliuS/etched/blob/b588c4b778c8394c457e258e7cb510005b8cca26/src/main/java/gg/moonflower/etched/common/sound/download/YandexMusicSource.java).
It uses an unofficial API which may change. The automated tests use
local catalog and media fixtures. They do not prove live service availability.
