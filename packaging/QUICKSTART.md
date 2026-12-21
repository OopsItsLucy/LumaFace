# LumaFace 1.1.0 · PICO 4 Pro

[Source & full instructions](https://github.com/OopsItsLucy/LumaFace) · [Release](https://github.com/OopsItsLucy/LumaFace/releases/tag/v1.1.0)

## Deutsch

1. Sichere die funktionierende Magisk-ZIP und eigene PC-Einstellungen. Beende das Tracking und lass PicoFacialBridge, PC Studio und die LAN-Kameraübertragung aus. Aktiviere Augen- und Gesichtstracking im PICO-System.
2. Installiere **LumaFace-1.1.0.apk** als Update über der vorhandenen App. Wenn du die App deinstallierst oder ihre Daten löschst, geht dein Profil verloren. Öffne „Firmware prüfen“. Bei abweichenden Dateien brich die Installation ab. Wenn die App die Dateien nicht lesen kann, prüft Magisk sie beim Installieren. Übergehe diese Prüfung nie.
3. Installiere **LumaFace-Magisk-1.1.0.zip** in Magisk und starte die PICO einmal neu. Das Modul ersetzt PicoET-Enhance unter derselben ID und erwartet exakt die signierte APK dieses Builds. Halte andere Tracking-Apps beim Systemstart geschlossen und warte nach dem Hochfahren etwa 20 Sekunden.
4. Importiere **LumaFace-VRCFT-0.6.7.zip** am Windows-PC unentpackt in VRCFaceTracking. Weise LumaFace Augen und Gesicht zu. Deaktiviere andere PICO-Empfänger und starte VRCFT vollständig neu. Für WLAN bleibt „Nur per USB“ aus. Nutze ein vertrauenswürdiges lokales Netz. Die Messwerte über UDP 9030 sind unverschlüsselt, Kamerabilder bleiben auf der Brille.
5. Tippe auf „Tracking starten“ und erlaube beide Zugriffe. Das Standardmodell erfordert die Modelllizenz. Für das Schnellprofil kannst du „Nur PICO“ wählen und danach einmessen. Ein vorhandenes Profil bleibt erhalten. Lass für die kombinierte Messung „Zungenlänge von PICO“ aus.

**Standby testen** · Drücke kurz die Powertaste. Die App pausiert und gibt ihre Kameraanforderungen frei. Beim Aufwecken läuft ein vorher gestartetes Tracking wieder an. Ein manueller Stopp bleibt bestehen. Eine unfertige Einmessung wird abgebrochen. „Details“ zeigt App-Zeiten. Das Verhalten der IR-Lampen bei diesem Update ist an echter Hardware noch zu prüfen.

**Bei Problemen** · Prüfe zuerst die Versionen und die Mundauswertung in PicoET-Enhance. Zum Deaktivieren beende LumaFace, deaktiviere das Modul in Magisk und starte neu. Eine gesicherte Original-ZIP lässt sich in Magisk wieder installieren. Prüfe vor dem Start der alten Software die Einstellung zur Kameraübertragung im LAN.

## English

1. Back up the working Magisk archive and your PC settings. Stop tracking. Leave PicoFacialBridge, PC Studio and LAN camera streaming off. Enable eye and face tracking in PICO settings.
2. Install **LumaFace-1.1.0.apk** over the previous app. Uninstalling or clearing data removes your saved profile. Open **Firmware check**. Stop on a mismatch. If the app cannot read the files, the Magisk installer checks them. Never skip these checks.
3. Install **LumaFace-Magisk-1.1.0.zip** in Magisk and reboot the PICO once. It replaces PicoET-Enhance under the same module ID and requires the exact signed APK from this build. Keep other tracking apps closed during boot and wait about 20 seconds after startup.
4. Import **LumaFace-VRCFT-0.6.7.zip** directly in VRCFaceTracking on Windows. Select LumaFace for eyes and face, disable other PICO receivers and restart VRCFT completely. Leave USB-only mode off for Wi-Fi. Use a trusted network. UDP 9030 carries unencrypted measurements. Images stay on the headset.
5. Start tracking and grant both permissions. Standard requires acceptance of the model license. For a Fast profile, you can select PICO only and calibrate locally. Keep your existing profile. For combined extension, switch off **Use PICO tongue extension**.

**Standby** · Briefly press the power button. LumaFace pauses and releases its camera requests. Waking resumes previously running tracking. Manual Stop persists. An unfinished calibration ends. Details shows app timings. IR light behavior on physical hardware still needs checking for this update.

**Troubleshooting** · Check the paired versions and mouth processing in PicoET-Enhance. To disable, stop tracking, disable the module in Magisk and reboot. You can reinstall the backed-up original module ZIP. Verify the LAN camera setting before returning to older software.

## 简体中文

1. 备份可用的 Magisk 安装包和电脑端设置。停止追踪，关闭旧版 PicoFacialBridge、PC Studio 和局域网相机广播。在 PICO 系统中启用眼动和面部追踪。
2. 直接覆盖安装 **LumaFace-1.1.0.apk**。卸载应用或清除数据会删除个人配置。打开固件检查，如文件不匹配请停止安装。应用无法读取文件时由 Magisk 安装脚本检查，切勿跳过。
3. 在 Magisk 中安装 **LumaFace-Magisk-1.1.0.zip**，重启头显一次。它使用相同模块 ID 替换 PicoET-Enhance，必须与本次构建的原始签名 APK 配套。启动期间关闭其他追踪应用，开机后等待约 20 秒。
4. 在 Windows 的 VRCFaceTracking 中直接导入 **LumaFace-VRCFT-0.6.7.zip**，无需解压。选择 LumaFace 接收眼动和面部数据，禁用其他 PICO 接收器，彻底退出后重启 VRCFT。无线连接时关闭仅 USB 模式。请使用可信网络。UDP 9030 传输未加密的测量数据，相机图像留在头显内。
5. 开始追踪并授予两项权限。标准模型需要接受许可协议。快速配置可以选择仅使用 PICO 后在头显中校准。已有配置无需重新校准。合并伸舌幅度时关闭“使用 PICO 原生伸舌幅度”。

**待机** · 短按电源键后，应用暂停并释放相机请求。唤醒后自动恢复之前运行的追踪。手动停止后不会自动开启。未完成的校准会中断。详情页显示应用统计的时间。本次更新仍需在实机上确认红外灯的表现。

**故障排查** · 检查配套版本和 PicoET-Enhance 中的嘴部处理。需要停用时，先停止追踪，在 Magisk 中禁用模块并重启。可重新安装已备份的原始模块，使用旧软件前检查局域网相机广播设置。
