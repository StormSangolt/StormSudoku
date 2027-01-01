# StormSudoku

Sudoku for Android, på norsk og engelsk. Vanskelighetsgraden er vindstyrke: sveip fra stille vær til storm, og kartet bak brettet følger med.

## Innhold

- Fem nivåer, gradert etter hvilke teknikker brettet krever. Appen foreslår nivå ut fra de siste rundene dine.
- Fire tips: lite hint, steg for steg-forklaring av teknikken på ditt eget brett, vis tallet (du skriver det inn selv), og sjekk av tall og notater.
- Feil vises med en gang. Etter fire feil velger du å fullføre eller starte på nytt.
- Analyse etter hver runde: poeng og karakter, avspilling med tenketid per rute, hvor du sto fast, og hvilke teknikker du bør øve på.
- Dagens sudoku, 15 teknikker med øvebrett, og statistikk per nivå.

Alt ligger på telefonen. Appen har ingen reklame, konto eller nettilgang.

## Bygging

Åpne prosjektet i Android Studio, eller kjør:

```
./gradlew :app:assembleRelease
```

APK-en havner i `app/build/outputs/apk/release`.

### Signering

Legg `keystore.properties` og `stormsudoku.jks` i prosjektmappen før du bygger. Git ignorerer begge. Uten dem blir APK-en usignert og kan ikke installeres.

Android godtar bare oppdateringer som er signert med samme nøkkel, så ta godt vare på filene. Øk `versionCode` i `app/build.gradle.kts` for hver nye versjon.

## Kode

- `engine`: ren Kotlin uten Android. Løser, brettgenerator, spilltilstand, tips og analyse.
- `app`: grensesnittet i Jetpack Compose.
  - `AppModel`: navigasjon, brett, tips og lagring. `Store` skriver filene.
  - `Round`: alt spilleren kan gjøre på et åpent brett. `PlayScreen` og `PlayPanels` viser det.
  - `BoardView`: tegner brettet i spill, leksjoner og avspilling, ut fra en `BoardLook`.
  - `Guide` og `Words`: gjør steg fra motoren om til forklaringer.

```
./gradlew :engine:test :app:testDebugUnitTest   # tester, skjermbilder i app/build/shots
./gradlew :engine:buildBank -PperLevel=300      # lager nye brett og øvebrett
```

Skriften er Archivo, lisensiert under SIL Open Font License 1.1.
