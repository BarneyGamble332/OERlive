# ÖR Live – Fire-TV-App

Live-Programme von ARD, ZDF, den Dritten, ARTE, 3sat, KiKA usw. Umschalten mit der Fernbedienung wie an einem normalen Fernseher.

## Bedienung

| Taste            | Funktion                              |
|------------------|---------------------------------------|
| ▲ / ▼            | nächster / vorheriger Sender          |
| ◀                | zurück zum zuletzt gesehenen Sender   |
| ▶                | Info-Leiste einblenden                |
| OK / ☰ Menü      | Senderliste öffnen (OK wählt aus)     |
| 0–9 (falls vorh.)| Senderplatz direkt eingeben           |
| ⏯               | Pause / weiter (springt wieder live)  |
| Zurück           | Liste schließen · 2× = App beenden    |

Beim Start läuft der zuletzt gesehene Sender.

## Bauen (Linux)

Voraussetzung: Android Studio **oder** JDK 17+ und Android SDK (`ANDROID_HOME` gesetzt bzw. `local.properties` mit `sdk.dir=...`).

```bash
./gradlew assembleRelease
# APK: app/build/outputs/apk/release/app-release.apk
```

In Android Studio: Projektordner öffnen → *Build → Build APK(s)*.

## Auf den Fire TV Stick

```bash
adb connect <IP-des-Sticks>:5555
adb install -r app/build/outputs/apk/release/app-release.apk
```

Die App erscheint danach unter *Apps* („ÖR Live“) und kann von dort auf den Startbildschirm gezogen werden.

## Sender ändern / Reihenfolge

Alles steht in `app/src/main/assets/channels.json`. Die Reihenfolge dort = Senderplatz.
Einträge verschieben, löschen oder hinzufügen, dann neu bauen.
Ändert ein Sender seine Stream-Adresse, aktuelle Adressen findet man z. B. in der Liste
https://github.com/Free-TV/IPTV (Abschnitt Germany).

Hinweis: Die meisten Streams sind nur in Deutschland abrufbar (Geo-Sperre).
