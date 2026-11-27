# ÖR Live – Fire TV & Android-Handy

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

Beim Start läuft der zuletzt gesehene Sender. Untertitel sind ausgeschaltet.

### Am Handy

| Geste                    | Funktion                          |
|--------------------------|-----------------------------------|
| nach oben / unten wischen| nächster / vorheriger Sender      |
| nach rechts wischen      | zuletzt gesehener Sender          |
| tippen                   | Senderliste öffnen / schließen    |
| in der Liste tippen      | Sender einschalten                |
| lange drücken            | Menü: verschieben / entfernen / wiederherstellen |
| ✕ Beenden (in der Liste) | App beenden                       |
| Zurück                   | Liste schließen · 2× = App beenden|

Installieren: APK-Adresse unten im Handy-Browser öffnen und die Installation erlauben.

### Sender sortieren (Fernbedienung)

1. OK drücken, um die Senderliste zu öffnen
2. Zum Sender gehen, ▶ drücken und „Verschieben“ wählen (↕ erscheint)
3. Mit ▲▼ an den gewünschten Platz schieben
4. OK drücken, um ihn abzulegen

Im selben Menü (▶) lassen sich Sender entfernen und entfernte wiederherstellen.
Die Reihenfolge bleibt gespeichert. Der laufende Sender ist mit ● markiert.

## Bauen

Jeder Push auf GitHub baut die App automatisch (Reiter *Actions*).
Die fertige APK liegt danach unter *Releases → apk-latest*.

## Auf den Fire TV Stick

**Ohne PC:** Am Stick die App „Downloader“ öffnen und diese Adresse eingeben:
`https://github.com/BarneyGamble332/OerLive/releases/download/apk-latest/OerLive.apk`

**Mit PC:**
```bash
adb connect <IP-des-Sticks>:5555
wget -O OerLive.apk https://github.com/BarneyGamble332/OerLive/releases/download/apk-latest/OerLive.apk
adb install -r OerLive.apk
```

Updates installieren sich über die alte Version (gleicher Signaturschlüssel).
Die App erscheint unter *Apps* („ÖR Live“) und kann auf den Startbildschirm gezogen werden.

App-Symbol und Banner neu erzeugen: `python3 icon/make_icon.py app/src/main/res`

## Sender ändern / Reihenfolge

Alles steht in `app/src/main/assets/channels.json`. Die Reihenfolge dort = Senderplatz.
Einträge verschieben, löschen oder hinzufügen, dann neu bauen.
Ändert ein Sender seine Stream-Adresse, aktuelle Adressen findet man z. B. in der Liste
https://github.com/Free-TV/IPTV (Abschnitt Germany).

Hinweis: Die meisten Streams sind nur in Deutschland abrufbar (Geo-Sperre).
