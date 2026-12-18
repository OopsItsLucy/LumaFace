![LumaFace · PICO 4 Pro 与 VRCFaceTracking](docs/images/lumaface.svg)

[English](README.md) · [Deutsch](README.de.md) · **简体中文** &nbsp; / &nbsp; **[下载 v1.0.1](https://github.com/OopsItsLucy/LumaFace/releases/tag/v1.0.1)** · [测试报告](docs/TESTS.md) · [构建指南](docs/BUILD.md)

# 适用于 PICO 4 Pro 的 LumaFace

试试只鼓起左脸颊，再换到右边，或者把舌头伸向右上方。LumaFace 在头显上分析嘴部红外图像，把眼动、面部、舌头和左右脸颊的追踪数值直接发给 VRCFaceTracking。电脑端保留平时使用的 PCVR 串流软件和 VRCFT 即可，无需启动 PC Studio 或额外的训练工具。

**已经在用测试版 2？** 无需重复安装。首个正式发行版沿用完全相同的三个文件。头显上的 APK 和 Magisk 模块仍显示 `1.0.1-test.1`，Windows 接收模块为 `0.6.6`。

## v1.0.1 · 让舌尖上抬更平滑

电脑端接收模块 **0.6.6** 让舌尖更平滑地上抬，并根据伸舌幅度调节弯曲角度，减少嘴唇遮挡。相机模型仍在 PICO 上运行。VRCFT 只处理追踪数值，可关闭新功能。目前已完成模拟测试，仍需在 VRChat 中实际验证。[调整响应](packaging/RECEIVER.md)。

**[↓ Windows 接收模块 · 0.6.6](https://github.com/OopsItsLucy/LumaFace/releases/download/v1.0.1/LumaFace-VRCFT-0.6.6.zip)**

## 从 Beta 1 或测试版 1 升级

请保留头显上能正常工作的 APK 和 Magisk 模块。**修复伸舌问题只需更新 Windows 端的 ZIP。** 首个 Beta 1 和测试版 1 的配套头显文件均可使用。

1. 备份接收模块设置。在 VRCFaceTracking 中直接导入 **[LumaFace-VRCFT-0.6.6.zip](https://github.com/OopsItsLucy/LumaFace/releases/download/v1.0.1/LumaFace-VRCFT-0.6.6.zip)**，无需解压。从系统托盘彻底退出 VRCFT，再重新启动，确认模块显示为 **LumaFace · Unified PICO 0.6.6**。
2. 选择**快速配置**。在新版 APK 的设置中关闭**使用 PICO 原生伸舌幅度**，以便同时发送两组测量值。Beta 1 已默认发送两组数据。无须重新校准。使用无线网络时请关闭**仅限 USB**。
3. 在镜子前先水平移动舌头，然后慢慢斜向上移动。换一侧再试，然后斜向下收回。留意嘴唇附近是否出现断层或舌尖意外上翘。最后正常说几句话。

[旧版接收模块 0.6.5](https://github.com/OopsItsLucy/LumaFace/releases/download/v1.0.1-test.1/LumaFace-VRCFT-0.6.5.zip)

**首次安装？** 下表列出了三个安装文件。请配对使用同一次签名构建的 APK 和 Magisk ZIP。Magisk 压缩包内的说明早于本次 Windows 模块更新，电脑端请按本指南使用 **0.6.6**。

**安装前请注意** · PicoET 基于固件 5.13.7。在一台系统显示 5.13.8 的 PICO 4 Pro 上，两项系统库校验均通过。其他版本仍须单独验证。一次重启时出现黑屏，使用电源键重新启动后恢复，随后单独重启了追踪服务。黑屏原因尚未确定。请先备份原版 Magisk ZIP 并检查固件。[测试报告](docs/TESTS.md)

![中文主界面，包括固件检查、模型选择和实时预览](docs/images/home-zh.png)

## 准备文件

需要已取得 Root 权限并安装 Magisk 的 **PICO 4 Pro**、装有 **VRCFaceTracking 5.4.5 或 6** 的 Windows 电脑，以及支持相应表情通道的虚拟形象。

| 测试版文件 | 用途 |
| --- | --- |
| [`LumaFace-1.0.1-test.1.apk`](https://github.com/OopsItsLucy/LumaFace/releases/download/v1.0.1/LumaFace-1.0.1-test.1.apk) | 在 PICO 上安装，先检查固件。 |
| [`LumaFace-Magisk-1.0.1-test.1.zip`](https://github.com/OopsItsLucy/LumaFace/releases/download/v1.0.1/LumaFace-Magisk-1.0.1-test.1.zip) | 覆盖更新 PicoET-Enhance。仅向与本安装包匹配的 APK 提供本地相机帧。 |
| [`LumaFace-VRCFT-0.6.6.zip`](https://github.com/OopsItsLucy/LumaFace/releases/download/v1.0.1/LumaFace-VRCFT-0.6.6.zip) | 在电脑端用 VRCFaceTracking 直接导入 ZIP。 |
| [`SHA256SUMS-1.0.1-PC-0.6.6.txt`](https://github.com/OopsItsLucy/LumaFace/releases/download/v1.0.1/SHA256SUMS-1.0.1-PC-0.6.6.txt) | 用于核对以上三个文件。 |

## 安装步骤

### 1 · 先备份并检查固件

保留当前能正常使用的 Magisk ZIP 和 VRCFT 配置，以便恢复。先在 PicoET 中关闭局域网相机广播，再停止旧版 PicoFacialBridge、PC Studio 及其他追踪客户端。

在头显上安装 APK，打开 **检查固件**。如需切换语言，进入 **Settings → Language → 简体中文**。应用会在本地读取两个系统库，无需为 APK 授予 Root 权限。

| 检查结果 | 后续操作 |
| --- | --- |
| **PICO 文件匹配** | 两个系统库与支持的版本一致。仅在头显上安装时才需要进行下一步。 |
| **固件不匹配** | 停止安装，保留原来的 Magisk 模块。 |
| **无法验证** | 应用无法读取部分文件。Magisk 安装程序会以 Root 权限重新校验两个库。仅在校验成功后继续，切勿跳过检查。 |

### 2 · 配置本地相机

在 **Magisk → 模块 → 从本地安装** 中选择配套的 Magisk ZIP。模块 ID 同为 `picoet-enhance`，因此会替换原来的模块。校验失败时请停止。安装成功后重启，系统启动完成后等待约 20 秒再运行追踪程序。

保持局域网相机广播关闭。应用列表里可能仍会显示 PicoET 设置面板，它仅用于调整参数。日常使用只需启动 LumaFace。如以前修改过设置，请确认眼部和嘴部表情推理均已开启，并选择 **Full rate · 90 / 90 Hz**。应用更改前请停止追踪。

### 3 · 连接 VRCFaceTracking

1. 禁用其他 PICO 接收模块，包括原版 UnifiedPicoModule。保持 PC Studio 关闭。
2. 打开 **Module Registry → Install Module from .zip**，直接导入 VRCFT ZIP，无需解压。将眼动和面部追踪都分配给 **LumaFace · Unified PICO**，完全退出后重新启动 VRCFT。
3. 让电脑和头显连接到同一可信局域网。必要时在 Windows 专用网络防火墙中允许 VRCFT 使用 UDP 9030。请勿在路由器上向公网开放端口。
4. 在 PICO 系统中启用眼动和面部追踪。打开 LumaFace，点击 **启动追踪**，允许两项权限。使用 Wi-Fi 或 Virtual Desktop 时，请关闭 **仅限 USB**。连接成功后可以让应用在后台运行。

## 选择模式

| 模式 | 使用场景 |
| --- | --- |
| **标准** | 接受 [DINOv3 许可协议](PicoFacialBridge/bridge/src/main/assets/LICENSE-DINOV3.md) 后使用 Wolala 的预训练模型，无需校准。CPU 负载会影响扩展表情的更新频率。 |
| **快速配置** | 追求更高刷新率时，在头显上完成一次个人校准。在许可弹窗中选择 **仅用 PICO** 也可以创建快速配置。 |
| **仅使用 PICO 原生数据** | 暂停相机扩展，用于检查眼动、下颌和面部基础数据。 |

## 校准个人表情

选择 **创建快速配置 → 开始校准**。按玩游戏时的方式戴好头显，左右方向均以**佩戴者视角**为准。在紫色倒计时期间准备好表情，出现绿色的 **保持动作** 时维持姿势。无需重试时，全部 17 个动作约需 48 秒。

1. 依次放松、张嘴、微笑和噘嘴，帮助模型区分说话、微笑与伸舌。
2. 只鼓左脸颊，只鼓右脸颊，然后两侧同时鼓起。尽量让下颌保持居中。
3. 先向前伸舌，再分别伸向左、右、上、下。
4. 建议继续完成四个斜向动作。这四项及卷舌均可跳过。若两种动作过于相似，请更明显地重复应用标出的动作。

| 只鼓左脸颊 | 舌头伸向右上方 |
| --- | --- |
| ![左侧脸颊校准目标](docs/images/calibration-cheek.png) | ![斜向伸舌校准目标](docs/images/calibration-tongue.png) |

*以上为英语校准界面的目标示例。截图来自使用合成测试帧的 Android 模拟器，画面中的相机频率代表测试输入。*

## 检查追踪效果

**一台 PICO 4 Pro 的 USB 测试** · 快速配置在 140 秒内平均每秒产生 88.3 组本地口部识别结果，标准模式在 60 秒内平均为 9.6 组。快速配置有一个两秒区间降至每秒 12.5 组。[测试条件与局限](docs/TESTS.md)

两侧的条形图表示脸颊，圆点表示舌尖方向。先看头显预览，再检查 VRCFT，最后看虚拟形象。如方向相反，可在设置中分别翻转左右脸颊、舌头水平轴和垂直轴。

| 指示项 | 统计内容 |
| --- | --- |
| 眼睛 | PICO 提供的有效新眼动样本。 |
| 嘴部 | PICO 原生嘴部的新结果。 |
| 相机 | 应用在本地收到的新红外图像。 |
| 扩展 | 模型产生的新结果。下方另有发送至 VRCFT 的频率。 |

建议在 PCVR 串流几分钟后再次观察。VRCFT 和 VRChat 各有自己的更新节奏，每秒发送 90 次并不保证虚拟形象每秒可见 90 次更新。

在旧版本的 VRChat 镜子测试中，结合两组测量值后，舌头向侧面移动时也能保持伸出。上翘幅度仍会受到个人校准和虚拟形象的影响。

<details>
<summary><strong>常见问题</strong></summary>

- **无相机信号** · 确认 APK 与 Magisk ZIP 属于同一版本，关闭旧客户端后重启。确认嘴部推理已启用，并选择标准模式或有效的快速配置。
- **只有眼动** · 检查 PICO 权限、LumaFace 面部开关和 VRCFT 模块分配。仅订阅眼动时，嘴部扩展会暂停。
- **相机很快，扩展很慢** · 试试快速配置。平滑参数用于调节响应速度，初始值为 25 毫秒，灵敏度为 110%。
- **预览正常，虚拟形象异常** · 检查 VRCFT 和形象中的 `CheekPuffLeft`、`CheekPuffRight`、`TongueOut`、`TongueLeft`、`TongueRight`、`TongueUp` 和 `TongueDown`。共用一个鼓腮形态键的形象无法单独显示左右两侧。
- **无法连接** · 检查网络隔离、防火墙、USB 开关及旧版 Bridge 进程。[USB 模式与传输说明](docs/ARCHITECTURE.md)。
- **语言** · 新界面、设置和校准支持简体中文、德语和英语。上游高级诊断页面保留中英文。

</details>

## 隐私与恢复原版

**只更新了电脑端？** 导入之前的接收模块 ZIP，恢复备份配置，再重启 VRCFT，头显无需改动。可下载[首个 Beta 1 版本](https://github.com/OopsItsLucy/LumaFace/releases/tag/v1.0.0-beta.1)。

嘴部图像保留在头显上。快速配置将提取的特征与计算参数保存在应用私有目录，可通过 **设置 → 删除快速配置** 清除。局域网传输的追踪数据未经加密或身份认证，请使用可信网络。

如需恢复，先停止 LumaFace，禁用其 VRCFT 模块。重新安装备份的原版 Magisk ZIP 并重启。打开旧版 Bridge 前请检查相机广播开关，原设置可能重新生效。最后恢复原来的电脑端接收模块与配置。

[提交头显测试反馈](https://github.com/OopsItsLucy/LumaFace/issues/new?template=headset-zh.yml) · 固件不匹配的结果也有帮助。请勿上传相机画面或个人校准配置。

## 源代码与致谢

[架构与协议](docs/ARCHITECTURE.md) · [构建](docs/BUILD.md) · [验证范围与限制](docs/TESTS.md) · [许可与来源](NOTICE.md)

基于 [WolalaQAQ 的 PicoEnhance](https://github.com/WolalaQAQ/PicoEnhance) 独立开发的实验版本。感谢 WolalaQAQ、thoricelli 以及 PicoET-Enhance、PicoFacialBridge、UnifiedPicoModule 和 VRCFaceTracking 的贡献者。
