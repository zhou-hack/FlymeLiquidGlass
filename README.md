# FlymeLiquidGlass

为 Flyme 顶部悬浮通知和下拉通知中心设计的 Xposed 模块。普通通知默认收起为约 64 dp 的玻璃卡片，左侧显示头像和应用角标，右侧显示标题、正文与时间。没有头像时使用应用图标。

## 真机展示

以下两张图来自魅族 21 上的 0.7 版，使用同一条模拟聊天通知。

**收起** · 默认隐藏操作区，文字无阴影，右侧没有额外的展开箭头。

<img src="docs/images/compact.png" alt="收起的通知，左侧为鲸鱼头像和应用角标，右侧为消息和时间" width="540">

**下拉展开** · 保留玻璃背景和系统操作按钮。图中蓝色按钮来自测试应用。

<img src="docs/images/expanded.png" alt="展开后的玻璃通知，下方显示原生测试操作按钮" width="540">

顶部浮窗使用系统跨窗口模糊。通知中心只在面板上绘制半透明底色和边缘高光，避免把桌面图标模糊到卡片里。背景不添加蓝色，也没有实现光学折射。

## 测试范围

| 项目 | 实测情况 |
| --- | --- |
| 设备与系统 | 魅族 21 国行，Flyme 11.2.1.0A，Android 14（API 34） |
| 运行环境 | LSPosed，作用域仅为系统 UI |
| 0.7 真机验证 | 竖屏通知中心、模拟聊天消息、头像与应用角标、下拉展开、原生操作区显示 |
| 开发版验证 | 顶部悬浮通知、QQ 消息卡片、USB 系统通知、无头像时的应用图标 |
| 尚未验证 | 微信和 QQ 在最终版的完整交互、小窗实际启动、其他机型及 Flyme 版本 |

按通知类型适配，没有应用包名白名单。自定义通知如果缺少标准标题和正文，可能保留系统样式。横屏、锁屏、隐私隐藏、分组通知、媒体控制、来电、闹钟、进度条和正在输入的快捷回复等场景优先交给系统处理。

「小窗打开」默认收起。可以下拉通知查看系统提供的操作，是否支持小窗由 Flyme 和应用决定。

## 安装与启用

模块包名为 `xyz.her3.flymeliquid`。从旧包名迁移时，请先在 LSPosed 中停用旧模块，避免两个模块同时生效。

1. 按下方步骤构建并安装 `FlymeGlass.apk`。
2. 在 LSPosed 中启用「Flyme 通知玻璃」，仅勾选「系统 UI」(`com.android.systemui`)。
3. 重新启动 SystemUI 进程使模块生效。临时 root 环境请留意整机重启可能导致 root 失效。

模块依赖 Flyme 私有类和方法，其他版本可能出现通知显示异常或 SystemUI 反复重启。测试前请确认有可用的模块停用方式。需要恢复时，在 LSPosed 中停用模块后重新启动 SystemUI。无需修改系统分区。

## 本地构建

在 Windows PowerShell 中运行。需要 JDK 21、Android SDK Platform 37.0 和 Build Tools 36.0.0。将 `JAVA_HOME` 指向 JDK 根目录。SDK 默认路径是 `%LOCALAPPDATA%\Android\Sdk`，也可以设置 `ANDROID_HOME`。

```powershell
.\build.ps1
adb install -r .\FlymeGlass.apk
```

首次构建会下载并校验 Xposed API 82，在本地生成调试签名密钥。更新安装时需要沿用同一份 `debug.jks`。仓库不包含签名密钥、手机系统镜像或预编译 APK。

模块入口和绘制逻辑见 [Glass.java](src/Glass.java)。
