# Song-Quiz

Party-Spiel für ein Handy: Ein Song läuft (30-Sekunden-Hörprobe von Deezer), der Spieler am Zug rät
Künstler, Titel und Jahr. Nach "Auflösen" wird abgehakt, was er richtig hatte – je 1 Punkt.

Alles kostenlos: Deezer-API ohne Key, Gemini über den Gratis-Tarif von Firebase AI Logic.

## Starten

In Android Studio den Ordner öffnen und auf dem Handy ausführen, oder:

```
gradlew assembleDebug
```

Die APK liegt danach unter `app/build/outputs/apk/debug/app-debug.apk`.

Ohne Android Studio: GitHub baut bei jedem Push auf `main` eine APK. Auf GitHub unter **Actions** den
letzten Lauf öffnen und unten bei "Artifacts" `SongQuiz-debug` herunterladen.

Damit diese APK sich über eine lokal gebaute installieren lässt (gleiche Signatur, Einstellungen bleiben),
einmal den lokalen Debug-Schlüssel als Secret hinterlegen (PowerShell, mit installierter `gh`-CLI):

```
[Convert]::ToBase64String([IO.File]::ReadAllBytes("$env:USERPROFILE\.android\debug.keystore")) | gh secret set DEBUG_KEYSTORE
```

Ohne Firebase läuft das Spiel schon. Das Jahr kommt dann aber nur von Deezer und ist bei
Remastern/Best-of-Alben oft falsch. In dem Fall zeigt die App einen Hinweis an.

## Gemini für das richtige Jahr einrichten (einmalig, kostenlos)

1. https://console.firebase.google.com → Projekt erstellen (Google Analytics wird nicht gebraucht).
   Der Gratis-Tarif "Spark" reicht, keine Kreditkarte nötig.
2. Android-App hinzufügen, Paketname `com.yfroe.songquiz`.
   `google-services.json` herunterladen und nach `app/google-services.json` legen.
3. In der Konsole **AI Logic** → Get started → **Gemini Developer API** wählen.
4. App einmal starten und eine Runde beginnen. In Logcat nach
   `Enter this debug secret into the allow list` suchen und den Token kopieren.
5. Konsole → **App Check** → Apps → bei der App "Debug-Tokens verwalten" → Token eintragen.

Das Jahr kommt zuerst aus MusicBrainz (frühestes Erscheinungsjahr der Single, kostenlos, ohne Key).
Nur wenn MusicBrainz nichts findet, fragt die App Gemini. Das Ergebnis wird auf dem Gerät
gespeichert, jeder Song wird also nur einmal nachgeschlagen.

Das Modell steht in `GameViewModel.kt` (`gemini-3.5-flash-lite`). Das Gratis-Limit siehst du in
AI Studio unter "Rate limits".

## Hinweise

- Der Debug-Token gilt pro Gerät und Installation. Behalte ihn für dich.
- Für den Play Store müsste App Check auf Play Integrity umgestellt werden.
- Die Hörproben werden nur gestreamt, nicht gespeichert (Deezer-Nutzungsbedingungen).
