# WavePlayer · 潮汐音乐

适用于 Android 8.0 及以上的中文播放器。首次打开可以播放内置的 32 秒试听曲《月落青屿》。

## 听音乐

- 点「本地音乐」，在系统文件选择器中打开歌曲。长按文件可多选，应用只申请所选文件的读取权限。
- 点「网络链接」，粘贴 HTTP 或 HTTPS 音频直链，支持 MP3、AAC、M3U8 等。音乐平台的歌曲分享页通常是网页，不能直接播放。优先使用 HTTPS。
- 导入 B 站公开多 P 视频时，在「网络链接」中粘贴完整视频地址、BV 号或指向视频的 b23.tv 短链接，也可以从系统分享菜单选「潮汐音乐」。核对曲目预览后点「导入并播放」。例如 `BV172sU6YEoH` 会按原顺序列出所有分 P。重复导入同一分 P 不会增加副本。
- 每个分 P 作为一首歌，单条长视频不会自动切歌。B 站条目只保存视频编号、分 P 标识和标题，播放时联网获取音轨。暂不支持离线下载、需要登录的内容或跨多个 BV 号的合集页。
- 点右上角「播放列表」切歌。点歌曲旁的叉号可移除条目，原文件保留。列表和完整链接保存在应用私有目录。
- 中间按钮控制播放和暂停。左侧交叉箭头切换随机播放，右侧循环箭头切换列表循环、单曲循环和顺序播放。直播流能否拖动取决于音源。
- 本地文件、音频直链和可用的 B 站独立音轨支持后台播放与锁屏控制。独立音轨不可用时，应用会切换到对应分 P 的 B 站官方播放器。此模式会加载视频，消耗更多流量，切到后台后暂停。

## 开发与验证

使用 JDK 17、Android SDK Platform 35 和 Build Tools 34.0.0。在项目根目录的 `local.properties` 中配置 `sdk.dir`。当前机器使用项目根目录下的 `.tools/sdk`（已在 `.gitignore` 中忽略）。也可用 Android Studio 打开项目并配置 SDK。若默认 `java` 不是 17，可在运行 Gradle 前将 `JAVA_HOME` 指向 JDK 17。

在 PowerShell 中执行以下命令。首次构建和运行 Robolectric 测试需要联网下载依赖。

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest lintDebug
.\gradlew.bat installDebug
```

三条命令依次生成调试包、执行测试和静态检查、安装到已授权的 Android 设备。安装包位于 `app/build/outputs/apk/debug/app-debug.apk`。

在已解锁且联网的测试设备上运行 `.\gradlew.bat connectedDebugAndroidTest`，可静音验证示例合集第 2 至第 4 个分 P 的播放进度与时长。使用专用测试设备，因为 Gradle 在测试结束后可能卸载被测应用。

## 代码位置

`app/src/main/java/cn/tide/player/` 下的 `MainActivity` 负责界面和导入，`PlaybackService` 管理 Media3 播放器、媒体会话和列表恢复，`Track` 处理曲目信息，`Seascape` 绘制封面。布局与图标在 `app/src/main/res/`，试听曲在 `app/src/main/assets/`，测试在 `app/src/test/`。
