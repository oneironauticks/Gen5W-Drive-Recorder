English | [한국어](컴퓨터-준비하기)

You only have to do this once per computer. The macOS steps are tested. **The Linux and Windows steps haven't been tested yet.**

| | What you need |
|---|---|
| Python | 3.8 or later, no extra libraries |
| JDK | 17 |
| Android SDK | `platforms;android-35`, `build-tools;35.0.1` |
| Signing key | The first build creates one. If the car already has an app built on another computer, [copy the key from that computer first](Signing-key) |

If you only want to download maps, you don't need any of this. Use [gen5w-maps](Maps#download-maps-with-gen5w-maps).

The first build downloads Gradle and the libraries. If you have Android Studio, you can get the SDK by turning on API 35 and Build-Tools 35.0.1 in its SDK Manager. Either way, the SDK asks you to accept its license.

## Get the source
```bash
git clone https://github.com/oneironauticks/Gen5W-Drive-Recorder.git
cd Gen5W-Drive-Recorder/native
```
If you don't have Git, choose Code > Download ZIP on GitHub and unzip the file. That folder is called `Gen5W-Drive-Recorder-main`.

Keep the whole folder. The build tool in `native` also uses `android` and `licenses`.

| Folder | What is in it |
|---|---|
| `native` | The app's screens, the build tool `drive.py` and the NEMESIS package |
| `android` | The recording code and the list of maps |
| `gen5w-maps` | The program that downloads maps to a computer |
| `licenses` | The license texts that go into the app |
| `docs/pictures` | The screenshots in the README and the wiki, and the drawing of the app icon |
| `wiki` | A copy of these pages |
| `map` | The maps you download. The build tool creates this folder |

Run all commands in the `native` folder. In the steps below, the last one, `check`, tells you if anything is still missing. On Linux and Windows, run the tool's own test once as well, with `python3 tools/drive_test.py` (`py tools/drive_test.py` on Windows). It works offline.

## macOS
```bash
brew install python
brew install --cask temurin@17 android-commandlinetools
sdkmanager --sdk_root="$HOME/android-sdk" "platforms;android-35" "build-tools;35.0.1"
./drive.py check
```

## Linux
These steps are for Ubuntu 22.04 and 24.04 on x86-64. ARM Linux won't work, because Google's Android build tools for Linux are x86-64 only.
```bash
sudo apt install openjdk-17-jdk python3 unzip curl
curl -LO https://dl.google.com/android/repository/commandlinetools-linux-13114758_latest.zip
unzip commandlinetools-linux-13114758_latest.zip
./cmdline-tools/bin/sdkmanager --sdk_root="$HOME/android-sdk" "platforms;android-35" "build-tools;35.0.1"
./drive.py check
```

## Windows
Run this in PowerShell:
```powershell
winget install EclipseAdoptium.Temurin.17.JDK
winget install Python.Python.3.13
```
Then open a new PowerShell window and run:
```powershell
curl.exe -LO https://dl.google.com/android/repository/commandlinetools-win-13114758_latest.zip
tar -xf commandlinetools-win-13114758_latest.zip
.\cmdline-tools\bin\sdkmanager.bat --sdk_root="$env:USERPROFILE\android-sdk" "platforms;android-35" "build-tools;35.0.1"
py drive.py check
```
- Keep the project in a short path with English letters only, such as `C:\Gen5W-Drive-Recorder`. The Android build tools don't accept other letters.
- If Gradle stops with `Unable to establish loopback connection`, create `C:\Temp` and run `$env:JAVA_TOOL_OPTIONS="-Djdk.net.unixdomain.tmpdir=C:\Temp"` first.

## If you installed them somewhere else
The tool looks for the JDK and the SDK in the usual places. If yours are somewhere else, set `JAVA_HOME` for the JDK and `ANDROID_HOME` for the SDK.

Next: [Building](Building)
