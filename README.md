# Gainsferatu

Android-App für Krafttraining in Zyklen mit Deload, rund 60 weitere Trainingsarten und Körperdaten. Alle Daten liegen auf dem Gerät. Ins Internet geht
die App nur, um nach Updates zu sehen und um einen geteilten Plan von Alpha Progression zu laden.

## Bauen und testen

Braucht JDK 21 und das Android SDK (Plattform 36).

```
./gradlew testDebugUnitTest   # Tests, Screenshots landen in app/build/screenshots
./gradlew assembleRelease     # APK in app/build/outputs/apk/release
```

`app/test.keystore` ist ein fester Testschlüssel ohne Geheimnis. Er sorgt dafür, dass neue Testversionen über die alte
installiert werden können. Vor einer Veröffentlichung im Play Store gehören ein eigener Schlüssel dazu und der
E-Mail-Knopf sowie `Updater.kt` samt Rechten heraus (der Play Store verbietet eigene Updates). Außerdem ist dann `USE_EXACT_ALARM` für den Pausenwecker zu prüfen.

Ob Alpha Progression seine Planseite geändert hat, prüft
`ALPHA_LINK=<Link> ./gradlew testDebugUnitTest --tests '*AlphaProgressionTest'`.

## Release

Auf GitHub einen Release mit dem Tag `v<versionName>` auf `main` veröffentlichen. `release.yml` baut danach beide APKs und
hängt sie an. Vorher `versionName` und `versionCode` in `app` und `wear` erhöhen.

## Updates

Ab 1.7.0 aktualisiert sich die Handy-App selbst. Sie liest `version.json` aus dem öffentlichen Repo
[Gainsferatur-App](https://github.com/janbvb-byte/Gainsferatur-App), lädt die APK und installiert sie, wenn die App zu ist und
kein Training läuft (`Updater.kt`). Neue Version ausliefern: `versionName` und `versionCode` erhöhen, dann

```
./gradlew assembleRelease
./veroeffentlichen.sh ../gainsferatur-app "Was neu ist"   # dort committen und pushen
```

In das öffentliche Repo gehören nur APKs und `version.json`, nie Quellcode, Schlüssel oder persönliche Daten. Auch in der APK
darf deshalb nichts Persönliches stehen, die Adresse für den E-Mail-Knopf trägt man in der App ein.
Zum Ausprobieren lenkt `-PupdateUrl=http://10.0.2.2:8000/version.json -PtestCode=…` die Suche auf einen eigenen Server um.

## Uhr-App

`wear/` ist die App für Wear OS (Galaxy Watch 6). Sie hat denselben Paketnamen und Schlüssel wie die Handy-App, sonst
lässt Android die beiden nicht miteinander reden. Beide werden zusammen veröffentlicht, eine ältere Uhr-App muss aber
mit einer neuen Handy-App weiterlaufen: Das Austauschformat wird nur ergänzt, `WatchLinkTest` prüft es gegen 0.12.2.
Der `versionCode` der Handy-App muss immer höher sein als der der Uhr-App, sonst ersetzt die Uhr-APK am Handy die Handy-App.

- `link/`: Austauschformat, in beiden Apps eingebunden
- Das Handy führt das Training. `WatchLink.kt` schickt nach jeder Änderung den ganzen Stand, die Uhr schickt nur Befehle.
- Start am Handy öffnet die Uhr-App über `RemoteActivityHelper`. Klappt das nicht, meldet sich die Uhr nach sechs Sekunden.
- `./gradlew :wear:assembleRelease` baut `wear/build/outputs/apk/release/wear-release.apk`, installiert wird per
  WLAN-Debugging: `adb install wear-release.apk`

## Aufbau

- `data/`: Datenmodell, Übungskatalog, Speichern als JSON, Umzugsdatei
- `domain/Rules.kt`: Rechenregeln für Vorschläge, Maximum, Deload, Kalorien
- `domain/PlanImport.kt`, `AlphaProgression.kt`, `ExerciseMatcher.kt`: Pläne aus Text, CSV und Alpha Progression lesen
- `domain/AlphaHistory.kt`, `HevyHistory.kt`, `HistoryImport.kt`: bisherige Trainings aus der Workouts-Datei von Alpha Progression oder Hevy übernehmen
- `domain/NextTime.kt`: Tipps fürs nächste Mal aus den Antworten nach dem Training
- `domain/WeekAdvice.kt`: Empfehlungen für die nächste Woche
- `health/`, `domain/HealthMerge.kt`: Daten der Uhr aus Health Connect lesen und zusammenführen
- `Scale.kt`, `ScaleControl.kt`, `domain/ScaleTalk.kt`: Waage Beurer BF 720 über Bluetooth. Das Gespräch mit der Waage steckt in `ScaleTalk`,
  ohne Android und mit echten Paketen getestet. Der Ablauf ist aus openScale (GPL) nachgelesen, der Code ist eigener.
- `domain/TrainingStats.kt`, `CycleStats.kt`: Verläufe, Muskelsätze, Bestwerte, Karten und Zyklen für die Seite Statistik
- `data/Hiit.kt`, `domain/HiitMix.kt`, `ui/HiitScreens.kt`: HIIT-Übungen mit Stufe und leiser Variante, fertige Workouts, zufällige Mischung, Screens
- `data/Activities.kt`: Katalog aller Trainingsarten mit Vorlage und MET-Werten (Compendium of Physical Activities 2024). Eine neue Art ist eine Zeile darin.
- `domain/ActivityKcal.kt`, `ActivityStats.kt`: Kalorien je Art, Statistik über alle Trainings
- `domain/Track.kt`, `Tracker.kt`: Weg, Tempo und Höhe aus GPS und Luftdruck, Vordergrunddienst für die Aufzeichnung
- `domain/BodyStats.kt`: Verbrauch aufteilen, Gewichtstrend, Wochenziele und Schlaf für die Seite Körper
- `PlanProvider.kt`, `domain/PlanShare.kt`: Trainingsplan samt Deload für die Ernährungs-App Nomnomicron, nur zum Lesen und nur für
  Apps mit demselben Schlüssel. Das Format wird nur ergänzt, nie umbenannt.
- `ui/`: Bildschirme in Jetpack Compose
- `RestAlarm.kt`: Pausenwecker über den AlarmManager
- `Sounds.kt`: Töne aus `res/raw`, je Anlass zufällig einer (`wecker_*` am Pausenende, `lob_*` bei einer Steigerung)
- `FloatingTimer.kt`: Restzeit über anderen Apps, braucht die Erlaubnis „Über anderen Apps einblenden“
- `AppViewModel.kt`: Zustand und Abläufe

Übungsbilder (`app/src/main/assets/uebungen/`): Die mit Gainsferatu sind eigene (Google Flow), eigene Übungen (`eigen_*`) finden ihr Bild
über den Namen (`ExerciseImages.kt`). Alle übrigen: Everkinetic und Workout Guide (Bryl Lim), CC BY-SA 4.0, bearbeitet. Die App nennt
sie unter Einstellungen, Bildquellen. Das ist Pflicht und muss bleiben.

Schriften: Barlow und Grenze Gotisch, beide unter der SIL Open Font License (`licenses/`).
