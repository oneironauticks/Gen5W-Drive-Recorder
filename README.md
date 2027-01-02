# Gen5W Drive Recorder

English | [한국어](README.ko.md)

Gen5W Drive Recorder is a trip-logging app for electric cars. It runs directly on Hyundai and Kia gen5w head units and records where you drove, how you drove and how much energy you used. You don't need a phone or a server, and your recordings stay in the car. It doesn't record video.

![Drive](docs/pictures/night-3d-en.png)

## What it does

### Drive
- Draws your route along the roads on the map, colored by speed. Where the map has no road, the route stays where GPS measured it.
- Shows distance, time, average and top speed, efficiency and altitude.
- Shows how much power the car is using right now, split into drive, climate, devices and battery care. While the car is charging, it shows the charging power.
- Shows turn guidance on the map while the instrument cluster is guiding you: the next turn, the distance, the road name and the lanes.
- On Korean firmware, shows the speed limit, the next speed or red light camera, and the distance left where your average speed is checked. All of it comes from the stock map.
- Starts recording when you shift out of P and stops when you turn the car off. If you would rather start it yourself, turn off Auto start.
- Counts efficiency like the instrument cluster, including the energy used while you wait in P. The next time you turn the car on, the cluster sends its final number for the last drive, and the recording takes it over. To leave out the energy used in P, turn off Include idling.
- Uses the efficiency unit set in the car: km/kWh, kWh/100km or mi/kWh. With mi/kWh, you see miles, mph and feet.
- Keeps drawing your route in tunnels where GPS drops out, using the car's speed and the roads on the map.

The details are in [Recording and efficiency](../../wiki/Recording-and-efficiency) and [Guidance](../../wiki/Guidance).

### History
![History](docs/pictures/history-en.png)

Open any past drive to see its route, efficiency, energy use and altitude graph. Above the efficiency it says From cluster if the number came from the instrument cluster, and From app if the app worked it out. You can select several drives and delete them together.

To send a drive to your phone, connect the phone to the car's hotspot and scan the QR code on the screen. You get a photo (JPG) or a GPX file. You can leave out everything within 500 m of the start and the end, even where you pass them again on the way.

### Efficiency
![Efficiency](docs/pictures/efficiency-en.png)

See how your efficiency over the last week, month or year compares with the period before it. Tap the graph to see the numbers for one day, or for one month in the year view.

### Map
![Map](docs/pictures/map-en.png)

The app uses OpenStreetMap maps stored in the car, so you don't need internet while driving. There are maps for 401 regions around the world. You can add them over Wi-Fi or from USB, and the app tells you when a newer version is out. It also shows how much storage is left, and lets you choose where maps are stored, move them, and delete the ones you no longer need.

You can view the map north up, heading up or in 3D, and zoom in to a 5 m scale. Up close, roads are drawn about as wide as they are. Drives are recorded even where you have no map.

The app has day and night screens and works in English and Korean. When you open the stock panel on the right, the layout adjusts to the space that is left. In valet mode it hides your route and past drives.

> The distances and energy figures in the screenshots are only examples.

## Requirements
- An electric car with a gen5w head unit (Android 4.4). See the tested head units below.
- [NEMESIS](https://github.com/xwtk/hmg_nemesis) 1.18.0 installed on the head unit. This is the version the app is built for and tested with, so if yours is older, update NEMESIS first.
- A USB drive

### Tested head units
| Car | Chip | Firmware |
|---|---|---|
| Kia EV6 (Korea) | Telechips TCC803x (TCC8031) | `CVEV.KOR.S5W_M.V040.001.261103` |

The app hasn't been tested on any other chip or firmware. New ones are added here once they are confirmed. You can find your firmware version in the car under General Settings > SW Info. NEMESIS supports only head units with `S5W_M` in the version, so `S5W_L` won't work.

The app is marked as compatible only with the head units in this table. On any other car, NEMESIS warns you about that and asks whether to install it anyway. On a Korean EV6 with different firmware, the package is shown in yellow.

## Installation
1. Download these files from the [latest release](../../releases/latest).
   - `NEMESIS.data`
   - `com.oneironauticks.driverecorder.zip`
   - `south-korea.map`, only if you want the map of South Korea
2. Copy the files to the top level of the USB drive. **Don't unzip the zip file.**
3. Plug the USB drive into the car and install with NEMESIS. In the app list, it is called "Gen5W Drive Recorder".

Updating keeps your recordings and maps. **Uninstalling the app also deletes your recordings and the maps stored in it.**

## Getting maps
You can add maps at any time, for where you are or for any other region. Over Wi-Fi, the app downloads them itself. To bring them on a USB drive, get the map files on your computer first:

- For one map, click its size in the [map list](../../wiki/Map-list).
- For several at once, use [gen5w-maps](../../releases/tag/maps-1.0.0), a command line program for macOS, Linux and Windows. You pick countries or states from a list, and it saves the maps to your USB drive. You don't need to install anything else.

On macOS, paste this line into Terminal. It downloads the program and starts it:
```bash
curl -fL https://github.com/oneironauticks/Gen5W-Drive-Recorder/releases/download/maps-1.0.0/gen5w-maps-macos.tar.gz | tar xz gen5w-maps && ./gen5w-maps
```
On Linux, replace `macos` in the line with `linux-x64`, or with `linux-arm64` on an ARM computer. On Windows, download [gen5w-maps-windows.zip](../../releases/download/maps-1.0.0/gen5w-maps-windows.zip), extract it and double-click `gen5w-maps.exe`.

Then plug the USB drive into the car, press "Manage maps" on the Map screen and then "Copy from USB". The [Maps](../../wiki/Maps) page has the details, such as how much fits in the car and what to do if your computer blocks the program.

## Privacy
- Your routes and recordings are stored only in the car. They leave it only when you share them.
- The only server the app connects to is the map server (`download.mapsforge.org`). It doesn't send your location there, but the server can see which map you download. `gen5w-maps` on your computer connects only to that server and to a mirror of it (`ftp-stud.hs-esslingen.de`).
- To show guidance and speed limits on the map, the app reads the messages sent to the instrument cluster from the car's system log. On Korean firmware, it also reads what the stock map writes there about cameras. It never saves or shares the road names.

## Building
You need Python 3.8 or later, JDK 17 and the Android SDK. The commands are the same on macOS, Linux and Windows, except that on Windows you type `py drive.py` instead of `./drive.py`. Building on Linux and Windows hasn't been tested yet.

```bash
cd native
./drive.py check          # check that everything you need is there
./drive.py build          # make the files for the USB drive
```

`build` asks whether you want to include maps. When it is done, copy the files in `native/dist/drive-recorder` to the top level of the USB drive. The tool's messages are in Korean for now.

If you haven't used this computer for building before, start with [Setting up your computer](../../wiki/Setting-up-your-computer), then read [Building](../../wiki/Building).

## Documentation
You can find the details in the [wiki](../../wiki/Home).
- Driving: [Recording and efficiency](../../wiki/Recording-and-efficiency), [Guidance](../../wiki/Guidance)
- Maps: [Maps](../../wiki/Maps), [Map list](../../wiki/Map-list)
- Building: [Setting up your computer](../../wiki/Setting-up-your-computer), [Building](../../wiki/Building), [Signing key](../../wiki/Signing-key), [Packaging for NEMESIS](../../wiki/Packaging-for-NEMESIS)

## Credits
| | License |
|---|---|
| Map data © OpenStreetMap contributors | ODbL 1.0 |
| VTM, Mapsforge | LGPL 3.0 |
| AndroidSVG | Apache 2.0 |
| SLF4J, kXML 2 | MIT |
| Pretendard (modified) | SIL OFL 1.1 |
| Go (in `gen5w-maps`) | BSD 3-Clause |

## License
The app's own code is under the [MIT License](LICENSE). The libraries, font and map data keep their own licenses. [Third-party notices](THIRD_PARTY_NOTICES.md) lists all of them with their copyright and license texts. In the car, press "Open-source licenses" on the Map screen to read the same texts.

## Disclaimer
Gen5W Drive Recorder is an unofficial app, made by an individual and shared for free. It adds software that didn't come with your car, so please take a careful look first, and decide for yourself whether to install it. If anything goes wrong while you install or use it, the responsibility is yours.
