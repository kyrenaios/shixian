# 時憲書

An Android home screen that is a classical Chinese book. The first page is an almanac in
seal script; every app is behind a 目錄, a table of contents. Named for the 時憲書, the
yearly calendar of the Qing court.

![By day: the almanac, the contents, and the volume 讀書](screenshots/day.webp)

By night the book becomes a stone rubbing.

![By night, the same three pages as a rubbing](screenshots/night.webp)

- The first page gives the lunar date, the double-hour and its quarter, the weather and
  the place, in classical Chinese and under historical names: 杭州 is 錢唐府
- The weather speaks in lines from the classics, such as Tao Yuanming's 雲無心以出岫 for a
  few clouds. You can write your own, of up to six characters
- Ten two-character shortcuts beside it, which you can change
- 目錄: fifteen volumes to begin with, from 小敘 (calls and chats) to 清客 (AI companions).
  Rename, move, add or remove them in the settings; a longer 目錄 runs on over more pages
- Apps it does not know hang on a yellow slip, 未編, until you file them
- No dock, no search, no recents, no notification dots, no ads, no tracking
- Follows the system's light and dark theme

## Finding your way

The columns run from top to bottom and from right to left, and so does the book.

| To | Do |
|---|---|
| Turn forward: almanac, 目錄, 卷一, 卷二 … | Swipe right |
| Go back | Swipe left, or Back |
| Return to the almanac | Home |
| Move an app (移卷), see its details (詳情) or uninstall it (刪除) | Hold it |
| File an unknown app | Tap the yellow slip, then hold the app |
| See the apps you never open (存目) | Hold the title 目錄 |
| Open the settings | Hold a red seal |
| Update place and weather | Tap the place |

## Install

You need Android 12 or later.

1. Get the APK from [Releases](https://github.com/kyrenaios/shixian/releases) and open it.
2. Do the same for its icons, [觀象](https://github.com/kyrenaios/guanxiang). Without them
   each app shows the first character of its name in a frame.
3. Open 時憲書 and tap **Home screen**. Allow location if you want weather and place.

The settings are in English, the book in Chinese.

**Export** and **Import** in the settings keep the categories, the place of each app, the
weather wording and the shortcuts in one JSON file, which you can edit or take to another
phone. It contains neither your Google key nor your location.

## Place and privacy

There is no account and no server of ours. Your position goes to
[Open-Meteo](https://open-meteo.com) for the weather, rounded to about 10 km, and to your phone's geocoder, which
is usually Google's, for the name of the place. Without location permission neither is asked.

Google's Geocoding API gives better names. If you have a key for it, enter it in the
settings: it is stored encrypted on the phone, and your position then goes to that API. To
restrict the key to this app, use the package name `io.kyrenaios.shixian` and the SHA-1 of
the release certificate:

```
F3:A8:19:E8:84:55:9B:B2:EF:48:CC:2F:4D:F3:9A:F1:C3:05:C8:04
```

## Build

You need JDK 17 and the Android SDK, platform 36.

```
./gradlew testDebugUnitTest assembleDebug
```

`tools/assets.py` rebuilds the trimmed fonts, the list of known apps and the narrow seal.

## Licences

The code is under the [MIT licence](LICENSE). The typefaces are not:

- [崇羲篆體](https://xiaoxue.iis.sinica.edu.tw/chongxi/), © 2022 Academia Sinica,
  [CC BY-ND 3.0 TW](https://creativecommons.org/licenses/by-nd/3.0/tw/) or later, unmodified
- [開放康熙字典體](https://github.com/fangquinlan/kangxi-1716), © The OFL Kangxi Project
  Authors, [SIL OFL 1.1](app/src/main/assets/kangxi-OFL.txt), trimmed
- [源流明體](https://github.com/ButTaiwan/genryu-font),
  [SIL OFL 1.1](app/src/main/assets/ming-OFL.txt), trimmed

Weather data by [Open-Meteo](https://open-meteo.com), CC BY 4.0.
