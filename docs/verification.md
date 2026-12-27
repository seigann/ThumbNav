# Verification · 验证清单

[English overview](../README.md) · [中文说明](../README.zh-CN.md)

## Release checks · 构建校验

Use JDK 17 and Android SDK 36 with Build Tools 36.0.0. Run these commands from the repository root.

在仓库根目录使用 JDK 17、Android SDK 36 与 Build Tools 36.0.0 运行以下命令。

```sh
./gradlew :app:testDebugUnitTest :app:lintRelease :app:assembleRelease
./gradlew :app:dependencies --configuration releaseRuntimeClasspath
```

For the signed v0.2.1 APK, download both release assets into the same directory. On macOS, run the following commands. On Linux, `sha256sum -c SHA256SUMS` also works.

将发布页的正式 APK 和校验文件放进同一目录。在 macOS 上运行以下命令。Linux 也可以使用 `sha256sum -c SHA256SUMS`。

```sh
shasum -a 256 -c SHA256SUMS
"$ANDROID_HOME/build-tools/36.0.0/apksigner" verify --verbose --print-certs ThumbNav-0.2.1-release.apk
```

| v0.2.1 | Expected value · 预期值 |
| --- | --- |
| Application ID · 应用包名 | `dev.thumbnav.app` |
| Version code · 构建号 | `9` |
| Minimum Android API · 最低 API | `36` |
| APK SHA-256 | `d8cd097713ec18d61309a7d56463eaa61718e56ed14e282f5b330be28f258e45` |
| Signer certificate SHA-256 · 签名证书摘要 | `e1820394d47490652e4c42156cde53b194f18467b75b34768105cc0d5495dec0` |

## Device checklist · 真机验证

These are manual checks. Results for launcher actions can differ by device.

以下项目需手动验证。桌面和快捷设置的表现可能因机型而异。

| Try this · 操作 | Expected behavior · 预期表现 |
| --- | --- |
| Tap, then double-tap in a separate attempt. 单击后关闭菜单，再单独双击。 | One menu for a tap. Recents for a double-tap, with no menu flash. 单击展开菜单，双击进入最近任务，不闪出菜单。 |
| Swipe up, wait, then slide back to the starting point. 上滑停住，再退回起点。 | Nothing opens on hold or release. 停留和松手都不触发动作。 |
| Swipe down in another app. 在另一个应用中下滑小白点。 | Lenovo's native search on the Y700. Tap the field to type. Y700 打开原生应用搜索，点输入框后可输入。 |
| Long-press, drag vertically, release and tap the new spot. 长按后沿同一侧纵向拖动，在新位置轻点。 | The menu opens at the new position, with no navigation during the drag. 新位置可点开菜单，移位期间不导航。 |
| Pin in landscape, unpin in portrait and rotate twice. 横屏固定，竖屏收纳，来回旋转。 | Each orientation restores its position and pin state. 横竖屏分别恢复位置和固定状态。 |
| Swipe from the tucked button after 2.4 seconds. 闲置 2.4 秒后从收纳位置直接滑动。 | The first swipe works. 首次滑动即可执行动作。 |
| Lock with the menu open and unlock again. 展开菜单后锁屏，再解锁。 | No touch actions on the lock screen. The button accepts new gestures after unlock. 锁屏时不响应触摸，解锁后恢复。 |
| Toggle the Quick Settings tile. 切换控制中心磁贴。 | The button hides and returns without changing its bindings. 显示和隐藏不影响已有绑定。 |
