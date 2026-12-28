English | [한국어](서명-키)

Every Android app is signed with a key. Each computer has its own, and the first build creates one if there is none. If you already have a key, for example from Android Studio, the build uses it.

**Always use the same key for the same car.** If the key is different, the car refuses the update and keeps the installed app and its recordings. To install the other build anyway, you would have to uninstall the app first, and that deletes your recordings and the maps stored in the app.

## What to do
| Situation | What to do |
|---|---|
| You are installing the app in the car for the first time | Nothing. Just build |
| The car already has the app from another computer | **Before you build,** copy the key file from that computer to the same place on this one. If you have already built and got a new key, replace that file and build again |
| You use two computers for one car | Keep the same key file on both |
| You built the app yourself and want to install a release, or the other way round | The keys are different, so the car refuses the update. Stay with one of them, or [give your build its own app ID](Packaging-for-NEMESIS#app-id) |

## Where the key file is
| System | Key file |
|---|---|
| macOS, Linux | `~/.android/debug.keystore` |
| Windows | `%USERPROFILE%\.android\debug.keystore` |

## Keep it safe
- Back it up. If you lose it, you can't make the same key again.
- Don't give it to anyone or upload it anywhere public. Anyone who has it can make a file that replaces the app in your car. Other people can create their own key.
- `check` and `build` show the first 8 characters of the key's fingerprint. If they match on two computers, both have the same key.
- If the tool says it created a new key on a computer you have used before, the old key is gone. Restore it from your backup.
