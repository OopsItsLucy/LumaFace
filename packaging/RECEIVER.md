# LumaFace · Unified PICO 0.6.5

**DE** · Diese Fassung verstärkt im Schnellprofil die schwächere Richtung bei Diagonalen. Rein waagerechte und senkrechte Signale bleiben erhalten. Die Kurve basiert auf Messungen einer Person. Bei unerwünschten Diagonalen lässt sie sich in der Empfängerdatei UnifiedPicoModule.json über `EnhanceFastDiagonals` = `false` abschalten. Die kombinierte Länge bleibt verfügbar.

**EN** · This receiver boosts the weaker axis during a diagonal Fast profile pose. Pure horizontal and vertical input stays unchanged. The curve is based on one wearer's signals. Set `EnhanceFastDiagonals` to `false` in UnifiedPicoModule.json to disable it while keeping combined extension.

**简体中文** · 本版本在快速配置中增强斜向动作较弱的分量，保留纯水平或垂直动作。曲线根据一名用户的数据调节。将 UnifiedPicoModule.json 中的 `EnhanceFastDiagonals` 设为 `false` 即可关闭方向增强，同时保留双路伸舌幅度。

## Anpassen · Adjust · 调节

**DE** · Die Aufwärtsverstärkung setzt bei seitlich ausgestreckter Zunge jetzt später und gleichmäßiger ein. Die Kieferöffnung ändert die Kurve nicht mehr. Die PICO-Einstellungen bleiben gleich. Optional kannst du bei geschlossenem VRCFaceTracking in der installierten Datei UnifiedPicoModule.json zwei Werte anpassen. FastUpStartPercent (5) legt den Beginn fest, FastUpFullPercent (23) die volle Verstärkung. 8 und 28 wirken zurückhaltender. Die Werte gelten für alle Avatare und müssen mindestens fünf Prozentpunkte auseinanderliegen.

**EN** · Upward assistance now starts later on sideways movements and is independent of jaw opening. With VRCFT closed, you can optionally adjust FastUpStartPercent (5) and FastUpFullPercent (23) in the installed UnifiedPicoModule.json. Try 8 and 28 for a gentler response. These settings apply to all avatars. Leave at least five percentage points between them.

**简体中文** · 侧向伸舌时向上增强的起点已延后，不再随下颌开合变化。若需要微调，请退出 VRCFT 后编辑模块内的 UnifiedPicoModule.json。FastUpStartPercent（默认 5）为增强起点，FastUpFullPercent（默认 23）为完全增强点。8 和 28 会更柔和。此设置适用于所有虚拟形象，两项至少相差 5 个百分点。

## Deutsch

Nur für den Windows-PC. Die PICO kann mit der bisherigen Kombination aus APK und Magisk weiterlaufen. Installiere diese ZIP vollständig in VRCFaceTracking und beende das Programm danach auch im Infobereich. Starte VRCFaceTracking neu. Nur ein PICO-Modul sollte die Augen und das Gesicht steuern. Die vorhandene Konfiguration vorher sichern.

Lass das **Schnellprofil** aktiv. Falls der Schalter vorhanden ist, schalte **Zungenlänge von PICO** aus. So liefert die Brille beide Längenmessungen. Die PICO misst die Länge geradeaus. Wenn das Profil eine deutliche Richtung oder eine eingerollte Zunge erkennt, kann der Empfänger den stärkeren der beiden gemessenen Werte übernehmen. Zum Vergleichen schaltest du „Zungenlänge von PICO“ wieder ein. Keine neue Kalibrierung, kein Neustart der Brille.

## English

Windows receiver only. Keep the existing paired APK and Magisk module. Back up your receiver settings, import this ZIP intact in VRCFaceTracking, quit it from the tray and relaunch. Only one PICO receiver should own eyes and face.

Select **Fast profile**. If available, switch **Use PICO tongue extension** off to send both measurements. PICO supplies straight extension. For pronounced directions or roll the receiver can use the stronger of two lengths measured on the headset. Turn the switch back on to compare with native length. No calibration or headset restart is required.

## 简体中文

仅更新 Windows 端的接收模块。保留头显上原来配套的 APK 和 Magisk 模块。先备份接收配置，再将完整 ZIP 导入 VRCFaceTracking，随后从系统托盘彻底退出并重新启动。请只启用一个 PICO 接收模块来负责眼动和面部追踪。

选择**快速配置**。若存在**使用 PICO 原生伸舌幅度**开关，请将其关闭，以便传送两组测量值。直伸时使用 PICO 原生幅度。方向或卷舌明显时，接收器可以使用头显测得的两个幅度中较大的一个。重新打开开关即可对比原生幅度。无需重新校准或重启头显。

## Compatibility

This release works with the original LumaFace Beta 1 Fast profile and the 1.0.1-test.1 paired set. Keep camera broadcasting off and use a trusted private network. The UDP tracking stream is unencrypted. This ZIP starts no separate inference process and contains no Android or Magisk installer. Receiver 0.6.5 retries an interrupted active UDP subscription after two seconds of silence. Actual recovery depends on the network and headset.
