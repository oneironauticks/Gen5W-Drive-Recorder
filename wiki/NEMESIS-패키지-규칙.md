[English](Packaging-for-NEMESIS) | 한국어

앱이나 패키지를 고칠 때 읽는 페이지입니다. 빌드만 한다면 읽지 않아도 됩니다.

패키지와 설치 스크립트, 검사는 모두 NEMESIS 1.18.0 기준입니다. 고치기 전에 NEMESIS 위키의 [Packages](https://github.com/xwtk/hmg_nemesis/wiki/Packages)와 [Install-Internals](https://github.com/xwtk/hmg_nemesis/wiki/Install-Internals)를 읽으세요. 확실하지 않은 것은 1.18.0 소스에서 확인하고, 이전 버전의 소스로 판단하지 마세요.

## 버전
`native/nemesis/pkg/NEMESIS.data`의 `package-version` 줄만 고치면 됩니다. 앱도 여기서 버전을 가져옵니다. `1.2.3`처럼 숫자 세 개를 점으로 잇습니다. 릴리즈를 급히 고친 핫픽스에는 `1.2.3.1`처럼 네 번째 숫자를 붙입니다. 99를 넘어도 되는 것은 첫 숫자뿐입니다.

## 앱 ID
다른 차에 맞게 고치거나 릴리즈와 따로 쓰고 싶다면 앱에 새 ID를 붙이세요. `native/nemesis/pkg/NEMESIS.data`의 `id` 줄만 고치면 됩니다. 앱과 USB에 넣는 파일 이름, 차에서 실행되는 스크립트가 모두 이 ID를 씁니다. ID는 `com.example.mydrive`처럼 영어 소문자 단어를 점으로 이어 만듭니다.

다른 차에 쓸 앱이라면 같은 파일의 `os`와 `models`도 고치세요. 그대로 두면 NEMESIS가 호환되지 않는 패키지로 표시합니다.

- ID는 **차에 처음 설치하기 전에** 정하세요. 나중에 바꾸면 차는 다른 앱으로 봅니다. 먼저 설치한 앱은 그대로 남고, 그 기록과 지도는 넘어오지 않습니다.
- 이름도 함께 바꾸세요. 그대로 두면 차에 이름이 같은 앱이 두 개 보입니다. NEMESIS에는 같은 파일의 `name`이 나오고, 앱 목록에는 `native/app/src/main/res/values/strings.xml`의 `app`이 나옵니다.
- 두 앱을 모두 설치하면 둘 다 주행을 기록하고, 지도도 각각 따로 저장합니다.

ID가 같아도 [서명 키](서명-키)가 다르면 차가 업데이트를 거절합니다.

## NEMESIS 조립기
빌드할 때 NEMESIS에 들어 있는 조립기 `tools/make_nemesis_package.py`를 씁니다. `NEMESIS_SRC`에 1.18.0 소스의 `NEMESIS Source/native` 폴더를 지정하세요. 도구는 지정한 폴더만 보고, 컴퓨터를 뒤져서 찾지 않습니다.
```bash
export NEMESIS_SRC="$HOME/hmg_nemesis/NEMESIS Source/native"
```
- 도구가 조립기를 찾았는지는 `./drive.py check`로 확인합니다.
- `NEMESIS_SRC`를 지정하지 않으면 도구가 그렇다고 알려 주고 같은 내용의 패키지를 직접 만듭니다. **`native/nemesis/pkg`를 고쳤다면 소스가 있는 컴퓨터에서 패키지를 만드세요.**
- 소스가 1.18.0보다 오래됐으면 빌드가 멈춥니다.

## 패키지 설명
`native/nemesis/pkg/NEMESIS.data`는 이 규칙을 따릅니다.

| 항목 | 규칙 |
|---|---|
| `version` | `1.2`. 이보다 낮으면 NEMESIS가 `/system`을 고치는 옛날 방식의 패키지로 봅니다. 1.3은 LivePatch를 쓸 때만 필요합니다 |
| `package-version` | 숫자와 점만 씁니다 |
| `short-desc`, `changelog` | 64자까지. `changelog`에는 이번 버전에서 바뀐 점을 한 줄로 쓰고, 없어도 됩니다 |
| `detailed-desc` | 256자까지 |
| `favicon` | `icon.png`. NEMESIS Manager에 나오는 아이콘입니다. 빌드할 때 앱 아이콘 `native/app/src/main/res/drawable-hdpi/icon.png`(162 x 162)를 복사하므로 그 파일만 바꾸면 됩니다. 원본 그림은 `docs/pictures/icon.svg`입니다 |
| `os` | 앱을 확인한 펌웨어. NEMESIS가 `ro.build.product`와 비교하는데, 이 값에는 SW 정보의 `S5W_M` 자리에 `0000`이 들어 있으므로 그 자리에 `*`를 씁니다. 여러 개면 쉼표로 잇습니다 |
| `models` | 차종. NEMESIS가 `/system/onebin`에 있는 차 폴더의 이름(`cvev_kr` 등)과 비교합니다. `EV6`는 사람이 알아보라고 적은 것입니다 |
| `depends` | 쓰지 않습니다. `[setting.N]`처럼 1.18.0에 새로 생긴 기능을 쓰게 되면 `usb-handler@>=1.18.0`을 넣습니다 |
| `[app.N]`의 `package`, `component` | **쓰지 않습니다.** 넣으면 업데이트할 때마다 앱을 지웠다가 다시 설치해서 주행 기록이 사라집니다 |

## 설치 스크립트
- `#!/system/bin/sh`로 시작하고, 차의 toolbox에 있는 명령만 씁니다.
- `/system`을 고치지 않고, `remount`도 쓰지 않습니다.
- `post.sh`는 맨 먼저 `pm grant`로 앱에 `READ_LOGS` 권한을 줍니다. [지도의 길안내](길안내)에 필요합니다. 안드로이드는 `AndroidManifest.xml`에 적어 둔 권한만 줍니다. 이 줄은 맨 위에 두세요. 지도를 복사하는 데 몇 분이 걸리는데, 그사이에 앱을 열면 앱이 다시 켜질 때까지 권한 없이 돌아갑니다.
- `preun.sh`는 패키지를 업데이트할 때도, 지울 때도 실행됩니다. 패키지를 지우는 것이 확실할 때만 앱을 지우게 하세요. 어느 쪽인지는 설치기의 명령줄을 읽어 구분합니다. `uninstall`이나 `wipe`가 있으면 지우는 것이고, `--update`나 `usb-install`이 있으면 업데이트입니다. 둘 다 없으면 앱을 남깁니다.
- 앱을 지우지 못하면 `preun.sh`가 오류로 끝납니다. 그러면 NEMESIS 목록에 패키지가 남으므로 다시 지울 수 있습니다.
- 지도는 `/oem_data/<앱 ID>`와 `/data`의 앱 폴더에 나눠 둡니다. 새 지도는 앱에서 고른 쪽에 넣고, 고르지 않았으면 공간이 더 많이 남은 쪽에 넣습니다. 앱은 고른 값을 `shared_prefs/map.xml`의 `into`에 저장하고, `post.sh`가 그 값을 읽습니다. 이 판단은 `post.sh`와 `MapFiles.java`가 각자 하므로, 폴더, 남겨 둘 공간, 설정 이름을 바꿀 때는 둘 다 고치세요. 안드로이드는 앱을 지울 때 `/oem_data/<앱 ID>`를 지우지 않아서 `preun.sh`가 지웁니다.

## 1.18.0의 설치 방식
- `/storage/usb0`에 있는 USB만 봅니다. zip을 차에 복사한 다음 설치합니다.
- 업데이트에 실패하면 이전 버전을 다시 설치합니다.
- 앱을 지우면 로그 폴더 `/data/nemesis/logs/<앱 ID>`도 지워집니다. 필요한 로그는 먼저 복사해 두세요.

## 패키지 시험하기
`native/nemesis/check.sh`(맥 전용)는 1.18.0 소스의 설치기로 `native/dist/drive-recorder`의 패키지를 설치하고, 업데이트하고, 지워 봅니다. 거절되어야 하는 업데이트와 실패하는 삭제도 시험합니다. 여기서도 `NEMESIS_SRC`를 지정해야 합니다.

`native/nemesis/pkg`를 고칠 때마다 실행하세요. 조립기는 설명만 검사하기 때문에, 설명에 적힌 파일이 빠져 있어도 알아채지 못합니다. 이 시험에서 LivePatch와 설치 대기열은 흉내만 냅니다.

## 새 NEMESIS로 옮길 때
1. NEMESIS 위키에서 패키지와 설치 방식이 어떻게 바뀌었는지 읽습니다.
2. 새 소스를 받습니다. `native/drive.py`의 `NEMESIS`에 적힌 버전을 고치고, `native/nemesis/check.sh`의 버전 검사를 고친 다음 `NEMESIS_SRC`를 새 소스로 바꿉니다.
3. `build`를 실행한 다음 `native/nemesis/check.sh`를 실행합니다. 컴파일되지 않으면 설치기에 새 함수가 생겼을 가능성이 큽니다. 그 함수를 `check.sh`의 빈 함수 목록에 추가하세요.
4. 이 페이지와 README에 적힌 버전을 바꿉니다.
