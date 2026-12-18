## 1.0.1-test.1 · PICO 4 Pro

**DE** · Diese Testversion benötigt die APK und die Magisk-ZIP 1.0.1-test.1 zusammen. Am PC bleibt das Modul 1.0.0-beta.1. Beim Schnellprofil übernimmt PICO standardmäßig die Zungenlänge. Unter Einstellungen kannst du „Zungenlänge von PICO“ ausschalten, um das Verhalten der ersten Beta zu testen. Das gespeicherte Profil bleibt erhalten.

**EN** · Use the matching 1.0.1-test.1 APK and Magisk ZIP together. Keep the 1.0.0-beta.1 VRCFT module on Windows. The Fast profile uses native PICO tongue extension by default. Switch off “Use PICO tongue extension” in Settings for the original behavior. Your existing profile stays on the headset.

**简体中文** · 请将 1.0.1-test.1 APK 与同版本 Magisk 模块配对使用。电脑端继续使用 1.0.0-beta.1 的 VRCFT 模块。快速配置默认使用 PICO 原生伸舌幅度。若需要恢复原来的算法，在设置中关闭“使用 PICO 原生伸舌幅度”。现有配置会保留。

# LumaFace 1.0 · experimental beta

**PICO 4 Pro · Magisk · VRCFaceTracking 5.4.5 / 6**  
Source and updated instructions: https://github.com/OopsItsLucy/LumaFace

## Deutsch

1. Sichere die funktionierende Magisk-ZIP und die PC-Konfiguration. Stoppe die alte PicoFacialBridge, PC Studio und die LAN-Kameraübertragung. Installiere die signierte LumaFace-APK und öffne „Firmware prüfen“. Die PICO-4-Pro-Basis stammt von PicoET-Enhance 2.9.0 für 5.13.7. 5.13.8S ist auf echter Hardware ungeprüft. Bei abweichenden Dateien die ZIP nicht installieren. Bei nicht lesbaren Dateien ist die Prüfung des Installers maßgeblich. Keine Prüfsumme übergehen.
2. Installiere die passende LumaFace-Magisk-ZIP als Update von PicoET-Enhance. Sie verwendet dieselbe Modul-ID und ersetzt die Kameraübertragung im LAN durch eine lokale Verbindung. Starte die PICO neu. Lass andere Tracking-Apps beim ersten Start geschlossen und warte nach dem Hochfahren etwa 20 Sekunden. Lass den Schalter für die LAN-Kamera ausgeschaltet. Die PicoET-Einstellungen dienen weiterhin der optionalen Abstimmung.
3. Deaktiviere andere PICO-Empfänger in VRCFaceTracking. Importiere die unveränderte LumaFace-VRCFT-ZIP über die Modulverwaltung. Weise dem Modul Augen und Gesicht zu. Starte VRCFT neu. Nutze dasselbe vertrauenswürdige lokale Netzwerk. Erlaube VRCFT bei Bedarf UDP 9030 im privaten Netzwerk.
4. Aktiviere beide Trackingarten in den PICO-Systemeinstellungen. Öffne nur LumaFace und tippe auf „Tracking starten“. Lasse beide Berechtigungen zu. Standard nutzt das mitgelieferte Modell nach Zustimmung zur DINOv3-Lizenz. Für die schnellere persönliche Erkennung wähle „Schnellprofil einmessen“. Dafür reicht „Nur PICO“ im Lizenzdialog. Vor dem Spielen kannst du die App in den Hintergrund legen.
5. Links und rechts gelten aus deiner Sicht. Prüfe Kiefer, Wangen und Zunge in der Vorschau und im Avatar. Dein Avatar muss die Richtungen unterstützen. 90 Hz ist ein Ziel für frische Daten. VRChat und VRCFT haben eigene Taktraten. Die Kamera bleibt lokal. Trackingwerte werden im LAN unverschlüsselt übertragen.

**Kein Kamerasignal?** Stoppe das Tracking und alle alten Clients. Prüfe, dass die ZIP und die unveränderte APK aus demselben Release stammen. Starte die PICO mit aufgesetzter Brille erst nach Abschluss des Bootvorgangs in LumaFace. Prüfe, ob in PicoET die Mundberechnung aktiv ist.  
**Zurück zur alten Version** · Stoppe LumaFace, deaktiviere den neuen VRCFT-Empfänger, installiere deine gesicherte Original-Magisk-ZIP und starte neu. Prüfe den alten Schalter für LAN-Bilder. Alte Einstellungen können wieder aktiv sein. Aktiviere erst dann deine ursprüngliche Bridge. Das persönliche Profil kannst du in den LumaFace-Einstellungen löschen.

## English

1. Back up your working Magisk ZIP and PC configuration. Stop the old bridge and PC Studio. Disable LAN camera broadcast. Sideload the signed APK and open Firmware check. The upstream target is PICO OS 5.13.7. There has been no hardware test on 5.13.8S. Do not install on a mismatch. If the app cannot read a library, the installer checks again. Never bypass these checks.
2. Flash the matching Magisk ZIP as an update to PicoET-Enhance, then reboot. Both use the same module ID. The local camera replaces LAN broadcast. Leave other tracking clients stopped for about 20 seconds after boot so the adapter can attach while idle. Keep camera LAN broadcast off.
3. Disable other PICO receivers. Import the intact VRCFT ZIP in the VRCFaceTracking module registry. Assign both eyes and face, then restart VRCFT. Keep both devices on a trusted LAN. Allow UDP 9030 for VRCFT on private networks if needed.
4. Enable both system tracking settings. Open LumaFace, start tracking and allow both permissions. Standard uses the bundled model after license acceptance. Fast profile uses a short headset-only calibration. You can choose PICO only in the license dialog and still use Fast profile. Minimize LumaFace for PCVR.
5. Verify the preview and your avatar. Directions follow the wearer. Avatar support varies. The 90 Hz target is for fresh samples. VRCFT and VRChat have independent output rates. Camera frames remain local. The LAN tracking protocol is unencrypted.

No camera signal? Stop old tracking apps, verify matching APK and ZIP, check mouth processing in PicoET, reboot and wait before launching. To revert, stop LumaFace, disable the LumaFace receiver, reinstall the original Magisk ZIP, reboot, check the old LAN switch and restore the old receiver and bridge. Delete the profile in Settings if desired.

## 简体中文

1. 备份可用的 Magisk 安装包和电脑配置。停止旧版 Bridge 和 PC Studio，并关闭局域网相机广播。安装签名 APK，打开“检查固件”。上游适配 PICO OS 5.13.7。5.13.8S 尚未实机验证。文件不匹配时请勿安装。如应用无法读取，安装程序会再次核对。切勿跳过检查。
2. 在 Magisk 中用配套 ZIP 覆盖更新 PicoET-Enhance，重启头显。两者模块 ID 相同。本版本使用本地相机连接。重启后保持其他追踪应用关闭约 20 秒，让适配器在空闲状态连接。不要开启局域网相机广播。
3. 在 VRCFaceTracking 中禁用其他 PICO 接收模块，直接导入 VRCFT ZIP。将眼动和面部分配给 LumaFace，重启 VRCFT。请使用可信局域网。如有需要，在专用网络允许 VRCFT 使用 UDP 9030。
4. 在 PICO 系统中启用眼动和面部追踪。启动 LumaFace 并授予两项权限。标准模式需接受模型许可协议。快速配置只需在头显内完成简短校准，也可在许可弹窗中选择“仅用 PICO”后使用。进入 PCVR 时保持 LumaFace 在后台运行。
5. 用预览检查左右脸颊、舌头和虚拟形象。左右以佩戴者视角为准。虚拟形象须支持相应通道。90 Hz 是新数据的目标速率。VRCFT 和 VRChat 的输出速率可能不同。相机图像留在头显，局域网追踪数据未加密。

没有相机信号时请关闭旧客户端，检查 APK 与 ZIP 是否来自同一版本，启用 PicoET 嘴部计算，重启后稍等再启动。回退时先停止 LumaFace，禁用新接收器，重新安装原版 Magisk ZIP 并重启。检查旧版的相机广播开关，再恢复使用原有接收器和 Bridge。可以在设置中删除个人配置。
