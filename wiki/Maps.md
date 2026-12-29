English | [한국어](지도)

The app draws OpenStreetMap maps stored in the car, so it needs no internet while you drive. It records your drives even where you have no map.

There are 401 maps. Most countries have one each. Large ones such as the US, Germany and Japan are split into states or regions. You can look up every name and size in the [map list](Map-list).

## How much fits
**All your maps together can take up about 1,000 MB, and a single map about 700 MB.** The exact amount depends on what else is installed in the car. Pick only the places you will drive in.

The car has two storages for maps, and the app uses both:

| Storage | Size | Free on the test car | The app always leaves |
|---|---|---|---|
| `/data` | 1 GiB, shared by all apps | About 840 MB | 100 MB |
| `/oem_data` | 1 GiB, shared with stock files and NEMESIS | About 530 MB | 200 MB |

A new map goes to the storage with more room left, unless you [choose one yourself](#choose-the-storage). One map can't be split between the two. If there is no room, the app tells you how much to free up.

23 of the 401 maps are larger than 700 MB, for example Norway, England and California. They are in bold in the [map list](Map-list) and probably won't fit.

During an update the old map stays until the new one is ready, so the car needs room for both. If there isn't enough, delete the old map first and download it again.

## Manage and delete maps
The Map screen shows how much is free on each storage. The purple part of the bar is maps, and the gray part is everything else. The app counts 1 MB as 1,000,000 bytes, so its numbers can be about 5% higher than in other tools.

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
- "/data" or "/oem_data" always uses that one, for Wi-Fi downloads and for maps from USB. "Up to" shows the size of the largest map that still fits.

If the storage you chose is full, the app doesn't switch by itself. When the map fits on the other storage, a button such as "Use /data" appears on the Map screen. It stores only that map there, and your choice stays the same.

An installation from USB with NEMESIS follows your choice too. It can't ask, so it skips a map that doesn't fit. Make room, then copy the map from USB in the app.

## Move a map
1. Under "Manage maps", press the map.
2. Press "Move to /data" or "Move to /oem_data". The button shows the storage the map will go to.

- The app copies the map, compares the copy with the original, and then deletes the original. If the power goes off in between, the map is still there.
- The other storage needs room for the whole map. If it's too full, you can't press the button, and it shows how much space is missing. The app keeps some space free for the car, so this can happen even if the map is smaller than the free space. You don't need Wi-Fi.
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
- The bottom line shows how many maps you ticked, their total size and whether they fit. "No room" marks a map that is larger than the space left.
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

## Install from USB
To get a map file, click its size in the [map list](Map-list). The map of South Korea is also in the [latest release](../releases/latest).

Put the map files at the top level of the USB drive, next to `NEMESIS.data` and the zip file, and install as usual. The maps are installed along with the app.

- Keep the original file names, such as `south-korea.map`. The only exception is the US state of Georgia. Its file has the same name as the country's, so rename it to `us-georgia.map`.
- Maps that are already in the car stay as they are.
- Maps are copied in order of file name. If one doesn't fit, it is skipped and the app is installed anyway.
- If a map file was cut off, for example because the USB drive was pulled out too early on the computer, the app deletes it when it opens. Copy the file to the USB drive again and reinstall.

You can also add a map later. Plug in a USB drive that has the map for where you are, and press "Copy from USB" on the Map screen. This button hasn't been tested in a car yet.

## Pick maps with the build tool
The build tool can also download map files to your computer. For this it needs only Python (see [Setting up your computer](Setting-up-your-computer)).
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
- Downloaded maps stay in the `map` folder next to `native`. You can copy them from there straight to a USB drive.
- You can't get less than one whole map, for example only part of California.

## Updates
The app looks for newer maps when the car connects to Wi-Fi, and once a day while it stays connected. If it finds one, a dot appears on the Map button.

The update starts only when you press "Update". The server has no partial updates, so the app downloads the whole map again. You can keep using the current map in the meantime. The app replaces it once the new one has been downloaded and checked.

On your computer, `./drive.py get` followed by the name of a map downloads it again only if there is a newer version.

## Where the maps come from
[Mapsforge](https://download.mapsforge.org/maps/v5/) makes the map files from [OpenStreetMap](https://www.openstreetmap.org/copyright) data. © OpenStreetMap contributors, ODbL.
