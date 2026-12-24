![New Music Builder](docs/images/NewMusicBuilder-640-transparent.png)

# New Music Builder (Java)

A Java port of New Music Builder 0.4.3, the builder software for
[Tali's New Music](https://steamcommunity.com/sharedfiles/filedetails/?id=3739256725). It makes music packs for
Project Zomboid (Build 42): cassettes, vinyl records and CDs with one or more songs.

It can open the projects of the Python version, see [Projects](#projects).

## Differences to the Python version

- There is one `mod.info`, in the `42` folder, with its `poster.png` and `icon.png`.
- All media files (Lua, scripts, textures, sounds, translations) are in `common/media`.
- There is no separate folder for converted songs. They go straight into the mod.
- Items can have a price. Those with a price are added to the shop (see below).
- The window is simpler.

## Get it

Every push to the `java` branch is built by GitHub Actions. Open the **Actions** tab, choose the latest **Build** run and
download the artifact for your system: `NewMusicBuilder-windows`, `NewMusicBuilder-linux` or `NewMusicBuilder-macos`.
You have to be signed in to GitHub. Builds are kept for 30 days; **Run workflow** makes a new one.

The artifact is a zip file with `NewMusicBuilder.jar` inside. It needs [Java 17 or later](https://adoptium.net/). Open it
with a double click, or run:

```
java -jar NewMusicBuilder.jar
```

ffmpeg is included, but only for the system the file was built for.

## Use it

1. **Mod** tab: enter the name and ID of the mod and choose the Workshop folder, usually `Zomboid/Workshop` in your user
   folder.
2. **Music** tab: add an entry for each album, or one for a list of singles, and add the songs. You can drop files and
   folders on the tables.
3. Choose a cover, and pictures for the items.
4. Enter prices for what should be sold.
5. **Export mod**. The pack is written to the Workshop folder. An older export with the same name is replaced
   with everything in it.

A song whose file is missing is kept from the last export of the same pack, with the audio settings it had then. This
works for packs with the same mod name, mod ID and Workshop folder that were exported with this version of the program.
If there is no such copy, the program lists the songs and asks before it exports without them.

### Library

The library below the list of albums is for picking songs. Add folders with **Add folder...**, or drop folders and songs
on it. Then drag songs or whole folders from there to a table or to an album in the list, or select them and use the
**Add to ...** buttons. Songs of the album that is shown are grey, and can be hidden.

The library is the same for all projects. It only refers to the files: nothing is copied, moved or deleted. Use
**Refresh** after adding files to a folder.

### Projects

**Open project (.json)...** and **Save project (.json)** are next to the tabs and in the **File** menu. The program also
remembers unsaved work until the next start.

Files of the original New Music Builder are opened the same way:

- Projects that you have saved there (`.nmbproj.json`).
- What was open there last, saved or not (`last_session.json`). On Windows, use **File > Import last session of the
  original New Music Builder**. The entry is there when the file exists in
  `%LOCALAPPDATA%\NewMusicBuilder\workspace`.

These files are not changed. Saving asks for a new file, because the original does not know about prices and would
remove them. A project refers to songs and covers by their location, so they have to be where they were. The log lists
files that are missing.

### Shop prices

The prices are written to `common/media/lua/shared/ShopXItems/Shop_Music_<mod ID>.lua`, in the format of `KWRR_Shop` for
Shops Expanded. The items appear in its tabs for cassettes, vinyl and CDs.

Cassette, vinyl and CD have their own prices, for each album and for each single song in the table. Items without a price
are not sold. Without any price, there is no shop file.

With "split A/B", the A side and the B side have an item each, because that is how the New Music mod flips a disc or tape.
The shop sells it once, with the A side up.

A pack with prices requires the shop mod. It also has to load after it, because the shop starts with an empty list. The
export takes care of both with `require` and `loadModAfter` in `mod.info`. If your shop has another mod ID than
`KWRR_Shop`, change it in the **Mod** tab. Without an ID there, the pack does not require a shop.

### What is exported

```
<Mod name>/
  workshop.txt
  preview.png
  Contents/mods/<Mod ID>/
    42/
      mod.info, poster.png, icon.png
    common/media/
      lua/        albums, translations, distribution, ShopXItems
      scripts/    items, models and sounds
      sound/      songs
      textures/   pictures made from covers and your own pictures
```

`workshop.txt` is written anew with each export. The ID that Steam gives to an uploaded item is taken over from the old
file, so the next upload updates that item. This needs the same mod name and Workshop folder, because that is where the
old file is.

A song that is used several times, for example as a single and on a mixtape, is stored once.

## Build it

This needs a JDK (17 or later) and Maven:

```
mvn verify
java -jar target/NewMusicBuilder.jar
```

The program keeps its own files, such as the last project and textures made from covers, in
`%LOCALAPPDATA%\NewMusicBuilderJava` on Windows, `~/Library/Application Support/NewMusicBuilderJava` on macOS and
`~/.local/share/NewMusicBuilderJava` on Linux. Set the environment variable `NMB_FFMPEG` to use another ffmpeg.

## Copyright and License

Copyright © 2026 Talismon. All rights reserved.

This repository is published to establish authorship and development history.
No part of this project may be copied, redistributed, reuploaded, modified for release, or incorporated into another
application, mod, tool, or project without explicit written permission.

See [LICENSE.md](LICENSE.md) for full terms. The builds on GitHub Actions are for testing and are not a release.
