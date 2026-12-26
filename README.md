# FlymeLiquidGlass

让 Flyme 的通知卡片和音量面板透出背景色，沿圆角留一圈随手机倾斜而移动的高光。

**实测环境**　魅族 21 国行 · Flyme 11.2.1.0A · Android 14<br>
**运行要求**　支持 [libxposed API 102](https://github.com/libxposed/api) 的 LSPosed · 作用域仅需系统 UI

> **想体验新版音量条，请从 main 分支构建。** 已发布的 1.2 APK 包含通知动态高光，尚未包含音量面板。当前源码的版本名仍为 1.2。

[音量面板](#音量面板) · [玻璃通知](#玻璃通知) · [安装与升级](#安装与升级) · [强制深色](#强制深色) · [兼容性与排查](#兼容性与排查) · [本地构建](#本地构建)

## 音量面板

| 单按收窄 · 连按回弹 | 展开多路音量 |
| :---: | :---: |
| ![音量胶囊从右侧滑入，收成细条后随按键弹动](docs/videos/volume-keys.gif) | ![点开右侧细条，展开三路半透明音量滑块](docs/videos/volume-panel.gif) |
| [看原速 MP4](docs/videos/volume-keys.mp4) | [看原速 MP4](docs/videos/volume-panel.mp4) |

两段演示分别截自魅族 21 开发版真机录屏，只保留音量面板所在的屏幕区域。

竖屏时按一下实体音量键。宽胶囊从屏幕右侧滑入，逐渐长到完整尺寸，停顿片刻再收成细条。面板比 Flyme 原来的位置低 24 dp，单条和展开面板都保留系统的背景模糊。

| 操作 | 屏幕上的变化 |
| --- | --- |
| 单按后松手 | 约半秒后开始收窄，通常在一秒内变成细条 |
| 连续按音量键 | 细条向屏幕内侧弹动，白色填充跟随音量升降 |
| 到顶或静音后继续按 | 音量条沿调节方向拉伸、变细，松手后回弹 |
| 用手指拖动 | 拖动时保持宽条，松手后重新收窄 |
| 点宽条底部的展开箭头 | 打开多路音量面板，分别调节各路音量 |

音量调节、静音和面板展开仍由 Flyme 处理。当前分支修复了解锁后音量条偶尔停在宽条的问题。横屏沿用系统面板。

## 玻璃通知

| 顶部浮窗与自动收回 | 手动上滑与通知中心 |
| :---: | :---: |
| ![通知从顶部滑入并自动收回](docs/videos/auto-dismiss.gif) | ![上滑收起浮窗后在通知中心查看消息](docs/videos/swipe-up.gif) |
| [查看 MP4](docs/videos/auto-dismiss.mp4) | [查看 MP4](docs/videos/swipe-up.mp4) |

以上是魅族 21 上的 0.13 版模拟消息演示，展示通知动效。左侧缩短了停留时间，右侧在上滑后切到通知中心。新版的动态高光和音量面板未出现在这两段录屏中。

普通通知收起时约 64 dp 高。左侧优先显示头像和应用角标，缺少头像时显示应用图标。顶部浮窗使用系统跨窗口模糊，通知中心则在面板上叠加半透明底色。

- **上滑浮窗**　卡片跟手缩小、模糊并淡出，消息仍可在通知中心查看。
- **下拉展开**　显示应用提供的系统操作区。小窗入口是否可用取决于 Flyme 和应用。
- **左滑通知**　短滑松手回弹，滑过系统阈值后清除可删除的通知。当前分支修复了卡片移出后左侧边缘残留的问题。
- **锁屏查看**　只读取系统正在显示的图标、标题和首行正文，保留系统对消息内容的隐藏设置。

<details>
<summary>查看通知收起和展开的真机截图</summary>

魅族 21，0.7 版模拟消息。蓝色操作按钮来自测试应用。

<img src="docs/images/compact.png" alt="收起的通知显示头像和应用角标" width="540">
<img src="docs/images/expanded.png" alt="展开后的通知显示系统操作区" width="540">

</details>

### 高光如何随手机移动

轻轻转动手机，卡片和音量条边缘的亮点会沿圆角移动，文字和图标保持原位。当前分支降低了白边亮度和线宽，单条音量顶部也去掉了额外的白色渐变。

所有可见组件共用一个重力传感器监听。屏幕关闭或组件全部消失时停止监听。设备缺少重力传感器或着色器初始化失败时，保留静态描边。

## 安装与升级

模块依赖 Flyme 私有接口。其他机型或系统版本可能出现 SystemUI 反复重启，安装前请确认能进入 LSPosed 停用模块。

1. 确认 LSPosed 支持 API 102。仅支持旧接口时可参考 [1.0 源码](https://github.com/zhou-hack/FlymeLiquidGlass/tree/a33fce8)。
2. 按[本地构建](#本地构建)生成并安装 APK。若装过其他包名的旧模块，先停用旧模块。
3. 在 LSPosed 启用 **Flyme Liquid**，勾选 **系统 UI**（`com.android.systemui`）。
4. 重启 SystemUI 进程。使用临时 root 时，整机重启可能导致 root 失效。
5. 解锁进入桌面，竖屏按一下音量键并等待一秒。再用已允许悬浮通知的应用接收一条消息，检查浮窗和通知中心。

**覆盖安装需要签名一致。** 项目的 1.1 和 1.2 发布包使用同一签名。本地调试包通常使用另一套签名，即使版本名相同也无法直接覆盖发布包。

遇到 `INSTALL_FAILED_UPDATE_INCOMPATIBLE` 时，先核对签名。确需换签时，先恢复下节的强制深色设置，再停用模块、卸载旧包并重新安装。卸载会清除本地记录，重装后请重新检查作用域和权限。

## 强制深色

**只使用通知和音量效果，无需额外授权。** 如果应用已有深色主题，Flyme 又对图标或背景二次改色，可以在桌面的 **Flyme Liquid** 中关闭「允许 Flyme 强制深色」。系统主题和应用自身的主题设置仍然有效。

首次打开不会修改名单。使用这个可选开关前，通过 ADB 授权。

```powershell
adb shell pm grant xyz.her3.flymeliquid android.permission.WRITE_SECURE_SETTINGS
```

该权限允许写入多项系统设置。模块通过 `QUERY_ALL_PACKAGES` 在本机读取应用包名，只修改 Flyme 的 `flyme_night_mode_black_list`。

- 颜色尚未刷新时，保存工作并完全退出受影响的应用，再重新打开。
- 新安装的应用仍被改色时，点「重新应用到全部应用」。
- 重新开启「允许 Flyme 强制深色」可移除模块新增的条目，保留原有例外。

> **卸载、清除数据或撤销权限前，请先恢复原设置。** 单独在 LSPosed 停用模块不会还原系统名单。

恢复后可撤销授权。

```powershell
adb shell pm revoke xyz.her3.flymeliquid android.permission.WRITE_SECURE_SETTINGS
```

## 兼容性与排查

目前的真机验证限于上文列出的魅族 21。当前源码使用调试签名测试，已在解锁桌面复测音量条收窄、重复按键与回弹，也检查过锁屏音量面板、展开操作和左滑通知后的边缘残留。

| 现象 | 优先检查 |
| --- | --- |
| 有玻璃通知，音量条仍是原版 | 确认安装的是包含音量功能的源码构建，切回竖屏并重启 SystemUI |
| 个别应用没有顶部浮窗 | 检查 Flyme 通知管理中的悬浮通知权限 |
| 部分通知保留系统样式 | 横屏、分组、媒体控件保留系统布局。来电、闹钟、进度条、快捷回复和自定义通知也可能沿用原样 |
| SystemUI 异常 | 在 LSPosed 停用模块，重启 SystemUI |

其他机型和 Flyme 版本、所有应用的快捷回复与小窗启动、连续通知替换等场景尚未完整验证。反馈问题时请附机型、系统版本、安装包来源，以及锁屏或解锁状态下的复现步骤。

## 本地构建

准备 Windows PowerShell、JDK 21、Android SDK Platform 37.0 和 Build Tools 36.0.0。将 `JAVA_HOME` 指向 JDK 根目录。SDK 默认位于 `%LOCALAPPDATA%\Android\Sdk`，可用 `ANDROID_HOME` 覆盖。

在仓库根目录执行以下命令。首次构建会下载并校验 libxposed API 102.0.0，运行时由框架提供该依赖。

```powershell
.\build.ps1
adb install -r .\FlymeGlass.apk
```

请保留调试密钥 `debug.jks`，后续覆盖安装需要相同签名。构建发布包时，先设置 `FLG_KEYSTORE` 和 `FLG_STORE_PASS`，再运行 `.\build.ps1 -Release`。输出文件名取自清单中的版本名。仓库不包含签名密钥。

### 源码导航

| 文件 | 用途 |
| --- | --- |
| [Glass.java](src/Glass.java) | SystemUI 模块入口、通知绘制与手势 |
| [Volume.java](src/Volume.java) | 音量条入场、收窄、按键回弹和多路面板 |
| [TiltLight.java](src/TiltLight.java) | 倾角采样、边缘高光与传感器管理 |
| [FlymeAccess.java](src/FlymeAccess.java) | Flyme 私有方法与字段访问 |
| [MainActivity.java](src/MainActivity.java) | 强制深色开关与恢复记录 |
| [通知动画预览](preview/index.html) | 下载后在浏览器中查看 |
