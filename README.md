# ThumbNav · 小白点

Android 16 平板上的屏幕内导航。双手握持 G9 时，可以从小白点发起返回、主屏幕、最近任务和快捷设置。菜单和手势可分别改绑到系统动作或设备上可启动的应用。

## 构建

需要 JDK 17 和 [Android SDK 命令行工具](https://developer.android.com/studio#command-line-tools-only)。本版使用 Temurin 17.0.21.1+2 和命令行工具 22.0。阅读并接受适用的 Android SDK 许可后，安装 `platforms;android-36`（修订版 2）和 `build-tools;36.0.0`。设置当前终端的 `JAVA_HOME` 和 `ANDROID_HOME` 指向各自的安装目录。

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。工程使用 [AGP 9.2.0](https://developer.android.com/build/releases/agp-9-2-0-release-notes)、Gradle 9.4.1、AGP 内置 Kotlin 2.2.10、同版本 Compose 编译器和稳定版 Compose BOM 2026.02.00。Wrapper 对发行包启用 SHA-256 校验。依赖从 Google Maven、Maven Central 和 Gradle Plugin Portal 解析。

应用运行依赖使用稳定版本。AGP 的构建进程会解析上游自带的 Jetifier 1.0.0-beta10。项目未启用 Jetifier 转换，APK 不包含该构建工具。

## 授权与使用

1. 打开「小白点」，点「打开无障碍设置」，找到「小白点」并手动启用服务。
2. 回到应用确认「显示小白点」已开启。左滑返回，上滑松手回桌面，上滑停稳 350 毫秒打开最近任务，下滑打开快捷设置。单击打开快捷菜单，原地按住 500 毫秒后可拖动换位置。
3. 在应用里点「请求添加快捷磁贴」，按系统提示确认。也可打开控制中心的编辑页面手动添加。磁贴控制悬浮球的显示和隐藏，保留无障碍授权及设置。

快捷设置使用 Android 系统动作 `GLOBAL_ACTION_QUICK_SETTINGS`。系统拒绝动作时会显示提示。控制中心的界面和实际入口取决于设备系统。

## 权限与隐私

- 无障碍服务通过系统授权显示悬浮窗并请求系统导航动作。服务未订阅无障碍事件，也未请求读取窗口内容。
- 震动权限用于触感反馈。关闭设置中的震动开关即可停用反馈。
- 应用列表限于 Android 公开的桌面启动入口。仅将用户绑定的包名和小白点设置保存到本机 DataStore。
- 应用离线运行，无网络权限、行为记录或数据上传。偏好排除在系统备份与设备迁移之外。

[开发与真机验收计划](docs/plan.md)
