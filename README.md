# FlymeLiquidGlass

**1.2** · 为 Flyme 的竖屏通知加入随手机倾角移动的玻璃高光。

轻轻转动手机，浮窗、通知中心和锁屏卡片上的高光会沿圆角移动。多张卡片共享同一个光照方向，头像和文字保持不动。

**实测设备**　魅族 21 国行 · Flyme 11.2.1.0A · Android 14<br>
**框架要求**　支持 [libxposed API 102](https://github.com/libxposed/api) 的 LSPosed · 仅作用于系统 UI

[安装与升级](#安装与升级) · [强制深色开关](#强制深色开关) · [测试范围](#测试范围) · [本地构建](#本地构建)

## 真机演示

| 顶部浮窗 | 上滑收回与通知中心 |
| :---: | :---: |
| ![通知从顶部下落展开，轻微回弹后自动收回](docs/videos/auto-dismiss.gif) | ![上滑收起浮窗，通知中心仍显示完整玻璃卡片](docs/videos/swipe-up.gif) |
| [查看弹出与自动收回视频](docs/videos/auto-dismiss.mp4) | [查看上滑与通知中心视频](docs/videos/swipe-up.mp4) |

以上是魅族 21 上的 0.13 版模拟消息录屏，展示入场和收回动画，未包含 1.2 的动态高光。左侧缩短了停留时间，右侧上滑后直接切到通知中心。

### 1.2 的动态高光

- **随倾角变化**　重力传感器提供方向，模块平滑处理细微抖动，再用着色器计算外环各处的亮度。手机静止时，高光也会停下。
- **按需监听**　所有可见卡片共用一个传感器监听。屏幕关闭或没有可见卡片时停止监听。设备缺少重力传感器或着色器初始化失败时，保留静态外环。
- **背景与文字**　顶部浮窗使用系统跨窗口模糊。通知中心在面板上叠加半透明底色和高光，避免把桌面图标带进卡片。没有额外的蓝色滤镜、文字阴影或光学折射。

### 通知怎么操作

普通通知默认收起到约 64 dp。左侧优先显示头像和应用角标，缺少可用头像时显示应用图标。右侧显示标题、正文和时间。

| 操作 | 效果 |
| --- | --- |
| 上滑浮窗 | 卡片跟手缩小、模糊并淡出，原消息仍可在通知中心查看 |
| 下拉展开 | 显示系统提供的操作区。「小窗打开」默认收起，能否使用取决于 Flyme 和应用 |
| 在通知中心左滑 | 短滑松手后回弹，滑过系统阈值可清除允许删除的通知 |
| 在锁屏查看 | 仅使用系统当前显示的图标、标题和首行正文，不补全系统隐藏的消息 |

<details>
<summary>查看同一条通知的收起和展开截图</summary>

魅族 21，0.7 版模拟消息。展开后的蓝色操作按钮来自测试应用。

<img src="docs/images/compact.png" alt="收起的通知，左侧是鲸鱼头像和应用角标" width="540">

<img src="docs/images/expanded.png" alt="下拉展开后显示系统操作区" width="540">

</details>

## 安装与升级

**请先确认框架支持 API 102。** 从 1.1 起，模块使用现代 Xposed 接口。仅支持旧接口的设备可使用 [1.0 源码](https://github.com/zhou-hack/FlymeLiquidGlass/tree/a33fce8)。

模块依赖 Flyme 私有接口。其他系统版本可能出现通知异常或 SystemUI 反复重启。安装前请确认能进入 LSPosed 停用模块。整个过程无需修改系统分区。

1. 安装已取得的 1.2 APK，或按[本地构建](#本地构建)生成安装包。
2. 在 LSPosed 中启用 **Flyme Liquid**，确认作用域为 **系统 UI**（`com.android.systemui`）。若安装过其他包名的旧版，请先停用旧模块。
3. 重启 SystemUI 进程。使用临时 root 时，整机重启可能导致 root 失效。
4. 解锁后让一个已允许悬浮通知的应用收到消息。下拉通知中心并轻轻倾斜手机，观察卡片圆角的亮暗变化。

**升级时请区分签名。** 本项目的 1.1 和 1.2 Release 使用同一签名，可直接覆盖安装。自行构建的调试包通常使用不同签名，即使包名相同也无法直接覆盖。

```powershell
adb install -r .\FlymeLiquidGlass-1.2-release.apk
```

如果出现 `INSTALL_FAILED_UPDATE_INCOMPATIBLE`，先确认安装包来源和签名。需要换签时，先按下节恢复强制深色设置，再停用模块、卸载旧包并安装新包。卸载会清除模块的本地数据，重新安装后需检查作用域和权限。

## 强制深色开关

**仅使用玻璃通知可以跳过本节。** 如果应用已有深色主题，跟随系统后图标或背景又被 Flyme 改色，可以在桌面应用 **Flyme Liquid** 中关闭「允许 Flyme 强制深色」。系统主题和应用自带的主题设置仍然有效。

首次打开不会改动名单。要使用总开关，先通过 ADB 授权。

```powershell
adb shell pm grant xyz.her3.flymeliquid android.permission.WRITE_SECURE_SETTINGS
```

该权限允许写入多项系统设置。本模块只写入 Flyme 的 `flyme_night_mode_black_list`，并通过 `QUERY_ALL_PACKAGES` 在本机读取系统应用和第三方应用的包名。

- **颜色没有刷新**　保存工作后，完全退出受影响的应用并重新打开。
- **新应用仍被改色**　在 Flyme Liquid 中点「重新应用到全部应用」。
- **恢复原设置**　重新开启「允许 Flyme 强制深色」。模块会移除自己新增的条目，保留之前已有的例外。

> **卸载、清除数据或撤销权限前，请先恢复原设置。** 只在 LSPosed 中停用通知模块不会还原系统名单。

恢复后可撤销授权。

```powershell
adb shell pm revoke xyz.her3.flymeliquid android.permission.WRITE_SECURE_SETTINGS
```

## 测试范围

以下结果来自魅族 21 国行、Flyme 11.2.1.0A、Android 14。1.2 的手机测试使用调试签名，正式签名 APK 已通过构建、签名和模块入口检查。

| 版本 | 真机验证 |
| --- | --- |
| 1.2 | 锁屏高光响应倾角变化。收起通知中心或浮窗自动消失后，重力传感器停止监听 |
| 1.1 | API 102 加载、模拟消息弹出、背景模糊、手动及自动收回后通知中心的玻璃背景 |
| 早期版本 | 通知展开、左滑回弹和删除、锁屏卡片、QQ 和 USB 通知、强制深色开关与 LSPosed 管理器配色 |

适配按通知类型判断，没有应用白名单。横屏、分组通知和媒体控件保留系统布局。解锁后，来电、闹钟、进度条和正在输入的快捷回复优先使用系统样式。缺少标准标题或正文的自定义通知也可能保留原样。

尚未完整验证其他机型和 Flyme 版本、连续通知替换、锁屏左滑、微信和 QQ 的全部交互、小窗实际启动及系统选择菜单配色。

如果 SystemUI 异常，请在 LSPosed 中停用模块并重启 SystemUI。若只有某个应用没有顶部浮窗，请先检查该应用在 Flyme 通知管理中的悬浮通知权限。

## 本地构建

在 Windows PowerShell 中运行。准备 JDK 21、Android SDK Platform 37.0 和 Build Tools 36.0.0。将 `JAVA_HOME` 指向 JDK 根目录。SDK 默认位于 `%LOCALAPPDATA%\Android\Sdk`，可用 `ANDROID_HOME` 覆盖。

首次构建会下载并校验 libxposed API 102.0.0。该依赖只用于编译，由运行时框架提供。

| 构建类型 | 命令 | 输出 |
| --- | --- | --- |
| 调试 | `.\build.ps1` | `FlymeGlass.apk` |
| 发布 | `.\build.ps1 -Release` | `FlymeLiquidGlass-1.2-release.apk` |

调试构建会在项目根目录生成 `debug.jks`。请保留该文件以便覆盖安装。发布构建需提前设置 `FLG_KEYSTORE` 和 `FLG_STORE_PASS` 环境变量，分别指定自己的密钥库路径和密码。仓库不包含签名密钥。

### 源码导航

- [Glass.java](src/Glass.java) — SystemUI 模块入口、通知绘制和动画
- [TiltLight.java](src/TiltLight.java) — 倾角采样、动态外环和监听生命周期
- [FlymeAccess.java](src/FlymeAccess.java) — Flyme 私有方法和字段访问
- [MainActivity.java](src/MainActivity.java) — 强制深色开关和恢复记录
- [入场动画预览](preview/index.html) — 下载后在浏览器打开
