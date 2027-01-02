English | [한국어](NEMESIS-패키지-규칙)

Read this page if you change the app or its package. You don't need it just to build.

The package, its install scripts and the checks follow NEMESIS 1.18.0. Before you change them, read [Packages](https://github.com/xwtk/hmg_nemesis/wiki/Packages) and [Install-Internals](https://github.com/xwtk/hmg_nemesis/wiki/Install-Internals) in the NEMESIS wiki. If something is unclear, look it up in the 1.18.0 source and don't rely on an older one.

## Version
Edit only the `package-version` line in `native/nemesis/pkg/NEMESIS.data`. The app takes its version from there too. Use three numbers joined by dots, such as `1.2.3`. A hotfix for a release gets a fourth number, such as `1.2.3.1`. Only the first number can be higher than 99.

## App ID
If you adapt the app for another car, or want to keep your build separate from the releases, give it its own ID. Edit only the `id` line in `native/nemesis/pkg/NEMESIS.data`. The app, the file name on the USB drive and the scripts in the car all take the ID from there. It is made of lowercase words joined by dots, such as `com.example.mydrive`.

For another car, change `os` and `models` in the same file too. Otherwise NEMESIS shows the package as not compatible.

- Choose the ID **before you install the app in the car for the first time.** If you change it later, the car sees a different app. The old one stays installed, and its recordings and maps don't carry over.
- Change the name too, or the car will show two apps with the same name. NEMESIS shows the `name` from the same file. The app list shows `app` from `native/app/src/main/res/values/strings.xml`.
- If you install both apps, both of them record, and each keeps its own maps.

If the ID is the same but the [signing key](Signing-key) is different, the car refuses the update.

## The NEMESIS packager
The build uses the packager that comes with NEMESIS, `tools/make_nemesis_package.py`. Set `NEMESIS_SRC` to the `NEMESIS Source/native` folder of the 1.18.0 source. The tool looks only there and never searches the computer:
```bash
export NEMESIS_SRC="$HOME/hmg_nemesis/NEMESIS Source/native"
```
- `./drive.py check` tells you whether the tool found it.
- If `NEMESIS_SRC` isn't set, the tool says so and makes a package with the same contents itself. **If you changed anything in `native/nemesis/pkg`, build the package on a computer that has the source.**
- If the source is older than 1.18.0, the build stops.

## Package description
These rules apply to `native/nemesis/pkg/NEMESIS.data`:

| Entry | Rule |
|---|---|
| `version` | `1.2`. NEMESIS treats anything lower as an old package that modifies `/system`. 1.3 is needed only for LivePatch |
| `package-version` | Only numbers joined by dots |
| `short-desc`, `changelog` | Up to 64 characters. `changelog` is an optional line about what changed in this version |
| `detailed-desc` | Up to 256 characters |
| `favicon` | `icon.png`, the icon in NEMESIS Manager. The build copies it from the app's own icon, `native/app/src/main/res/drawable-hdpi/icon.png` (162 x 162), so replace only that file. The drawing is `docs/pictures/icon.svg` |
| `os` | The firmware the app was tested on. NEMESIS compares it with `ro.build.product`, which has `0000` where SW Info shows `S5W_M`, so write `*` there. Separate several with commas |
| `models` | The car. NEMESIS compares it with the name of the car's folder in `/system/onebin`, such as `cvev_kr`. `EV6` is only there for people to read |
| `depends` | Leave it out. If you start using something new in 1.18.0, such as `[setting.N]`, write `usb-handler@>=1.18.0` |
| `package`, `component` in `[app.N]` | **Leave them out.** Otherwise every update uninstalls the app first and the recordings are lost |

## Install scripts
- Start with `#!/system/bin/sh` and use only commands from the car's toolbox.
- Don't change `/system`, and don't use `remount`.
- `post.sh` first gives the app the `READ_LOGS` permission with `pm grant`. The [guidance on the map](Guidance) needs it. Android grants only what `AndroidManifest.xml` asks for. Keep that line at the top: copying maps takes minutes, and an app opened in the meantime would run without the permission until it is started again.
- `preun.sh` runs both when the package is updated and when it is removed. Let it uninstall the app only if you are sure the package is being removed. It reads the installer's command line to tell: `uninstall` or `wipe` means removal, `--update` or `usb-install` means an update, and with anything else the app stays.
- If the app can't be uninstalled, `preun.sh` ends with an error. NEMESIS then keeps the package in its list, and you can remove it again.
- Maps are kept in `/oem_data/<app ID>` and in the app folder on `/data`. A new map goes to the one chosen in the app, or else to the one with more room left. The app keeps the choice as `into` in `shared_prefs/map.xml`, and `post.sh` reads it there. `post.sh` and `MapFiles.java` both decide this, so if you change the folder, the space left free or the name of the setting, change it in both. Android doesn't delete `/oem_data/<app ID>` with the app, so `preun.sh` does.

## How 1.18.0 installs
- It looks only at the USB drive at `/storage/usb0`. It copies the zip into the car and installs it from there.
- If an update fails, it reinstalls the old version.
- Removing the app also deletes its log folder, `/data/nemesis/logs/<app ID>`. Copy any logs you need first.

## Test the package
`native/nemesis/check.sh` (macOS only) takes the installer from the 1.18.0 source and uses it to install, update and remove the package in `native/dist/drive-recorder`. It also tries an update that should be refused and a removal that fails. `NEMESIS_SRC` has to be set here too.

Run it whenever you change `native/nemesis/pkg`. The packager checks only the description, so it won't notice if a file named there is missing. The test only imitates LivePatch and the install queue.

## Moving to a newer NEMESIS
1. In the NEMESIS wiki, read what changed about packages and installation.
2. Get the new source. Update the version in `NEMESIS` in `native/drive.py`, then the version check in `native/nemesis/check.sh`, and point `NEMESIS_SRC` to the new source.
3. Run `build`, then `native/nemesis/check.sh`. If it doesn't compile, the installer probably has new functions. Add them to the list of empty functions in `check.sh`.
4. Update the version on this page and in the README.
