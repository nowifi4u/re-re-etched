# Yandex Music

Use the [standard JAR](../README.md#install-or-update) on the server and clients. No extra software is needed.

Paste a full public link from `music.yandex.ru` or a supported regional domain.

| Source | Example path |
|---|---|
| Track | `/track/123` or `/album/456/track/123` |
| Album | `/album/456` |
| Playlist | `/users/name/playlists/123`, `/playlists/lk.example` or `/playlist/lk.example` |

A radio loads the current list when it starts. A disc keeps the list from when it was etched. Lists are limited to 100 entries and 256 KiB of catalog data.

## Optional account access

Anonymous playback may only offer a preview. To use your own account on a trusted server, follow these steps.

1. Save your existing OAuth token as one line in the **client's** `config/etched-yandex-token.txt`. Keep this file private and out of shared modpacks.
2. Open **Mods → Re-Etched → Config → Client → Yandex Music** and enable **Use my Yandex Music account**.
3. Save and restart the track. If authorization fails, check the file or disable the setting.

Each player streams directly from Yandex. Only the player's client uses the token. The server looks up public disc metadata.

**HTTP 451** means Yandex is unavailable on the requesting network. At the etching table this is the server's connection. During playback it is the listener's connection.
