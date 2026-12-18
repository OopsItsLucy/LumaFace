![LumaFace · PICO 4 Pro und VRCFaceTracking](docs/images/lumaface.svg)

[English](README.md) · **Deutsch** · [简体中文](README.zh-CN.md) &nbsp; / &nbsp; [Beta 1 herunterladen](https://github.com/OopsItsLucy/LumaFace/releases/tag/v1.0.0-beta.1) · [Testbericht](docs/TESTS.md) · [Selbst bauen](docs/BUILD.md)

# LumaFace für die PICO 4 Pro

Blas eine Wange auf, wechsle zur anderen oder streck die Zunge schräg nach oben. LumaFace berechnet diese Bewegungen direkt auf der Brille und schickt die Werte zusammen mit Augen und Gesicht an VRCFaceTracking. Am PC brauchst du neben deinem gewohnten PCVR-Streaming nur VRCFaceTracking mit dem mitgelieferten Modul. PC Studio und ein separates Trainingsprogramm entfallen.

> **Experimentelle Beta 1**<br>
> Die [PicoET-Basis](https://github.com/WolalaQAQ/PicoET-Enhance/tree/v2.9.0) zielt auf PICO OS **5.13.7**. Für **5.13.8S** gibt es noch keinen Test auf einer echten PICO. **Prüfe zuerst die Firmware.** Ob beide Wangen bei dir zuverlässig getrennt reagieren und wie viele neue Ergebnisse pro Sekunde beim Streamen ankommen, ist offen. 90 Hz sind das Ziel.

![Startseite der deutschen App mit Live-Vorschau, Auswahl für Standard und Schnellprofil und Firmwareprüfung](docs/images/home-de.png)

## Was du brauchst

Eine gerootete PICO 4 Pro mit Magisk, einen Windows-PC mit VRCFaceTracking 5.4.5 oder 6 und einen Avatar mit getrennten Wangen- und Zungenparametern. Mit Virtual Desktop oder einem anderen PCVR-Streamer kann LumaFace im Hintergrund laufen.

| Download | Verwendung |
| --- | --- |
| [1 · LumaFace APK](https://github.com/OopsItsLucy/LumaFace/releases/download/v1.0.0-beta.1/LumaFace-1.0.0-beta.1.apk) | Hauptapp auf der PICO. Hier prüfst du die Firmware, startest das Tracking und siehst die Werte. |
| [2 · Magisk-ZIP](https://github.com/OopsItsLucy/LumaFace/releases/download/v1.0.0-beta.1/LumaFace-Magisk-1.0.0-beta.1.zip) | Ersetzt PicoET-Enhance unter derselben Modul-ID. Liefert lokale Mundbilder an genau diese APK. |
| [3 · VRCFT-ZIP](https://github.com/OopsItsLucy/LumaFace/releases/download/v1.0.0-beta.1/LumaFace-VRCFT-1.0.0-beta.1.zip) | Wird am PC direkt in VRCFaceTracking importiert. |
| [SHA-256-Prüfsummen](https://github.com/OopsItsLucy/LumaFace/releases/download/v1.0.0-beta.1/SHA256SUMS.txt) | Damit kannst du die drei Downloads kontrollieren. |

## Installation

### 1 · Zuerst die App und die Firmware prüfen

Sichere die Magisk-ZIP, mit der deine PICO aktuell funktioniert, sowie deine VRCFT-Konfiguration. Leg dir den Rückweg bereit, bevor du ein Root-Modul aktualisierst. Deaktiviere die LAN-Kamera in PicoET, beende PC Studio und stoppe die alte PicoFacialBridge.

Installiere die APK auf der PICO und öffne **Firmware prüfen**. Falls die Oberfläche auf Englisch startet, wähle **Settings → Language → Deutsch**. Die Prüfung liest zwei PICO-Bibliotheken lokal. Dafür benötigt die App keinen Root-Zugriff.

| Meldung | Wie es weitergeht |
| --- | --- |
| **PICO-Bibliotheken passen** | Die beiden Dateien entsprechen der unterstützten Basis. Damit ist der reale Betrieb noch nicht bestätigt. Weiter mit Schritt 2. |
| **Abweichende Firmware** | Stopp. Behalte dein bisheriges Magisk-Modul. Die lokale Kameraerweiterung ist für diese Dateien nicht freigegeben. |
| **Prüfung nicht möglich** | Die App konnte mindestens eine Datei nicht lesen. Der Magisk-Installer kontrolliert beide mit Root-Rechten erneut. Nur bei erfolgreicher Prüfung fortfahren. Niemals eine Sperre umgehen. |

### 2 · Das passende Magisk-Modul einrichten

Installiere die **Magisk-ZIP** über **Magisk → Module → Aus Speicher installieren**. Sie ersetzt das vorhandene Modul mit der ID `picoet-enhance`. Bei einem Prüfsummenfehler abbrechen. Nach erfolgreicher Installation neu starten. Warte nach dem Hochfahren etwa 20 Sekunden, bevor du Tracking-Apps öffnest.

Lass die Kameraübertragung im LAN ausgeschaltet. Die PicoET-Einstellungsapp kann weiterhin sichtbar sein. Sie dient der optionalen Konfiguration. Zum Spielen startest du nur LumaFace. Wenn du bereits angepasste Einstellungen hast, prüfe einmalig, ob **Eye expression inference** und **Mouth expression inference** aktiv sind und als Ziel **Full rate · 90 / 90 Hz** gewählt ist. Stoppe vor Änderungen das Tracking.

### 3 · VRCFaceTracking einrichten

1. Deaktiviere andere PICO-Empfänger, auch das bisherige UnifiedPicoModule. Lass PC Studio geschlossen.
2. Öffne in VRCFaceTracking **Module Registry → Install Module from .zip**. Wähle die unveränderte **VRCFT-ZIP**. Die Magisk-ZIP gehört ausschließlich auf die PICO.
3. Aktiviere **LumaFace · Unified PICO** für Augen und Gesicht. Beende VRCFT vollständig und starte es erneut.
4. Nutze dasselbe vertrauenswürdige Heimnetz. Bei Bedarf erlaube VRCFaceTracking in der privaten Windows-Firewall den lokalen UDP-Verkehr für Port 9030. Keine Portfreigabe im Router einrichten.

### 4 · Aufsetzen und loslegen

Aktiviere Augen- und Gesichtstracking im PICO-System. Öffne LumaFace, tippe auf **Tracking starten** und gib beide Berechtigungen frei. Für WLAN und Virtual Desktop bleibt **Nur per USB** aus. Du kannst nun zwischen drei Modi wählen.

| Modus | Wann er sinnvoll ist |
| --- | --- |
| **Standard** | Sofort ausprobieren. Nutzt Wolalas vortrainiertes Mundmodell nach Zustimmung zur [DINOv3-Lizenz](PicoFacialBridge/bridge/src/main/assets/LICENSE-DINOV3.md). Die CPU kann die Zusatzrate begrenzen. |
| **Schnellprofil** | Für möglichst viele frische Wangen- und Zungenwerte. Du misst deine Mimik einmal direkt auf der Brille ein. Im Lizenzdialog kannst du dafür **Nur PICO** wählen. |
| **Nur native PICO-Werte** | Zum Prüfen von Augen, Kiefer und Basisgesicht. Die bildbasierten Zusatzkanäle pausieren. |

## Dein Schnellprofil

Tippe auf **Schnellprofil einmessen → Einmessen**. Lass die Brille so sitzen wie später beim Spielen. Links und rechts beziehen sich immer auf **deine** Sicht. Bereite die Pose während der violetten Anzeige vor und halte sie bei **Jetzt halten** ruhig. Ohne Wiederholungen dauern alle 17 Posen knapp 48 Sekunden.

1. Zeige neutral, geöffneten Mund, Lächeln und Kussmund. So lernt das Profil, wann die Zunge drinnen bleibt.
2. Blase nur die linke, nur die rechte und dann beide Wangen auf. Halte den Kiefer möglichst mittig.
3. Strecke die Zunge gerade heraus und bewege sie nach links, rechts, oben und unten.
4. Miss für schräge Bewegungen möglichst auch die vier Diagonalen ein. Du kannst diese und das Zungenrollen überspringen. Wenn die App zwei Posen verwechselt, wiederhole die markierte Pose deutlicher.

| Linke Wange | Zunge schräg nach rechts oben |
| --- | --- |
| ![Einmessen der linken Wange](docs/images/calibration-cheek.png) | ![Einmessen einer Diagonale](docs/images/calibration-tongue.png) |

*Die Bilder zeigen Zielposen im englischen Einmessdialog mit künstlichen Testdaten. Die eingeblendete Kamerarate stammt aus dem Emulator.*

## So erkennst du, was ankommt

Die beiden Balken zeigen die Wangen, der Punkt zeigt die Richtung der Zunge. Teste zuerst die Vorschau, danach die Werte in VRCFT und zuletzt den Avatar. Sind nur die Seiten vertauscht, kannst du Wangen, horizontale und vertikale Zungenrichtung getrennt umkehren.

| Anzeige | Was gezählt wird |
| --- | --- |
| **Augen** | Neue gültige PICO-Augendaten. |
| **Mund** | Neue native PICO-Munddaten, unabhängig vom Zusatzmodell. |
| **Kamera** | Neue lokale Infrarotbilder, die LumaFace erhält. |
| **Zusatz** | Neue Berechnungen des aktiven Modells. Die Zeile darunter zeigt die an VRCFT gesendete Rate. |

Teste im laufenden PCVR-Stream einige Minuten und schau dann noch einmal auf die vier Anzeigen. 90 gesendete Werte garantieren keine 90 sichtbaren Aktualisierungen in VRChat. Der Avatar und die Ausgaberaten von VRCFT und VRChat spielen mit hinein.

<details>
<summary><strong>Fehlersuche und Einstellungen</strong></summary>

![Einstellungen in LumaFace](docs/images/settings-de.png)

- **Kein Kamerasignal** · Prüfe APK und Magisk-ZIP aus demselben Release. Starte die PICO neu und lass alte Tracking-Clients geschlossen. Prüfe, ob die Mundberechnung aktiv ist und du Standard oder ein gültiges Schnellprofil gewählt hast.
- **Augen funktionieren, Mund bleibt leer** · Aktiviere Gesichtstracking in den PICO-Berechtigungen, in LumaFace und in VRCFT. Beende andere Gesichtsmodule. Bei reiner Augenübertragung pausiert der Mundkanal.
- **Kamera schnell, Zusatz langsam** · Wechsle von Standard zum Schnellprofil. Die Glättung beeinflusst die Reaktion, nicht die Kamerarate. Starte mit 110 % Empfindlichkeit und 25 ms Glättung.
- **Vorschau richtig, Avatar falsch** · Prüfe die Parameter `CheekPuffLeft`, `CheekPuffRight`, `TongueOut`, `TongueLeft`, `TongueRight`, `TongueUp` und `TongueDown` in VRCFT und im Avatar. Ein einzelner gemeinsamer Blendshape kann die Wangen nicht getrennt darstellen.
- **Keine Verbindung** · Prüfe WLAN, Gastnetz-Isolation, Firewall, den USB-Schalter und ob die alte Bridge noch läuft. [Optionale USB-Verbindung und weitere Details](docs/ARCHITECTURE.md).
- **Diagnose** · Die neue Oberfläche und das Einmessen unterstützen Deutsch, Englisch und vereinfachtes Chinesisch. Bei deutscher Sprachwahl ist die übernommene Detaildiagnose überwiegend auf Englisch.

</details>

## Datenschutz und Rückkehr zur alten Version

Die Mundbilder bleiben auf der Brille. Das Schnellprofil speichert Merkmale und Rechenparameter im privaten App-Speicher. Unter **Einstellungen → Schnellprofil löschen** kannst du es entfernen. Die Trackingwerte werden im lokalen Netz unverschlüsselt und ohne Authentifizierung übertragen. Verwende ein vertrautes Netz. Die lokale Kamera ist an die passende signierte APK gebunden.

Zum Zurückwechseln stoppe LumaFace und deaktiviere das VRCFT-Modul. Installiere deine gesicherte Original-Magisk-ZIP und starte neu. Prüfe vor dem Start der alten Bridge, ob die alte LAN-Kameraeinstellung wieder aktiv ist. Stelle dann die bisherige PC-Konfiguration wieder her.

[Testbericht senden](https://github.com/OopsItsLucy/LumaFace/issues/new?template=headset-de.yml) · Auch eine abweichende Firmware hilft beim Eingrenzen. Bitte keine Gesichtsaufnahmen oder persönlichen Profile hochladen.

## Quellcode und Mitwirkende

[Technischer Überblick](docs/ARCHITECTURE.md) · [Build-Anleitung](docs/BUILD.md) · [Tests und Grenzen](docs/TESTS.md) · [Lizenzen und Quellen](NOTICE.md)

Eine eigenständige experimentelle Weiterentwicklung von [WolalaQAQs PicoEnhance](https://github.com/WolalaQAQ/PicoEnhance). Danke an WolalaQAQ, thoricelli und die Mitwirkenden von PicoET-Enhance, PicoFacialBridge, UnifiedPicoModule und VRCFaceTracking.
