# WavePlayer · 潮汐音乐

适用于 Android 8.0 及以上的中文播放器。首次打开可以播放内置的 32 秒试听曲《月落青屿》。

## 听音乐

- 点「本地音乐」，在系统文件选择器中打开歌曲。长按文件可多选，应用只申请所选文件的读取权限。
- 点「网络链接」，粘贴 HTTP 或 HTTPS 音频直链，支持 MP3、AAC、M3U8 等。音乐平台的歌曲分享页通常是网页，不能直接播放。优先使用 HTTPS。
- 导入 B 站公开多 P 视频时，在「网络链接」中粘贴完整视频地址、BV 号或指向视频的 b23.tv 短链接，也可以从系统分享菜单选「潮汐音乐」。核对曲目预览后点「导入并播放」。例如 `BV172sU6YEoH` 会按原顺序列出所有分 P。重复导入同一分 P 不会增加副本。
- 每个分 P 作为一首歌，单条长视频不会自动切歌。B 站条目只保存视频编号、分 P 标识和标题，播放时联网获取音轨。暂不支持离线下载、需要登录的内容或跨多个 BV 号的合集页。
- 点右上角「播放列表」切歌。点歌曲旁的「…」可以移出播放列表，原文件、收藏、歌单和播放历史保留。
- 中间按钮控制播放和暂停。左侧交叉箭头切换随机播放，右侧循环箭头切换列表循环、单曲循环和顺序播放。直播流能否拖动取决于音源。
- 本地文件、音频直链和可用的 B 站独立音轨支持后台播放与锁屏控制。独立音轨不可用时，应用会切换到对应分 P 的 B 站官方播放器。此模式会加载视频，消耗更多流量，切到后台后暂停。

## 音乐库

- 在首页点歌名左侧的爱心收藏或取消收藏，点右侧的加号把当前歌曲加入歌单。
- 在「音乐库 → 全部」按歌名、歌单名、来源或 BV 号搜索。这里汇总播放列表、收藏、歌单和历史中的歌曲，同一首只显示一次。各分页内的搜索只筛选当前列表。
- 在「歌单」页新建歌单。打开歌单后可添加歌曲、重命名或删除歌单。点歌曲旁的「…」可移出歌单，或把它添加到其他歌单。
- 点「播放全部」会把当前显示的歌曲按顺序排到播放列表最前面，其余歌曲保留在后面。点歌单内某首歌可以从这首开始播放。若希望严格按顺序播放，请关闭随机和单曲循环。
- 「历史」显示最近实际播放过的 100 首不同歌曲，重复播放会移到最前面。可以单条删除或确认后全部清空。
- 音乐库和完整音频链接仅保存在本机应用私有目录。移除本地歌曲的最后一处记录时，应用释放该文件的持久读取权限。

### 搜索 B 站公开视频

1. 打开「音乐库 → B 站」，输入歌手或歌名并点「搜索」。也可先搜索本地音乐，再切换到「B 站」沿用关键词。只有在 B 站页提交搜索时才联网发送关键词。
2. 根据标题、UP 主和时长选择视频，滚动到底部可以加载更多结果。视频分 P 默认全选，可取消全选后单独勾选。
3. 点「加入歌单」后选择已有歌单，或新建歌单并编辑名称。应用按原顺序加入勾选的曲目，跳过重复项，不会自动播放。点「导入并播放」则直接加入播放列表并开始播放。

搜索依赖 B 站公开接口，网络异常或接口限流时，可点「打开 B 站搜索」，复制视频链接后从首页「网络链接」导入。搜索结果是公开视频，分 P 以所选 BV 实际返回的列表为准。

## 开发与验证

使用 JDK 17、Android SDK Platform 35 和 Build Tools 34.0.0。在项目根目录的 `local.properties` 中配置 `sdk.dir`。当前机器使用项目根目录下的 `.tools/sdk`（已在 `.gitignore` 中忽略）。也可用 Android Studio 打开项目并配置 SDK。若默认 `java` 不是 17，可在运行 Gradle 前将 `JAVA_HOME` 指向 JDK 17。

在 PowerShell 中执行以下命令。首次构建和运行 Robolectric 测试需要联网下载依赖。

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest lintDebug
.\gradlew.bat installDebug
```

三条命令依次生成调试包、执行测试和静态检查、安装到已授权的 Android 设备。安装包位于 `app/build/outputs/apk/debug/app-debug.apk`。

本地单元测试使用模拟数据验证收藏、歌单、历史、搜索、分 P 选择、去重、播放顺序和本地文件授权，无需自备音乐。单独运行 `.\gradlew.bat testDebugUnitTest --tests cn.tide.player.PreviewTest` 可以在 `app/build/previews/` 生成首页、音乐库、歌单和 B 站搜索的界面预览。

联网真机测试请使用已解锁的专用测试设备，Gradle 在测试结束后可能卸载被测应用。

- `.\gradlew.bat connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=cn.tide.player.LibrarySearchTest"` 在 Android 10 及以上设备上搜索公开视频并打开分 P 预览，不播放、不导入。
- `.\gradlew.bat connectedDebugAndroidTest` 还会静音验证示例合集第 2 至第 4 个分 P 的播放进度与时长。

## 代码位置

`app/src/main/java/cn/tide/player/` 下的 `MainActivity` 负责首页和导入，`PlaybackService` 管理 Media3 播放器、媒体会话、播放列表和历史记录。`MusicLibrary` 保存收藏、歌单和历史，`LibraryDialog` 与 `PlaylistDialogs` 提供音乐库界面，`VideoSearch` 和 `Bilibili` 负责视频搜索与分 P 解析。布局与图标在 `app/src/main/res/`，试听曲在 `app/src/main/assets/`，测试在 `app/src/test/` 和 `app/src/androidTest/`。
