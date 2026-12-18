# LumaFace · Unified PICO 0.6.6

**Windows · VRCFaceTracking 5.4.5 / 6 · [Test 2](https://github.com/OopsItsLucy/LumaFace/releases/tag/v1.0.1-test.2)**

[Deutsch](#deutsch) · [English](#english) · [简体中文](#简体中文)

## Deutsch

Bei schrägen Bewegungen kann die Zunge hinter der Lippe verschwinden. Version 0.6.6 stimmt die Länge und den Winkel aufeinander ab. Sie hebt die Zungenspitze sanfter an und nimmt den Winkel zurück, wenn du die Zunge einziehst. Das Ergebnis hängt vom Avatar ab. Die Prüfung in VRChat steht noch aus.

1. Lass die funktionierende APK und das dazugehörige Magisk-Modul auf der PICO. Sichere eigene PC-Einstellungen. Importiere **LumaFace-VRCFT-0.6.6.zip** unentpackt in VRCFaceTracking über **Module → Install Module from ZIP**. Beende VRCFT auch im Infobereich neben der Uhr und starte es erneut.
2. Aktiviere nur einen Empfänger für Augen und Gesicht. Wähle **Schnellprofil** auf der Brille und schalte **Zungenlänge von PICO** aus, falls vorhanden. So sendet die PICO beide Längenmessungen. Für WLAN bleibt **Nur per USB** aus. Du kannst dein Profil weiterverwenden.
3. Probiere vor einem Spiegel erst waagerecht, dann schräg nach oben. Gehe langsam schräg nach unten und zieh die Zunge ein. Achte auf Lücken an der Lippe und ungewollte Bewegungen beim Sprechen.

**Feineinstellung** · Beende VRCFT vor Änderungen an der installierten `UnifiedPicoModule.json`. `FastUpSmoothingMs` steuert die Glättung. Probiere 25 für schnellere Reaktion oder 55 für weichere Bewegungen. `GuardFastTongueLip` auf `false` schaltet die Längen- und Winkelkorrektur aus. Bei einem zu starken Effekt genügt diese eine Änderung. Die Parameter gelten für alle Avatare. [Zurück zu 0.6.5](https://github.com/OopsItsLucy/LumaFace/releases/download/v1.0.1-test.1/LumaFace-VRCFT-0.6.5.zip).

## English

The tongue can disappear behind the lip during a diagonal pose. Version 0.6.6 coordinates extension with tilt, softens upward movement and relaxes the bend during withdrawal. Results depend on the avatar. In-game verification is pending.

1. Keep the working APK and its matching Magisk module. Back up any custom PC settings. In VRCFaceTracking, choose **Modules → Install Module from ZIP** and select **LumaFace-VRCFT-0.6.6.zip** intact. Quit VRCFT from the tray and relaunch.
2. Use one receiver for eyes and face. Select **Fast profile** on the headset. Turn **Use PICO tongue extension** off if available to send both measurements. Leave **USB only** off for Wi-Fi. Keep your saved calibration.
3. In a mirror, move horizontally, then diagonally up. Slowly move diagonally down and retract. Watch the lip line for gaps. Check that the tongue stays at rest during speech.

**Tuning** · Quit VRCFT before editing the installed `UnifiedPicoModule.json`. Try `FastUpSmoothingMs` at 25 for a faster lift or 55 for a softer one. If the tongue extends too far, set `GuardFastTongueLip` to `false` to disable length and clearance adjustments. Settings apply to every avatar. [Return to 0.6.5](https://github.com/OopsItsLucy/LumaFace/releases/download/v1.0.1-test.1/LumaFace-VRCFT-0.6.5.zip).

## 简体中文

斜向伸舌时，舌头有时会被嘴唇挡住。0.6.6 会协调伸舌幅度和倾斜角度，让舌尖更平滑地上抬，并在收回时逐渐减小弯曲幅度。效果取决于虚拟形象，仍需在 VRChat 中实际验证。

1. 保留头显上能正常使用的 APK 和配套 Magisk 模块。先备份自定义的电脑端设置。在 VRCFaceTracking 的模块管理中选择 **Install Module from ZIP**，直接导入 **LumaFace-VRCFT-0.6.6.zip**，无需解压。从系统托盘彻底退出 VRCFT 后再启动。
2. 眼动和面部追踪只启用一个接收模块。在头显上选择**快速配置**。若有**使用 PICO 原生伸舌幅度**开关，请将其关闭，以便传送两组测量值。使用无线网络时关闭**仅限 USB**。无需重新校准。
3. 在镜子前先水平移动舌头，然后斜向上，再慢慢斜向下并收回。留意嘴唇附近是否出现断层，说话时舌头是否会意外伸出。

**微调** · 先退出 VRCFT，再编辑已安装的 `UnifiedPicoModule.json`。将 `FastUpSmoothingMs` 设为 25 可加快上抬速度，设为 55 可让动作更柔和。若伸舌幅度过大，可将 `GuardFastTongueLip` 设为 `false` 以关闭长度和角度补偿。设置对所有虚拟形象生效。[回到 0.6.5](https://github.com/OopsItsLucy/LumaFace/releases/download/v1.0.1-test.1/LumaFace-VRCFT-0.6.5.zip)。

## Settings · Einstellungen · 设置

| `UnifiedPicoModule.json` | Default · Standard · 默认值 | Range · Bereich · 范围 |
| --- | ---: | --- |
| `FastUpStartPercent` | 8 | 0–95 |
| `FastUpFullPercent` | 28 | 5–100 |
| `FastUpSmoothingMs` | 42 | 0–120 · 0 = off / aus / 关闭 |
| `GuardFastTongueLip` | true | true / false |
| `EnhanceFastDiagonals` | true | true / false |
| `CombineFastTongueOut` | true | true / false |

**DE** · Zwischen Beginn und voller Verstärkung müssen mindestens fünf Prozentpunkte liegen. Für die Kurve aus 0.6.5 wähle der Reihe nach `5`, `23`, `0`, `false`, `true`, `true`. Mit `EnhanceFastDiagonals=false` bleiben die vom Profil gemeldeten Richtungen unverändert, die kombinierte Länge bleibt verfügbar.

**EN** · Leave at least five percentage points between start and full. To match 0.6.5, set the rows above to `5`, `23`, `0`, `false`, `true`, `true` in order. With `EnhanceFastDiagonals=false` the profile directions pass through unchanged and combined extension remains available.

**中文** · 起点和完全增强点至少相差 5 个百分点。如需复现 0.6.5 的响应，请按表格顺序依次设为 `5`、`23`、`0`、`false`、`true`、`true`。将 `EnhanceFastDiagonals` 设为 `false` 可保留原始方向和双路伸舌幅度。

**Compatibility** · Works with the Beta 1 or 1.0.1-test.1 headset pair. Keep the camera broadcast disabled. The tracking stream uses unauthenticated UDP on a trusted private network. The receiver runs inside VRCFT. It contains no Android or Magisk installer and starts no separate inference process.
