# Technische Dokumentation – Remote Work Tracker (Android, KMP)

**Version 1.3.5** (versionCode 11) · Stand: Dezember 2026

Diese Dokumentation beschreibt Aufbau, Rechenregeln, Datenmodell, Tests und Build der Android-App. Die Fachlogik
liegt im Kotlin-Multiplatform-Modul `shared/` und folgt denselben Regeln wie die Desktop-App (Python/Flask); die
Oberfläche liegt in `androidApp/`. Die iOS-App nutzt dasselbe `shared/`-Modul, wird hier aber nicht beschrieben.

Alle Beispielwerte sind erfunden.

---

## Inhaltsverzeichnis

1. [Architektur](#1-architektur)
2. [Rechenregeln](#2-rechenregeln)
3. [Datenmodell und gespeicherte Formate](#3-datenmodell-und-gespeicherte-formate)
4. [Repository und Abläufe](#4-repository-und-ablaufe)
5. [Zeitnachweis: Parser und Prüfung](#5-zeitnachweis-parser-und-prufung)
6. [Gleitzeit: Überwachung, Verlauf, Analyse](#6-gleitzeit-uberwachung-verlauf-analyse)
7. [Oberfläche (androidApp)](#7-oberflache-androidapp)
8. [Export, Bericht, Backup](#8-export-bericht-backup)
9. [Tests und Gleichstand mit der Desktop-App](#9-tests-und-gleichstand-mit-der-desktop-app)
10. [Build, CI und Signierung](#10-build-ci-und-signierung)
11. [Datenschutz](#11-datenschutz)
12. [Versionsgeschichte](#12-versionsgeschichte)

---

## 1. Architektur

### 1.1 Technologie

| Bereich | Technik |
|---|---|
| Sprache | Kotlin 1.9.21 (Multiplatform für `shared/`, Android für `androidApp/`) |
| Oberfläche | Jetpack Compose, Material 3 (Compose BOM 2023.10.01) |
| Serialisierung | kotlinx.serialization (JSON) |
| Datum | kotlinx-datetime im gemeinsamen Code, java.time in der App (Core Library Desugaring) |
| PDF lesen | pdfbox-android 2.0.27.0 (Textextraktion) |
| PDF schreiben | `android.graphics.pdf.PdfDocument` |
| Speicherung | `SharedPreferences` (Datei `remote_work_tracker`, Schlüssel `tracker_state`) |
| Build | Gradle 8.11.1 (Wrapper), Android Gradle Plugin 8.9.1, JDK 17 |
| Android | minSdk 24, targetSdk 36, compileSdk 36, applicationId `com.remotework.tracker.android` |

### 1.2 Projektstruktur

```
shared/
  src/commonMain/kotlin/com/remotework/tracker/
    Models.kt              WorkEntry, MonthData, TrackerState, MonthNames, BavarianHolidays
    TimeExact.kt           Rechnen in ganzen Sekunden, Rundung, Grenzentscheidungen
    IndustrialTime.kt      Sekunden-Eingabe, Industriezeit (IZ), Aufteilung
    TrackerCalculations.kt Netto-Zeit, Pausenregeln, Arbeitstage, Soll, Überschneidung
    TrackerRepository.kt   Zustand, Einträge, Import, Monatsabschluss, CSV, Backup
    StatementParser.kt     Nachweis-Text -> Buchungen, Saldo, Tagesdetails
    StatementBatch.kt      Mehrfach-Import: Prüfung je Datei und über alle Dateien (seit 1.3.5)
    StatementCheck.kt      Nachweis-Prüfung (Regeln R1-R8)
    FlexMonitor.kt         Gleitzeit heute, Plan bis Monatsende, Vorschau
    Flextime.kt            Gleitzeit-Verlauf, Status, Empfehlungen, Monatsanalyse
    FinalReport.kt         Abschlussbericht nach Quartalen
  src/androidMain/         LocalStorage (SharedPreferences)
  src/iosMain/             LocalStorage für iOS
  src/commonTest/, src/androidUnitTest/, src/scenarioTest/   Tests
androidApp/
  src/main/kotlin/com/remotework/tracker/android/
    MainActivity.kt        Navigation, Dialoge, Übersetzungen, Import/Export
    Dashboard.kt           Übersicht: Wochenleiste, Kacheln, Ring, Sparkline, offene Punkte
    FlexMonitorCard.kt     Gleitzeit-Überwachung mit Plan
    FlexScreen.kt          Verlauf, Empfehlungen, Monatsanalyse
    StatementCheckUi.kt    Befunde im Import-Dialog und in den Einträgen
    IndustrialTimeUi.kt    IZ-Marken, exakte Dauer, Kopieren
    PdfParser.kt           PDF -> Text (PDFBox) -> shared-Parser; readBatchFile für den Mehrfach-Import
    BatchImportUi.kt       Dialog „Mehrere Nachweise“, Texte der Codes, localizeError (Fehlertexte übersetzt)
    ReportGenerator.kt     PDF-Monatsbericht
    ExportFiles.kt, About.kt, Theme.kt, DesignTokens.kt, Format.kt, InputParsing.kt
  src/test/                JVM-Unit-Tests der Oberfläche
  src/androidTest/         Instrumentierte Tests (Emulator)
tools/check_privacy.py     Datenschutz-Prüfung
tools/make_batch_statements.py, tools/batch_parity_desktop.py   erfundene Nachweise, Desktop-Seite der Parität
```

### 1.3 Prinzip

- **Ein unveränderlicher Zustand:** `TrackerState` ist eine Datenklasse. Jede Aktion des Repositorys liefert einen
  neuen Zustand (`state.copy(...)`) oder einen Fehler (`OperationResult(state, error)`); die Oberfläche hält ihn in
  einem Compose-`mutableStateOf` und speichert ihn mit `saveState`.
- **Reine Funktionen** für alle Rechnungen (`object`s ohne Android-Abhängigkeit), dadurch auf der JVM testbar.
- **Gleiche Regeln wie die Desktop-App:** Rundung, Grenzen, Pausenregeln, Prüfregeln und Texte sind abgeglichen;
  Kommentare im Code verweisen auf die entsprechenden Python-Dateien.

---

## 2. Rechenregeln

### 2.1 Ganze Sekunden

Seit 1.3.1 rechnet die App jede Dauer, Summe und jeden Saldo in ganzen Sekunden (`Long`). Stunden als `Double`
erscheinen nur beim Speichern und Anzeigen.

- Ein gespeicherter Stundenwert wird mit `TimeExact.seconds(h)` auf die nächste Sekunde zurückgeführt; Werte älterer
  Versionen (z. B. 7.833333333333333 für 7:50) kommen exakt zurück.
- Zahlen eines Zeitnachweises haben zwei Nachkommastellen und sind exakt: 0,01 h = 36 s, 41,50 h = 149 400 s
  (`statementSeconds`).
- Netto eines Eintrags (`entryNetSeconds`): die gespeicherten Stunden; stimmen sie auf 18 s mit Start, Ende und Pause
  überein, gilt die exakte Zeit aus Start, Ende und Pause (ältere Einträge wurden gerundet gespeichert).

### 2.2 Rundung

- Gerundet wird **einmal**, erst bei der Ausgabe, und zwar **Hälften von null weg** (`roundHalfAway`; nicht
  „Banker’s Rounding“).
- Stunden mit zwei Nachkommastellen: `centiHours(seconds)` = Anzahl Hundertstelstunden (36 s), aus den exakten
  Sekunden. Beispiel: 28 200 s (7:50) → 783,33 → **7,83**.
- Summen und Quoten werden aus den exakten Sekunden gebildet und dann gerundet, nie aus gerundeten Einzelwerten.
- Quoten in Prozent: Verhältnis der Sekunden, einmal gerundet (`ratioRounded`).

### 2.3 Grenzentscheidungen auf 0,01 h

Alle Grenzen (Remote-Limit von Monat und Quartal, Gleitzeit 35/40/60 h und −40/−60 h) werden auf den Werten
entschieden, wie sie angezeigt werden – zwei Nachkommastellen:

```
centiAbove(value, limit) = centiHours(value) > centiHours(limit)
centiBelow(value, limit) = centiHours(value) < centiHours(limit)
```

Beispiel: 40 h + 12 s ergibt 40,00 → **nicht** über 40 h; 40 h + 18 s ergibt 40,01 → über der Grenze. So stimmen
Anzeige und Bewertung immer überein. Ein Quartal genau am Limit gilt als eingehalten.

### 2.4 Industriezeit und Aufteilung gemischter Tage

`IndustrialTime.entryIz(entry, dayEntries)`:

- Der **früheste Eintrag** eines Tages (`firstOfDay`, frühester Start) trägt den Tageswert: Summe der exakten
  Netto-Sekunden aller Einträge des Tages, einmal gerundet. Weitere Einträge zeigen ihren eigenen Wert.
- Ein Tag ist **gemischt**, wenn er Remote- und Büro-Sekunden hat (ein gemischter Eintrag oder mehrere Einträge).
  Dann gilt:

```
Tag = centiHours(Netto-Sekunden des Tages)
R   = centiHours(Remote-Sekunden des Tages)
B   = Tag − R            (in ganzen Hundertsteln)
```

  Dadurch ist R + B immer exakt der Tageswert; B wird nie separat gerundet.
- Anzeige: `centiText(centi, decimalComma)` („8,26“ deutsch, „8.26“ englisch), `durationText` („8:00:18“).

### 2.5 Eingabeformate

| Feld | Erlaubt | Gespeichert |
|---|---|---|
| Start/Ende | `HH:MM` oder `HH:MM:SS` (streng, `isValidTime`) | `HH:MM`, wenn die Sekunden 0 sind, sonst `HH:MM:SS` (`canonicalTime`) |
| Pause | Minuten `45`, `45,5`, `.5`; `MM:SS` (`45:30`); `H:MM:SS` | `pauseMinutes` = Sekunden / 60 |
| Remote (gemischt) | Dezimalstunden `4,25`; `H:MM` / `H:MM:SS` (`4:15:18`) | `remoteStundenHeute` = Sekunden / 3600, ungerundet |

Zahlen: Ziffern mit höchstens einem `.` oder `,` (`.5` erlaubt; `1e1`, `+5`, `5.` nicht) – dieselbe Regel wie am
Desktop (seit 1.3.3).

### 2.6 Pausen

**Eigene Einträge (Warnung nach Arbeitszeitgesetz)**, auf die Bruttozeit Start–Ende:

| Brutto | Mindestpause |
|---|---|
| ab 6 h | 30 min |
| ab 9 h | 45 min |

Ist die Pause kürzer, wird gespeichert und gewarnt. Hat die Pause Sekunden, zeigt die Warnung sie genau
(`0:29:59h` statt des widersprüchlichen `0,50h < 0,50h`).

**Pausen aus dem Zeitnachweis** (`statementBreakMinutes`, aus echten Nachweisen abgeleitet), für einen Tag mit
`work` Minuten gebuchter Zeit:

| Gebucht | Abzug |
|---|---|
| bis 6:00 | 0 |
| 6:00–6:30 | Zeit über 6:00 (nie unter 6 h netto) |
| 6:30–9:30 | 30 min |
| über 9:30 | bis 45 min (nie unter 9 h netto) |

Lücken zwischen den Buchungen zählen als Pause (überlappende Buchungen bilden keine Lücke, seit 1.3.3). Ausnahme:
eine einzelne Buchung über 6 h behält mindestens 30 min Abzug. `assignStatementBreaks` verteilt den Abzug auf die
längste Buchung (bei Gleichstand die erste); keine Buchung trägt mehr als ihre eigene Länge.

### 2.7 Arbeitstage und Soll

- Arbeitstage: Montag–Freitag ohne bayerische Feiertage (2025–2030 hinterlegt, `BavarianHolidays`).
- Sondertage (`specialDayFactor`): 24.12. Faktor 0, 31.12. Faktor 0,5 – wie das Soll im Zeitnachweis.
- `sollSecondsMonth`: Summe der Tages-Soll-Sekunden, Sondertage auf ganze Sekunden gerundet (gleich auf allen
  Plattformen seit 1.3.3).
- Max. Remote = Soll × Quote, auf die Sekunde (`scalePercent`).
- Eigene Einträge an Samstag, Sonntag und Feiertagen werden abgelehnt (`isValidWorkingDay`); Buchungen aus dem
  Nachweis nicht.

### 2.8 Überschneidung und Nachtarbeit

`checkTimeOverlap` vergleicht sekundengenau: Ende = nächster Start ist erlaubt, eine Sekunde mehr ist eine
Überschneidung. Ende vor Start bedeutet Ende am Folgetag (`spanSeconds`). Start = Ende ist ungültig.

---

## 3. Datenmodell und gespeicherte Formate

### 3.1 TrackerState

```kotlin
data class TrackerState(
    val aktuellerMonat: String,             // deutscher Monatsname, z. B. "November"
    val aktuellesJahr: Int,
    val currentMonthData: MonthData,
    val currentQuartal: String,             // "Q4/2030"
    val dailyRecords: Map<String, List<WorkEntry>> = emptyMap(),   // Schlüssel: ISO-Datum
    val monatlicheHistorie: List<MonthData> = emptyList(),
    val individuelleQuoteProzent: Double = 40.0,
    val sollStundenProTag: Double = 8.0,
    val language: String = "de",
    val darkMode: Boolean = false,          // älteres Feld, abgelöst durch themeMode
    val gleitzeitSaldo: FlexBalance? = null,
    val gleitzeitVerlauf: List<FlexEntry> = emptyList(),
    val flexFreeDays: Map<String, String> = emptyMap(),  // Datum -> flex_day|leave
    val statementChecks: Map<String, MonthCheck> = emptyMap(),    // "YYYY-MM" -> Befunde
    val themeMode: String? = null           // "system" | "light" | "dark"
)
```

### 3.2 WorkEntry

```kotlin
data class WorkEntry(
    val id: String,
    val datum: String,                // "2030-11-21"
    val startTime: String,            // "08:00" oder "07:41:27"
    val endTime: String,
    val pauseMinutes: Double,         // Sekunden / 60, z. B. 30.333333333333332 für 30:20
    val remoteStundenHeute: Double,   // Sekunden / 3600, ungerundet
    val totalStundenHeute: Double,    // Netto in Stunden, ungerundet
    val pauseWarning: String? = null,
    val source: String? = null,       // "pdf_import" für Buchungen aus einem Nachweis
    val location: String? = null,     // "remote" | "office" | "mixed"
    val edited: Boolean = false       // von Hand geänderter Import
)
```

Ohne `location` (ältere Daten) ergibt sich der Ort aus den Remote-Stunden. Einträge mit Sekunden brauchen 1.3.2 oder
neuer; ältere Versionen lesen sie nicht korrekt.

### 3.3 MonthData

`monat`, `jahr`, `individuelleQuote`, `sollStundenGesamt`, `maxRemoteStunden`, `istRemoteStundenLaufend`,
`istArbeitszeitLaufend`, `tatsaechlicheRemoteQuote`, `quartal`. Dient für den laufenden Monat und für jeden Monat der
Historie (mit der Quote, die in diesem Monat galt).

### 3.4 Gleitzeit

- `FlexBalance` (`gleitzeitSaldo`): `previous`, `current`, `total` (Stunden des Nachweises), `year`, `month`,
  `keyDate` (Stichtag), `credited` (ISO-Datum → angerechnete Stunden), `carried` und `carriedUntil` (Beitrag
  abgeschlossener Monate, siehe `FlexMonitor.foldMonth`).
- `FlexEntry` (`gleitzeitVerlauf`): je Monat `jahr`, `monat`, `vorperiode`, `aktuell`, `gesamt` – die Punkte des
  Verlaufs.
- `flexFreeDays`: im Plan markierte Tage, `flex_day` (kostet das Soll) oder `leave` (neutral).

### 3.5 Nachweis-Prüfung

`MonthCheck(keyDate, findings, acknowledged)`; `CheckFinding(date, level: RED|YELLOW, code, textDe, textEn)`;
`acknowledged` enthält Schlüssel `"Datum|Code"`. Bei einem neuen Nachweis desselben Monats werden die Befunde ersetzt;
Bestätigungen bleiben für Befunde, die weiter bestehen.

### 3.6 Speicherung

- `LocalStorage` (`expect/actual`): Android speichert in `SharedPreferences("remote_work_tracker")`, Schlüssel
  `tracker_state`, den ganzen Zustand als JSON (`Json { ignoreUnknownKeys = true; prettyPrint = true }`).
- Zusätzlich wird der zuletzt gewählte Arbeitsort gespeichert (`loadLastLocation`).
- Beim Laden werden fehlende Felder mit Standardwerten gefüllt und Soll/Limit des laufenden Monats neu berechnet
  (`refreshCurrentTarget`).

---

## 4. Repository und Abläufe

`TrackerRepository` bündelt alle Zustandsänderungen:

| Funktion | Zweck |
|---|---|
| `loadState()` / `saveState()` / `clearAll()` | laden, speichern, löschen |
| `addWorkEntry(...)` / `updateEntry(...)` / `deleteEntry(...)` | Einträge mit allen Prüfungen; erledigt passende Befunde |
| `importStatement(state, entries, flexBalance, details)` | Nachweis übernehmen (siehe 4.2) |
| `importBatch(state, reports, confirmed, today)` | Mehrfach-Import der gewählten Monate (siehe 4.4) |
| `acknowledgeFinding` / `unacknowledgeFinding` | Befund geprüft/zurück |
| `recalculateMonthlyTotals` / `calculateMonthData` | Monatswerte aus den Einträgen (Sekunden) |
| `closeSpecificMonth` / `closeMonth` | Monat abschließen, Quote je Quartal |
| `switchToMonth` / `getMonthsFromEntries` | Monatswechsel in der Oberfläche |
| `updateSettings(quote, soll)` | Quote 40–60 %, Soll pro Tag |
| `generateCsv` / `serializeState` / `restoreState` | Export, Backup, Wiederherstellen |
| `clearAllHistory` | „Alles löschen“ |

### 4.1 Eintrag speichern

1. Zeiten streng prüfen, auf die gespeicherte Form bringen; Pause und Remote mit `IndustrialTime` lesen.
2. `isValidWorkingDay`, `checkTimeOverlap`, Start ≠ Ende, Remote ≤ Netto.
3. `calculateNetHours` → Netto in Sekunden und Pausenwarnung.
4. Ort aus der Auswahl: remote = ganzer Tag, office = 0, mixed = eingegebener Anteil.
5. Befunde `INCOMPLETE_BOOKING`, `NO_BOOKING`, `ONLY_MORNING`, `ONLY_AFTERNOON` des Tages gelten als erledigt
   (`FIXED_BY_EDIT`).
6. Monatswerte neu berechnen.

### 4.2 Nachweis importieren

Je Buchung (`importSession`):

- gleiche Buchung (Tag, Start, Ende) eines früheren Imports → wird korrigiert,
- überlappender früherer Import (auch von Hand bearbeitet) → wird ersetzt; bei mehreren der früheste,
- eigener Eintrag mit genau denselben Zeiten → wird übernommen (bestätigt),
- eigener Eintrag mit anderen Zeiten → bleibt; die Buchung wird nicht übernommen, Fehlertext
  „Eigener Eintrag … weicht vom Nachweis … ab – bitte prüfen“ (das gemeinsame Modul liefert den deutschen Text,
  die Oberfläche zeigt ihn über `localizeError` und die Übersetzungstabelle in der App-Sprache, seit 1.3.5),
- im selben Import hinzugefügte Einträge werden nie ersetzt.

Der Gleitzeit-Saldo wird übernommen, wenn der Nachweis nicht älter ist als der gespeicherte (`isNotOlder`). Die
Prüfung (`StatementCheck.check`) läuft immer und blockiert nie. `importStatement` kennt zusätzlich einen Modus
`replaceMonth`, in dem abweichende eigene Einträge den ganzen Monat zurückweisen („Monat nicht übernommen …“); der
Einzel-Import ruft ihn ohne diesen Modus auf, der Mehrfach-Import (4.4) mit.

### 4.3 Monat abschließen und Quote

`closeSpecificMonth` für den angezeigten Monat:

1. Monatswerte (`MonthData`) in die Historie, sortiert (`normalizeHistory`); ein Monat ohne Einträge wird nicht
   aufgenommen; ein bereits vorhandener Monat wird nur aktualisiert.
2. `FlexMonitor.foldMonth`: Beitrag der Tage zur Gleitzeit in `carried` übernehmen, dann die Einträge entfernen.
3. Nur wenn der Monat **neu** in der Historie ist und ein Quartal abschließt: `checkQuarterlyAdjustment`.
   Remote-Sekunden des Quartals über der Summe der Monatslimits (`centiAbove`) → Quote −10 (min. 40), sonst +10
   (max. 60). Start ist die aktuell eingestellte Quote.
4. Folgemonat mit neuem Soll und Limit.

### 4.4 Mehrere Nachweise auf einmal (seit 1.3.5)

Portierung von `services/statement_import.py` der Desktop-App, gleiche Codes und Grenzen (`StatementBatch`):

1. `PdfParser.readBatchFile(uri)` liest Name, Größe und Text (`BatchFile`); keine PDF oder über 10 MB wird nicht
   gelesen.
2. `StatementBatch.analyze(files, state, today)` – höchstens 36 Dateien (`too_many_files`), je Datei `review`:
   Zeitraum aus der Kopfzeile („vom … bis …“/„from … to …“, Ende in einem anderen Monat → `period_multi_month`) oder
   aus `JJJJMMTT` im Dateinamen (Warnung `period_from_filename`); ohne Buchung `parse_failed`; `reviewSessions` prüft
   Monat/Tag in der Zukunft, Datum, Uhrzeit, Ende nach Beginn, Überschneidung je Tag (Fehler) sowie Wochenende/Feiertag
   und über 10 h netto (Warnungen) und zählt Tage, Buchungen und Stunden (Sekunden). Über alle Dateien:
   `duplicate_month`; mit dem Zustand (`stateIssues`): `overlaps_existing`, `has_manual_entries`, `replaces_history`.
   Sortiert nach Monat, Dateien ohne Monat zuletzt.
3. `TrackerRepository.importBatch` – höchstens 120 Monate (`too_many_months`); nach Zeitraum sortiert prüft es jeden
   Monat gegen den Zustand zu diesem Zeitpunkt erneut, Warnungen nur mit Bestätigung (sonst `needs_confirmation`),
   dann `importStatement(..., replaceMonth, details, allowNonWorkingDays = true)`: ganz oder gar nicht, neuerer
   Nachweis ersetzt die früheren Importbuchungen, Saldo des neuesten Nachweises (`isNotOlder`), Prüfung je Monat.
   Die Historie bleibt unverändert (Unterschied zum Desktop, der vergangene Monate in die Historie schreibt).

---

## 5. Zeitnachweis: Parser und Prüfung

### 5.1 Ablauf

```
PDF (Uri)
  --PDFBox PDFTextStripper-->  Text
  --StatementParser.kt-->      ParsedWorkEntry[], FlexBalance, StatementDetails
  --StatementCheck.check-->    CheckFinding[]
```

`PdfParser.kt` (androidApp) liest den Text im Hintergrund (`Dispatchers.IO`); alles Weitere ist reiner Text im
gemeinsamen Modul.

### 5.2 Parser (`StatementParser.kt`)

- **Zeitraum:** Kopfzeile „vom TT.MM.JJJJ bis …“ bzw. „from … to …“; Rückfall auf ein plausibles `JJJJMMTT` im Text.
  Für den Mehrfach-Import gibt es Varianten mit bekanntem Zeitraum (`parse`, `parseDetails`, `parseFlexBalance` mit
  Jahr und Monat).
- **Tageszeilen:** `TT KÜRZEL` mit deutschen (MO DI MI DO FR SA SO) oder englischen (MO TU WE TH FR SA SU) Kürzeln;
  Buchungszeilen („Zeitbuchung“ / „time posting“) mit Kommen–Gehen und dem Arbeitsort (remote oder im Büro).
- **Pausen:** je Tag mit `assignStatementBreaks` (Abschnitt 2.6).
- **Gleitzeit:** „GLZ-Saldo Vorperiode / akt. Periode / Gesamt“ bzw. die englischen Bezeichnungen; deutsches
  Zahlenformat, nachgestelltes Minus.
- **Details für die Prüfung** (`parseDetails`): je Tag Soll, angerechnete und gebuchte Stunden, Abwesenheiten,
  unvollständige Buchungen (nur Kommen oder nur Gehen), nicht lesbare Buchungszeilen; dazu die Meldungen und der
  Stichtag.

### 5.3 Prüfregeln (`StatementCheck.kt`)

Arbeitstag = Tag mit Soll > 0. Ein Befund je (Datum, Code), sortiert nach Datum, rot vor gelb.

| Regel | Code | Stufe | Erkennung |
|---|---|---|---|
| R1 | `INCOMPLETE_BOOKING` | rot | Buchung mit nur Kommen oder nur Gehen |
| R2 | `SYSTEM_MESSAGE` | rot | Meldung „Gehen nicht abgegrenzt“ (jeder Tag) oder „Mitarbeiter nicht anwesend“ (Arbeitstag ohne Abwesenheit), deutsch oder englisch |
| R3 | `NO_BOOKING` | rot | Arbeitstag ohne Buchung und ohne Abwesenheit |
| R4 | `ONLY_MORNING` / `ONLY_AFTERNOON` | rot | alle Buchungen enden bis 13:00 bzw. beginnen ab 12:00, keine Abwesenheit |
| R5 | `AUTO_DELIMITED` | gelb | Meldung „Paar automatisch abgegrenzt“ |
| R6 | `LONG_GAP` | gelb | Lücke über 90 min zwischen zwei Buchungen |
| R7 | `UNREAD_LINE` | rot | Buchungszeile nicht lesbar |
| R8 | `HOURS_MISMATCH` | gelb | gebuchte Stunden weichen um mehr als 0,1 h von der Stundenspalte ab (nicht an Urlaubstagen) |

Die Schwellen stehen in `CheckSettings` (13:00, 12:00, 90 min, 0,1 h); die Muster der Meldungen sind dieselben wie
am Desktop (ohne Groß-/Kleinschreibung, beliebige Leerzeichen).

---

## 6. Gleitzeit: Überwachung, Verlauf, Analyse

### 6.1 FlexMonitor.compute

Saldo heute (`current`) in Sekunden:

```
Stand des Nachweises am Stichtag
+ carried (abgeschlossene Monate)
+ Σ Tage nach dem Stichtag mit Einträgen: min(Netto, 10 h) − Soll des Tages
+ Σ von Hand geänderte Tage bis zum Stichtag: Netto − im Nachweis angerechnet
− Σ Soll der Gleittage nach dem Stichtag und vor heute
```

Arbeitstage nach dem Stichtag ohne Eintrag werden nicht gezählt, sondern als „noch nicht erfasst“ gemeldet. Ist der
Stichtag älter als 31 Tage, kommt der Hinweis auf einen aktuellen Nachweis.

**Plan:** Saldo am Monatsende, wenn jeder offene Arbeitstag genau mit Soll gearbeitet wird, minus geplante Gleittage.
Der Rest bis 40 h wird auf die offenen Tage verteilt (höchstens 10 h netto je Tag). „Spätestens gehen“ =
üblicher Beginn (Median der letzten 10 Arbeitstage, sonst 08:00) + Netto + Pausenabzug des Zeitsystems
(`latestEndSeconds`). Die Zahl nötiger Gleittage richtet sich nach dem echten Soll der offenen Tage (seit 1.3.3).
Unter −40 h: fehlende Stunden insgesamt und je offenem Arbeitstag.

**Vorschau** (`previewEntry`): Saldo nach dem geplanten Eintrag; `needsConfirmation` fragt nach, wenn er dadurch
über 40 h steigt.

### 6.2 Grenzen (`Flextime`)

| Konstante | Wert | Bedeutung |
|---|---|---|
| `WARN_FROM` | 35 h | gelb ab hier |
| `LIMIT` | 40 h | rot darüber; Vorgesetzten informieren |
| `CAP_LIMIT` | 60 h | darüber wird am Monatsende gekappt |
| `NEG_YELLOW` / `NEG_RED` | −40 h / −60 h | gelb / rot im Minus |
| `TARGET_BUFFER` | 30 h | Ziel der Empfehlungen |
| `LONG_DAY_HOURS` | 10 h | langer Tag |

`Flextime.status(balance)` entscheidet mit `centiAbove`/`centiBelow` (Abschnitt 2.3).

### 6.3 Verlauf, Empfehlungen, Monatsanalyse

- **Verlauf:** `gleitzeitVerlauf`, je Monat ein Punkt aus dem Nachweis; ein älterer Nachweis bekommt seinen Punkt,
  ersetzt aber nie den aktuellen Saldo. Fehlende Monate gestrichelt.
- **Empfehlungen** (`AdviceCode`, Priorität HIGH/MEDIUM/INFO): Kappung über 60 h, Abbau unter 30 h mit Gleittagen
  oder kürzeren Tagen, Trend (Ø der letzten 3 Monate), lange Tage, Arbeit vor 06:00/nach 20:00, Wochenende/Feiertag,
  negativer Saldo.
- **Monatsanalyse** (`MonthAnalysis`): Tage (Netto, Soll, Δ, laufender Saldo, Kennzeichen), Wochen, Summen; Tage auf
  0,01 h wie im Nachweis, sodass ein übereinstimmender Monat die Differenz 0,00 zeigt.

---

## 7. Oberfläche (androidApp)

### 7.1 Navigation

`MainActivity` enthält einen `Scaffold` mit Kopfzeile (Monat, ‹ ›, ⋮) und `NavigationBar` mit vier Tabs:

| Tab | Inhalt |
|---|---|
| Übersicht (`TAB_OVERVIEW`) | `WeekStrip`, `FlexTile` (Sparkline), `QuotaTile` (`QuotaRing`), `DashboardStats`, `OpenPointCard`, `RecentEntryRow` |
| Einträge (`TAB_ENTRIES`) | `WorkEntryCard`, `PlaceholderDayCard` (Befund ohne Eintrag), „Monat abschließen“ |
| Verlauf (`TAB_TREND`) | `FlexMonitorCard`, `flexTrendItems` (Diagramm, Status, Empfehlungen, Monatsanalyse) |
| Berichte (`TAB_REPORTS`) | `MonthOverviewCard`, `RemoteProgressCard`, `QuickStatsRow`, `MonthExportCard`, `HistoryCard`, Abschlussbericht |

Das Übersicht-Symbol ist seit 1.3.4 ein Raster aus vier gleichen Quadraten (`AppIcons.Overview`), wie in der
Seitenleiste der Desktop-App; `OverviewIconTest` sichert das ab.

Das Menü ⋮ enthält PDF importieren, Mehrere Nachweise importieren (Dateiauswahl mit Mehrfachauswahl,
`ActivityResultContracts.OpenMultipleDocuments`, Dialog `BatchImportDialog`: Karte je Datei mit Status als Text,
Auswahl als Kontrollkästchen mit Rolle `Checkbox` und 48 dp Höhe), CSV/PDF exportieren, Backup erstellen, Wiederherstellen, Einstellungen,
Sprachwechsel und Über die App. Die Einstellungen sind ein `ModalBottomSheet` (Quote-Schieber 40–60 in 5er-Schritten,
Soll pro Tag, Darstellung, Über die App, Gefahrenzone „Alles löschen“).

### 7.2 Texte und Darstellung

- Übersetzungen: Tabelle `translations` in `MainActivity.kt` (Deutsch/Englisch), Zugriff `t("key", lang)`;
  `TranslationsTest` prüft, dass beide Sprachen dieselben Schlüssel haben. Fehlertexte aus dem gemeinsamen Modul
  (Import, Eintrag, PDF-Lesefehler) kommen auf Deutsch und werden mit `localizeError` über die Tabelle übersetzt.
- Zahlen in der App-Sprache (Komma/Punkt), Monatsnamen gespeichert auf Deutsch, angezeigt übersetzt.
- `Theme.kt`: Material-3-Farben, `ThemeModes` system/light/dark; `DesignTokens.kt`: Abstände, Mindesthöhe der Knöpfe.
- Barrierefreiheit: Inhaltsbeschreibungen für Ring, Sparkline, Tage der Wochenleiste und IZ-Marken („Industriezeit
  8,26 kopieren“).

### 7.3 Ampeln

- Quote: `remainingLevel` – Spielraum < 0 rot, < 10 h gelb, sonst grün.
- Gleitzeit: `Flextime.status` (Abschnitt 6.2).
- Wochenleiste: `dayDot` – rot/gelb bei offenen Befunden, sonst Ort des Tages, leer oder zukünftig.

---

## 8. Export, Bericht, Backup

### 8.1 CSV

`generateCsv` – Kopfzeile `Datum,Start,Ende,Pause (min),Remote (h),Gesamt (h)`, eine Zeile je Eintrag, nach Datum:

```
2030-11-20,08:00,16:30,30,3.52,8.00
2030-11-21,07:41:27,16:11:45,30:20,0.00,8.00
```

- Pause: ganze Minuten als Zahl (`30`), mit Sekunden als `M:SS` (`30:20`) (`pauseFieldText`, seit 1.3.3).
- Stunden: aus den exakten Sekunden auf 2 Nachkommastellen gerundet und immer mit 2 Stellen geschrieben (`8.00`,
  `4.26`, `0.00`; seit 1.3.5, vorher `8.0`).
- Datei `Export_<Monat>_<Jahr>.csv` im Cache-Ordner `cache/shared`, geteilt über `FileProvider` und das
  Teilen-Menü; ältere Exporte werden bei jedem Export gelöscht.

### 8.2 PDF-Monatsbericht

`ReportGenerator` zeichnet mit `PdfDocument` (A4): Titel, Kennzahlen (Soll, Ist, Ist Remote, Max Remote, Quote),
Tabelle aller Einträge (Datum, Start, Ende, Pause, Remote, Gesamt) mit automatischem Seitenumbruch und den Abschnitt
„Offene Punkte im Nachweis“ (offene Befunde des Monats). Remote-Stunden werden wie auf dem Bildschirm gerundet.
Dateiname `Monatsbericht_<Monat>_<Jahr>.pdf` bzw. `Monthly_report_…`.

### 8.3 Backup und Wiederherstellen

- Backup: `serializeState` → `Backup_<Monat>_<Jahr>.json` (eigenes Format der KMP-App, Feldnamen wie in
  `TrackerState`).
- Wiederherstellen: Datei höchstens 5 MB; `deserializeState` und `validateState`; der Gleitzeit-Verlauf wird
  normalisiert, unplausible Saldo-Zahlen werden verworfen; danach Monatswerte neu berechnet. Die Oberfläche fragt
  vor dem Ersetzen nach.

---

## 9. Tests und Gleichstand mit der Desktop-App

### 9.1 Ausführen

```bash
./gradlew :shared:testDebugUnitTest :androidApp:testDebugUnitTest   # JVM, ohne Emulator
./gradlew :androidApp:connectedDebugAndroidTest                     # Emulator oder Gerät
```

Zum Release 1.3.5 liefen 777 Tests grün (1.3.0: 588, 1.3.1: 651, 1.3.2: 701, 1.3.3: 747, 1.3.4: 749).

### 9.2 Testgruppen

| Ort | Beispiele | Inhalt |
|---|---|---|
| `shared/src/commonTest` | `ExactTimeTest`, `LimitDecisionTest`, `IndustrialTimeTest`, `StatementCheckTest`, `FlexMonitorTest`, `DeepMathTest`, `RoundingParityTest`, `BreakWarningSecondsTest` | reine Rechenregeln, Grenzfälle |
| `shared/src/androidUnitTest` | `TrackerRepositoryTest`, `SecondsEntryTest`, `NewerStatementOverOlderDataTest`, `MonthScenarioTest`, `DeepMathParityExportTest`, `StatementBatchTest`, `StatementBatchParityTest` | Repository mit simuliertem Speicher |
| `shared/src/scenarioTest` | `MonthScenarios.kt` | Monatsszenarien Dezember 2026 (erfundene Werte), auch im Emulator genutzt |
| `androidApp/src/test` | `DashboardTest`, `TranslationsTest`, `ScenarioParityTest`, `OverviewIconTest`, `StatementImportMessageTest`, `BatchImportTextsTest` | Texte und reine UI-Logik |
| `androidApp/src/androidTest` | `MainActivityUiTest`, `FlexMonitorInstrumentedTest`, `MonthScenarioInstrumentedTest`, `StatementCheckUiInstrumentedTest`, `BatchImportDialogInstrumentedTest` | Oberfläche im Emulator |

Tests mit echten Nachweisen liegen nicht im Repository und überspringen sich ohne Dateien. Jeder gefundene Fehler
bekommt Szenario- und Grenzfalltests.

### 9.3 Gleichstand (Parität)

- **Rundung und Rechnung:** gleiche Funktionen wie `services/timeexact.py` der Desktop-App; `RoundingParityTest`.
- **Mathematik-Schnappschuss:** `DeepMathParityExportTest` schreibt mit `RW_MATH_PARITY_OUT` dasselbe JSON-Schema wie
  der Desktop-Test `tests/test_deep_math.py`; beide Dateien werden verglichen.
- **Vektoren der Sekunden-Eingabe (1.3.2):** 17 Testfälle liefern auf beiden Plattformen identische Werte (Netto,
  Remote, IZ, Aufteilung, Pausenwarnung).
- **Monatsszenarien (1.3.3):** `MonthScenarios.kt` ↔ `tests/test_month_scenarios_132.py`, auf Bildschirmebene durch
  `ScenarioParityTest` (Spielraum, Monatsbericht, Pausenwarnung mit Sekunden).
- **Mehrfach-Import (1.3.5):** `tools/make_batch_statements.py` erzeugt erfundene Nachweise (zwei Stapel, Text und
  PDF), `tools/batch_parity_desktop.py` schickt die PDFs durch den Desktop-Mehrfach-Import (Flask-Testclient,
  `RW_DATA_FILE`, Uhr eingefroren) und schreibt JSON; `StatementBatchParityTest` schickt die Texte durch
  `StatementBatch`/`importBatch` und vergleicht mit diesem JSON (`resources/batch/expected-desktop.json`): Einträge,
  Saldo, Verlauf, Prüfung je Monat, Bericht je Datei, Ergebnis je Monat. Einziger gewollter Unterschied:
  `replaces_history` (der Desktop schreibt vergangene Monate in die Historie).

---

## 10. Build, CI und Signierung

### 10.1 Lokal

```bash
./gradlew :androidApp:assembleDebug      # -> build/outputs/apk/debug/
./gradlew :androidApp:installDebug       # auf Gerät/Emulator
./gradlew :androidApp:assembleRelease    # Release-APK
./gradlew :androidApp:bundleRelease      # App Bundle (AAB)
```

Das Android-SDK wird über `ANDROID_HOME` oder eine nicht versionierte `local.properties` (`sdk.dir=…`) gefunden.

### 10.2 Release-Signierung

Liegt im Projektordner eine nicht versionierte `keystore.properties` mit `storeFile`, `storePassword`, `keyAlias`,
`keyPassword`, wird der Release-Build damit signiert (Signatur-Konfiguration `upload`); sonst bleibt er unsigniert.
Die GitHub-Releases enthalten die Debug-APK (`RemoteWorkTracker-<Version>-debug.apk`) mit `SHA256SUMS.txt`.

### 10.3 CI

Workflow `.github/workflows/android-build.yml` („Android Build“) bei jedem Push:

1. Datenschutz-Prüfung `python tools/check_privacy.py`,
2. JDK 17, Gradle-Cache,
3. `./gradlew :shared:testDebugUnitTest :androidApp:testDebugUnitTest`,
4. `./gradlew :androidApp:assembleDebug`, APK als Artefakt `android-debug-apk`.

### 10.4 Version

`versionName`/`versionCode` in `androidApp/build.gradle.kts` (1.3.5 / 11). Der Dialog „Über die App“ zeigt die
Version aus dem Build.

---

## 11. Datenschutz

- Keine Internet-Berechtigung, keine Analyse- oder Werbebibliotheken; alle Daten bleiben in der App.
- Exporte liegen nur kurz im Cache und werden beim nächsten Export gelöscht; geteilt wird nur, was der Nutzer im
  Teilen-Menü auswählt.
- Im Repository dürfen keine Zeitnachweise, Backups, Screenshots mit echten Daten oder persönlichen Adressen liegen;
  `tools/check_privacy.py` prüft das vor jedem Push und in der CI. Bilder sind nur als erfundene Demo-Screenshots
  erlaubt.

---

## 12. Versionsgeschichte

| Version | versionCode | Datum | Inhalt |
|---|---|---|---|
| 1.0 | 1 | März 2026 | Erste KMP-Version: Erfassung, Remote-Quote, Pausenregeln, Feiertage, PDF-Import, CSV/PDF, Backup |
| 1.1.0 | 1 | 03.11.2026 | Erste Debug-APK über GitHub Actions (in der App noch versionName 1.0) |
| 1.1.1 | 3 | 04.11.2026 | Pausenregel des Nachweises (einzelne Buchung über 6 h behält die Mindestpause), Target-API 36, optionale Release-Signierung |
| 1.2.0 | 4 | 30.11.2026 | Gleitzeit-Überwachung mit Grenze 40 h, Plan bis Monatsende, Arbeitsort je Eintrag, Vorschau, Monatsnamen und Bericht in der App-Sprache |
| 1.2.1 | 5 | 01.12.2026 | Neuerer Nachweis ersetzt korrigierte Buchungen; eigene Einträge mit gleichen Zeiten werden bestätigt |
| 1.3.0 | 6 | 04.12.2026 | Nachweis-Prüfung (rot/gelb), neues Design mit unterer Navigation, Darstellung System/Hell/Dunkel, „Über die App“, Quartalsbericht ohne Umbruch der Prozentzahl |
| 1.3.1 | 7 | 04.12.2026 | Rechnen in ganzen Sekunden, Grenzen auf 2 Nachkommastellen, Monatsanalyse auf 0,01 h; Korrekturen (Quartal genau am Limit, „spätestens gehen“, Rundung 1,25 → 1,3) |
| 1.3.2 | 8 | 06.12.2026 | Eingabe auf die Sekunde (`HH:MM:SS`, Pause `45:30`, Remote `4:15:18`), Industriezeit je Tag mit ⏱ und Aufteilung 🏠/🏢, Kopieren per Tippen |
| 1.3.3 | 9 | 06.12.2026 | CSV-Pause `30:20`, Pausenwarnung mit Sekunden, Spielraum aus angezeigten Werten, Gleittage-Plan nach echtem Soll, überlappende Buchungen ohne Lücke, einheitliche Zahleneingabe |
| 1.3.4 | 10 | 06.12.2026 | Neutrales Übersicht-Symbol (2×2-Raster), README-Bilder erneuert |
| 1.3.5 | 11 | 06.12.2026 | Mehrere Nachweise auf einmal importieren (wie Desktop), Import-Fehlertexte in der App-Sprache, CSV-Stunden mit 2 Nachkommastellen |

Gespeicherte Daten und Backups sind zwischen 1.3.x kompatibel; Einträge mit Sekunden brauchen 1.3.2 oder neuer.
