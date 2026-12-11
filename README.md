<img src="docs/images/icon.svg" width="80" alt="Silk Flow">

# Silk Flow

[下載最新版 APK · Download the latest APK](https://github.com/sntc06/android-flow-dynamic-desktop/releases/latest/download/SilkFlow-release.apk)

給 Android 13 以上裝置的動態漸層桌布。A live gradient wallpaper for Android 13 and later.

| 設定 · Settings | 系統預覽 · Wallpaper preview |
| --- | --- |
| <img src="docs/images/settings.png" width="250" alt="Silk Flow settings on Pixel 7"> | <img src="docs/images/preview.png" width="250" alt="Android live wallpaper preview on Pixel 7"> |

## 繁體中文

Silk Flow 的靈感來自 [Backgrounds Supply 的 Wrapped 背景產生器](https://backgrounds.supply/tools/spotify-wrapped-template)。你可以讓色帶像絲綢一樣流動，也可以選擇同心環或從角落暈開的漸層。

1. 開啟 Silk Flow，從 **Style** 選擇 10 種樣式之一，再從 **Palette** 搭配 17 組內建色盤。上方的靜態預覽會隨選擇更新。
2. 點選背景或五個漸層色中的任一色，在色相滑桿和選色面板調整顏色。對照原色與新色後按「套用」，即可儲存為自訂色盤。拖動「速度」滑桿可選擇 8 到 64 秒的循環長度，拉到最左邊則是靜止畫面，上方預覽會即時播放動畫。點「換個排列」會在同一個樣式內重新安排圖形的位置與紋理；點「好手氣」則會重新抽選樣式和全部六個顏色，取代目前的自訂色盤。
3. 點「預覽動態桌布」查看動畫，再透過 Android 的「設定桌布」套用。

色帶每 32 秒無縫循環一次，並朝圖形中心移動。動畫以桌布寬高各半的解析度繪製，再放大至全螢幕，幀率隨速度調整：8 到 16 秒循環約 24 fps，24 秒約 15 fps，32 秒以上為 12 fps，並對齊螢幕的 60、90 或 120 Hz 更新率；裝置過熱時幀率減半，桌布不可見時會暫停繪製。Silk Flow 會提供桌布顏色給 Android，支援桌布動態配色的系統可用它產生主題色。

## English

Inspired by the [Wrapped background generator](https://backgrounds.supply/tools/spotify-wrapped-template), Silk Flow lets you pair flowing ribbons, rings and other animated shapes with your own colors.

1. Open Silk Flow and pair any of the **10 styles** with one of **17 palettes**. The still preview updates as you choose.
2. Tap the background or any of the five gradient colors. Choose a hue, drag across the panel to adjust saturation and brightness, then compare the original and new swatches before applying. Drag **Speed** to pick a loop length from 8 to 64 seconds, or all the way left for a still image; the preview above plays the animation. **Shuffle** rearranges the shapes within the current style, and **I'm Feeling Lucky** picks a random style and six new colors, replacing the current custom palette.
3. Open the wallpaper preview to see the animation. Tap the system's **Set wallpaper** button to apply it.

The bands flow toward each shape's core and loop seamlessly every 32 seconds. The animation renders at half the wallpaper width and height, scales to fill the screen, runs at a frame rate that follows the speed, about 24 fps for 8-16 second loops, 15 fps for 24 seconds and 12 fps for 32 seconds or longer, fitted to the 60, 90 or 120 Hz display; it halves while the device is thermally throttled, and pauses rendering when hidden. Silk Flow reports its wallpaper colors to Android so compatible devices can use them for dynamic system theming.

## Build · 建置

Use JDK 17 or later and Android SDK Platform 36. The Gradle wrapper pins the Gradle version that CI uses. Run this command from the repository root to build a debug APK:

```sh
./gradlew assembleDebug
```

APK output: `build/outputs/apk/debug/SilkFlow-debug.apk`. License: [MIT](LICENSE).
