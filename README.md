# Gainsferatu

Android-App für Krafttraining in Zyklen mit Deload, Ausdauer und Körperdaten. Alle Daten liegen auf dem Gerät. Ins Internet geht
die App nur, um einen geteilten Plan von Alpha Progression zu laden.

## Bauen und testen

Braucht JDK 21 und das Android SDK (Plattform 36).

```
./gradlew testDebugUnitTest   # Tests, Screenshots landen in app/build/screenshots
./gradlew assembleRelease     # APK in app/build/outputs/apk/release
```

`app/test.keystore` ist ein fester Testschlüssel ohne Geheimnis. Er sorgt dafür, dass neue Testversionen über die alte
installiert werden können. Vor einer Veröffentlichung im Play Store gehören ein eigener Schlüssel dazu und der
E-Mail-Knopf samt Adresse (`Sharing.kt`) heraus. Außerdem ist dann `USE_EXACT_ALARM` für den Pausenwecker zu prüfen.

Ob Alpha Progression seine Planseite geändert hat, prüft
`ALPHA_LINK=<Link> ./gradlew testDebugUnitTest --tests '*AlphaProgressionTest'`.

## Aufbau

- `data/`: Datenmodell, Übungskatalog, Speichern als JSON, Umzugsdatei
- `domain/Rules.kt`: Rechenregeln für Vorschläge, Maximum, Deload, Kalorien
- `domain/PlanImport.kt`, `AlphaProgression.kt`, `ExerciseMatcher.kt`: Pläne aus Text, CSV und Alpha Progression lesen
- `domain/AlphaHistory.kt`, `HistoryImport.kt`: bisherige Trainings aus der Workouts-Datei von Alpha Progression übernehmen
- `domain/WeekAdvice.kt`: Empfehlungen für die nächste Woche
- `health/`, `domain/HealthMerge.kt`: Daten der Uhr aus Health Connect lesen und zusammenführen
- `domain/TrainingStats.kt`, `CycleStats.kt`: Verläufe, Muskelsätze, Bestwerte, Karten und Zyklen für die Seite Statistik
- `domain/BodyStats.kt`: Verbrauch aufteilen, Gewichtstrend, Wochenziele und Schlaf für die Seite Körper
- `ui/`: Bildschirme in Jetpack Compose
- `RestAlarm.kt`: Pausenwecker über den AlarmManager
- `FloatingTimer.kt`: Restzeit über anderen Apps, braucht die Erlaubnis „Über anderen Apps einblenden“
- `AppViewModel.kt`: Zustand und Abläufe

Übungsbilder (`app/src/main/assets/uebungen/`): Everkinetic und Workout Guide (Bryl Lim), CC BY-SA 4.0, bearbeitet. Die App nennt
sie unter Einstellungen, Bildquellen. Das ist Pflicht und muss bleiben.

Schriften: Barlow und Grenze Gotisch, beide unter der SIL Open Font License (`licenses/`).
