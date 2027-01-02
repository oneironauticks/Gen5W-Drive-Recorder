English | [한국어](빌드하기)

You build with one tool, `drive.py`. Its commands are the same on macOS, Linux and Windows, except that on Windows you type `py drive.py` instead of `./drive.py`. If you haven't used this computer for building before, [set it up](Setting-up-your-computer) first. The tool's messages are in Korean for now.

## Make the files for the USB drive
```bash
cd native
./drive.py build
```
1. Choose `1` to build without maps or `2` to include them.
2. If you include maps, pick them by number from the ones you already have. If you have none, or you choose the last item in the list, go into a region and [pick countries or states](Maps#pick-maps-with-the-build-tool).
3. The tool downloads the maps you don't have yet and shows the progress, speed and time left. They stay in the `map` folder next to `native`, so the next build doesn't have to download them again.

The result is always in `native/dist/drive-recorder`. When you build again, only what you chose this time stays there.
```
native/dist/drive-recorder/
  NEMESIS.data
  com.oneironauticks.driverecorder.zip
  south-korea.map        only if you included maps
```
Copy the files in this folder to the top level of the USB drive and install with NEMESIS. Don't copy the folder itself, and don't unzip the zip file. The maps are separate files because the installer loads each file in the zip into memory whole.

## Commands
| Command | What it does |
|---|---|
| `build` | Makes the files for the USB drive. It asks whether to include maps |
| `check` | Checks that you have everything you need. Start with this on a new computer |
| `maps europe` | Shows the countries or states in a region with their sizes. Without a name, it shows every map. `*` marks maps you already have |
| `get switzerland new-york` | Downloads maps without building, for example to [copy them in the app](Maps#copy-maps-in-the-app). A map you already have is downloaded again only if there is a newer version |
| `key` | Creates the [signing key](Signing-key). `build` does this for you, so you rarely need it |
| `--help` | Shows the commands and the list of regions |

## Build without questions
Use these in scripts and automatic builds:
```bash
./drive.py build --no-map
./drive.py build --map south-korea
```
- If you give the name of a country or state, the tool doesn't ask anything. If you give a region such as `europe` or `us`, it still asks you to pick.
- Add `--offline` to build without internet. This works once you have built with internet at least one time.

## Checks before packaging
The tool checks the ID, the version and the signing key, and that the app is built for the car's ARM processor. It also looks for missing files, permissions it doesn't know and leftover test GPS code. If anything is wrong, the build stops.

Two more checks compare the app with files that not every computer has. If the files are missing, the tool tells you it skipped the check.
- Everything the app calls has to exist in the car's framework (`system/framework`). **If you changed code or libraries, build the package on a computer that can run this check.**
- NEMESIS has to accept the package description. See [Packaging for NEMESIS](Packaging-for-NEMESIS).

## Publish a release on GitHub
Upload the files from the build separately, just as they are. People who download them copy them to the top level of the USB drive without unzipping anything. The file names must not change. A file called `NEMESIS (1).data`, for example, won't install.

If you include map files, credit [OpenStreetMap contributors](https://www.openstreetmap.org/copyright) in the release description and link to the [Open Database License](https://opendatacommons.org/licenses/odbl/1-0/).

## Build gen5w-maps
[gen5w-maps](Maps#download-maps-with-gen5w-maps) is a separate program written in Go, with its own version number. To build it you need [Go](https://go.dev/dl/) 1.27 or later and nothing else from this page.
```bash
cd gen5w-maps
go test .
go build .
./pack.sh
```
`pack.sh` makes the files for a release in `gen5w-maps/dist`. It only runs on a Mac, because it joins the Intel and Apple silicon programs into one file and signs it.

- `regions.json` and `areas.json` in this folder are copies of the files in `android/app/src/main/assets/map`. If you change the list in the app, copy them again. The test fails if they differ.
- GitHub runs the tests on Windows, macOS and Linux whenever the program or the list of maps changes.
- Give its release the tag `maps-1.0.0`, with the current version number, and turn off "Set as the latest release". The links to the app depend on that label.
- The version is in `main.go`. When you change it, change the download links in the README and on the [Maps](Maps) page too.
