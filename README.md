# Re-Etched for our private server

Minecraft **1.21.1** · NeoForge **21.1.265 or newer in 21.1.x** · Java **21**

## Install or update

Use the **standard JAR** from `neoforge/build/libs/` on the server and every client. It includes [Yandex Music](neoforge/YANDEX_MUSIC.md). For [YouTube and YouTube Music](neoforge/YOUTUBE.md), choose the matching bundles instead.

1. Stop the server and game. Back up the world and configs.
2. Replace the old Etched or Re-Etched JAR in each `mods/` folder. Keep **one** JAR per installation.
3. Keep your existing TOML files and restart. NeoForge adds missing settings automatically.

## Play

- **Radio** — Paste a public link and press **Play**.
- **Disc** — Put a blank disc and label in the etching table, paste the link, then take the disc to a jukebox or boombox.

SoundCloud, Bandcamp, direct MP3 and Ogg Vorbis links also work. Radios accept M3U and PLS stations. Discs accept PCM WAV.

Use public links without credentials. Nearby radios and discs can make your client contact external sites. Recent station URLs are stored locally.

## Settings

- **Client** — Open **Mods → Re-Etched → Config → Client** or edit `config/etched-client.toml`.
- **Server** — Edit `config/etched-server.toml`. If `<world>/serverconfig/etched-server.toml` exists, edit that instead. Run `etched reload` in the console or `/etched reload` as an operator.

## Build

From the repository root with JDK 21, run `./gradlew -p neoforge test build`. On Windows use `.\gradlew.bat -p neoforge test build`.

[Changes](neoforge/CHANGELOG.md) · [Original Etched](https://github.com/jacksonhardaway/etched) · [License](LICENSE) · [Credits and notices](THIRD_PARTY_NOTICES.md)
