English | [한국어](지도)

The app draws OpenStreetMap maps stored in the car, so it needs no internet while you drive. It records your drives even where you have no map.

There are 401 maps. Most countries have one each. Large ones such as the US, Germany and Japan are split into states or regions. You can look up every name and size in the [map list](Map-list).

## How much fits
**All your maps together can take up about 1,000 MB, and a single map about 700 MB.** The exact amount depends on what else is installed in the car. Pick only the places you will drive in.

The car has two storages for maps, and the app uses both:

| Storage | Size | Free on the test car | Reserved |
|---|---|---|---|
| `/data` | 1 GiB, shared by all apps | About 840 MB | 105 MB |
| `/oem_data` | 1 GiB, shared with stock files and NEMESIS | About 530 MB | 210 MB |

The app never puts maps in the reserved space. When `/data` is almost full, the car warns that storage is low and clears app caches. On `/oem_data`, NEMESIS needs room for its own files.

A new map goes to the storage with more room left, unless you [choose one yourself](#choose-the-storage). One map can't be split between the two. If there is no room, the app tells you how much to free up.

23 of the 401 maps are larger than 700 MB, for example Norway, England and California. They are in bold in the [map list](Map-list) and probably won't fit.

During an update the old map stays until the new one is ready, so the car needs room for both. If there isn't enough, delete the old map first and download it again.

## Manage and delete maps
The Map screen shows each storage as a bar:

| Part of the bar | Meaning |
|---|---|
| Purple | Your maps |
| Light purple | Maps still to come |
| Gray | Everything else on that storage |
| Striped | Reserved space |
| Orange | How much is missing when a map doesn't fit |

The number above the bar is how much you can still use for maps. The reserved space is already taken off. The app counts 1 MB as 1,000,000 bytes, so its numbers can be about 5% higher than in other tools.

Press "Manage maps" to see every map in the car with its date, size and storage. The map marked "Here" covers where you are now, and "New version" means there is an update. Press a map to open its page. There you can update it, [move it](#move-a-map) to the other storage or delete it. "More maps" lets you [download maps of other places](#download-maps-of-other-places).

To delete a map:

1. Under "Manage maps", press the map.
2. Press "Delete". The app shows how much space that frees up.
3. Press "Delete" again to confirm, or "Cancel" to keep the map.

- Deleting a map doesn't delete your recordings.
- A deleted map doesn't download again by itself. Press "Get map" if you want it back.
- "Unfinished" is a download that stopped partway. You can delete it the same way.
- You can't delete a map while it is being downloaded, copied or moved.

If you have several maps, the app shows them all together, even if they are on different storages.

## Choose the storage
Under "Manage maps", "New maps go to" sets where the next map is stored:

- "Auto" uses the storage with more room left. This is the default.
- "/data" or "/oem_data" always uses that one, for Wi-Fi downloads and for maps from USB.

If the storage you chose is full, the app doesn't switch by itself. When the map fits on the other storage, a button such as "Use /data" appears on the Map screen. It stores only that map there, and your choice stays the same.

An installation from USB with NEMESIS follows your choice too. It can't ask, so it skips a map that doesn't fit. Make room, then [copy the map in the app](#copy-maps-in-the-app).

## Move a map
1. Under "Manage maps", press the map.
2. Press "Move to /data" or "Move to /oem_data". The button shows the storage the map will go to.

- The app copies the map, compares the copy with the original, and then deletes the original. If the power goes off in between, the map is still there.
- The other storage needs room for the whole map. If it's too full, you can't press the button. It then shows how much space is missing, with a bar below it that shows what takes up the room. You don't need Wi-Fi.
- While one map is being moved, you can't move, update or download another.

If a car has only one usable storage, "New maps go to" and the move button don't appear.

## Download in the car
1. Connect the car to Wi-Fi.
2. If you have no map for where you are, the Drive screen offers it. Press the button that names your region there, such as "Get South Korea (275MB)", or press "Get map" on the Map screen.

The first map downloads by itself if only one map covers your location and the Wi-Fi isn't a phone hotspot. If it might be a hotspot, the app tells you how much data the map will use. When a download over a hotspot is interrupted, it waits until you press "Resume download".

## Download maps of other places
You can pick maps for a trip ahead of time, several at once.

1. On the Map screen, press "Manage maps", then "More maps".
2. Press a region, such as "Europe". Large countries, such as the US, Germany and Japan, open once more and list their states or regions.
3. Tick the maps you want. What you ticked stays when you go back and open another region.
4. Press "Download". The maps download one after another in the order you ticked them.

- The place you are in now comes first and is marked "Here". Inside a large country you are in, the other states follow from the nearest to the farthest. Everything else is sorted by name.
- The bars at the bottom show how full the storages will be with the maps you ticked. "No room" marks a map that doesn't fit. You can still tick it to see how much space is missing, but "Download" works only when everything you ticked fits.
- New maps go to the storage you set under [New maps go to](#choose-the-storage).
- You need Wi-Fi to press "Download". On a phone hotspot the maps use your phone's data.

"Manage maps" shows the progress, with the maps still to come marked "In the queue". You can leave the screen or close the app while they download.

- "Pause" stops after what has been downloaded so far, and "Resume" carries on from there.
- To take a map off the list, press it and then "Do not download".
- If Wi-Fi drops, even for a few seconds, the list is kept. On normal Wi-Fi the download carries on by itself when the connection is back. On a phone hotspot it waits until you press "Resume".
- The list is also kept when the car is turned off. The download carries on after you open the app again.
- If the power goes off while a map is being written, the app goes back to the last part it knows is safe and downloads the rest again.
- If the storage fills up partway, the download stops and the app shows how much space is missing. Make room and press "Resume".

This screen hasn't been tested in a car yet.

## Maps from USB
To get a map file, click its size in the [map list](Map-list). To get several at once, use [gen5w-maps](#download-maps-with-gen5w-maps). The map of South Korea is also in the [latest release](../releases/latest).

### Copy maps in the app
A USB drive with nothing but map files on it is enough. You need neither Wi-Fi nor NEMESIS.

![Copying maps from a USB drive in three steps](https://raw.githubusercontent.com/oneironauticks/Gen5W-Drive-Recorder/main/docs/pictures/usb-maps-en.png)

The maps and the free space in the picture are only examples.

1. Copy the map files to the top level of a USB drive, or to a folder called `map` on it. The drive has to be formatted as FAT32 or exFAT.
2. Plug the drive into the car. On the Map screen, press "Manage maps", then "Copy from USB".
3. New maps that fit are already ticked. Change the ticks if you like, then press "Copy".
4. Leave the drive plugged in until the app says you can remove it.

- The file names don't matter. The app recognizes a map by the area stored in the file.
- The app only reads the USB drive. It doesn't write anything to it.
- "Stored" means the car already has this version or a newer one. A "New version" replaces the map in the car.
- "No room" marks a map that doesn't fit. You can still tick it to see how much space is missing.
- "Incomplete file" means the file was cut off. Copy it to the USB drive again on your computer. "Can't be used" means it isn't one of the 401 maps.
- If a download is running, it waits until the maps from USB are copied and then carries on.
- "Stop" ends the copying, and the maps copied so far stay in the car. If you turned the car off in between, copy the rest again.

If the drive has the map for where you are, you can also press "Copy from USB" on the Map screen itself.

### Install maps along with the app
Put the map files at the top level of the USB drive, next to `NEMESIS.data` and the zip file, and install as usual. The maps are installed along with the app.

- Keep the original file names, such as `south-korea.map`. The only exception is the US state of Georgia. Its file has the same name as the country's, so rename it to `us-georgia.map`.
- Maps that are already in the car stay as they are.
- Maps are copied in order of file name. If one doesn't fit, it is skipped and the app is installed anyway.
- If a map file was cut off, for example because the USB drive was pulled out too early on the computer, the app deletes it when it opens. Copy the file to the USB drive again and reinstall.

## Download maps with gen5w-maps
`gen5w-maps` is a command line program for macOS 13 or later, Windows 10 or later, and Linux. It downloads the maps you pick and saves them to a USB drive or a folder. You don't need to install anything else.

### Start it
On macOS, paste this line into Terminal:
```bash
curl -fL https://github.com/oneironauticks/Gen5W-Drive-Recorder/releases/download/maps-1.0.0/gen5w-maps-macos.tar.gz | tar xz gen5w-maps && ./gen5w-maps
```
On Linux, replace `macos` in the line with `linux-x64`, or with `linux-arm64` on an ARM computer.

On Windows, download [gen5w-maps-windows.zip](../releases/download/maps-1.0.0/gen5w-maps-windows.zip), extract it and double-click `gen5w-maps.exe`.

The program stays in the folder where you ran the line. To start it again later, type `./gen5w-maps` in that folder. The files for all systems are on its [release page](../releases/tag/maps-1.0.0).

### Pick maps
The program lists the regions with numbers. Go into a region and add the maps you want. When you are done, press Enter and choose the USB drive.

| What you type | What happens |
|---|---|
| A number or a name | Opens a region, or adds a map. Type the map again to take it out |
| `1 3` or `norway, austria` | Adds several maps at once |
| `b` | Goes back |
| Enter | Finishes, once you have added a map |

- Your picks stay when you go to another region. After each one the program shows the total size, and it tells you if the maps won't all fit in the car.
- USB drives are listed with their format and free space. You can also choose the current folder, or type the path of another folder.
- If a download breaks off, run the same command again. It carries on from there.
- When the download is finished, eject the USB drive and [copy the maps in the app](#copy-maps-in-the-app).

### Use it without the lists
If you know the names of the maps, type them after `get`. The names are in the [map list](Map-list).

| Command | What it does |
|---|---|
| `gen5w-maps get kansai kanto` | Downloads these maps. A map that is already in the folder is downloaded again only if there is a newer version |
| `gen5w-maps get europe` | Lists the countries in Europe to pick from |
| `gen5w-maps get kansai --to /Volumes/USB` | Saves the map there without asking. On Windows, use a path such as `E:\` |
| `gen5w-maps list japan` | Shows the maps in Japan and their sizes. Without a name, it shows the regions |
| `gen5w-maps --help` | Shows the commands and the regions |

Type `./gen5w-maps` on macOS and Linux, and `.\gen5w-maps` on Windows, if you are in the folder where the program is.

### If your computer blocks it
The program doesn't have a paid signature, so your computer may stop it the first time.

- macOS stops it only if you downloaded the file with a browser. Open System Settings > Privacy & Security and press "Open Anyway", or use the line above.
- If Windows shows "Windows protected your PC", click "More info" and then "Run anyway". On Windows 11 with Smart App Control turned on, it may not start at all. Use the [map list](Map-list) then.

## Pick maps with the build tool
If you build the app yourself, the build tool can download maps too. For this it needs only Python (see [Setting up your computer](Setting-up-your-computer)).
```bash
cd native
./drive.py --help                    # commands and the list of regions
./drive.py maps europe               # countries in Europe and their map sizes
./drive.py get europe                # pick several countries in Europe and download them
./drive.py get switzerland california    # download countries or states by name
./drive.py build --map us            # pick several US states and include them in the package
```
Go into a region and add countries or states one at a time. You can't download a whole continent or a large country at once, because it wouldn't fit in the car. Europe alone is about 25 GB.

| What you type | What happens |
|---|---|
| A number or a name | Adds the map, or removes it if you already added it |
| `1 3` or `norway, austria` | Adds several maps at once |
| A region, such as `germany` | Goes into that region |
| Enter | Goes back, or finishes if you are in the first list |

- Your picks stay when you move to another region. After each one the tool shows the total size, and it warns you when the total goes over 1000 MB.
- `*` marks maps you already have. `!` marks a single map over 700 MB.
- `georgia` is both a country and a US state, so the tool asks which one you mean. You can skip the question by typing `europe/georgia` for the country or `us-georgia` for the state.
- Downloaded maps stay in the `map` folder next to `native`. Put the files, or the whole folder, on a USB drive and [copy them in the app](#copy-maps-in-the-app).
- You can't get less than one whole map, for example only part of California.

## Updates
The app looks for newer maps when the car connects to Wi-Fi, and once a day while it stays connected. If it finds one, a dot appears on the Map button.

The update starts only when you press "Update". The server has no partial updates, so the app downloads the whole map again. You can keep using the current map in the meantime. The app replaces it once the new one has been downloaded and checked.

On your computer, `gen5w-maps get` followed by the name of a map downloads it again only if there is a newer version.

## Where the maps come from
[Mapsforge](https://download.mapsforge.org/maps/v5/) makes the map files from [OpenStreetMap](https://www.openstreetmap.org/copyright) data. © OpenStreetMap contributors, ODbL.

The app downloads them from the Mapsforge server. `gen5w-maps` tries a [mirror](https://ftp-stud.hs-esslingen.de/pub/Mirrors/download.mapsforge.org/) at Esslingen University in Germany first, and uses the Mapsforge server if the mirror doesn't have the newest version.
