# Technical Documentation – Remote Work Tracker (Android, KMP)

**Version 1.3.5** (versionCode 11) · December 2026

This document describes the structure, calculation rules, data model, tests and build of the Android app. The
business logic lives in the Kotlin Multiplatform module `shared/` and follows the same rules as the desktop app
(Python/Flask); the user interface lives in `androidApp/`. The iOS app uses the same `shared/` module but is not
covered here.

All example values are invented.

---

## Contents

1. [Architecture](#1-architecture)
2. [Calculation rules](#2-calculation-rules)
3. [Data model and stored formats](#3-data-model-and-stored-formats)
4. [Repository and flows](#4-repository-and-flows)
5. [Time statement: parser and check](#5-time-statement-parser-and-check)
6. [Flextime: monitor, trend, analysis](#6-flextime-monitor-trend-analysis)
7. [User interface (androidApp)](#7-user-interface-androidapp)
8. [Export, report, backup](#8-export-report-backup)
9. [Tests and parity with the desktop app](#9-tests-and-parity-with-the-desktop-app)
10. [Build, CI and signing](#10-build-ci-and-signing)
11. [Privacy](#11-privacy)
12. [Version history](#12-version-history)

---

## 1. Architecture

### 1.1 Technology

| Area | Technology |
|---|---|
| Language | Kotlin 1.9.21 (Multiplatform for `shared/`, Android for `androidApp/`) |
| User interface | Jetpack Compose, Material 3 (Compose BOM 2023.10.01) |
| Serialisation | kotlinx.serialization (JSON) |
| Dates | kotlinx-datetime in shared code, java.time in the app (core library desugaring) |
| Reading PDF | pdfbox-android 2.0.27.0 (text extraction) |
| Writing PDF | `android.graphics.pdf.PdfDocument` |
| Storage | `SharedPreferences` (file `remote_work_tracker`, key `tracker_state`) |
| Build | Gradle 8.11.1 (wrapper), Android Gradle Plugin 8.9.1, JDK 17 |
| Android | minSdk 24, targetSdk 36, compileSdk 36, applicationId `com.remotework.tracker.android` |

### 1.2 Project structure

```
shared/
  src/commonMain/kotlin/com/remotework/tracker/
    Models.kt              WorkEntry, MonthData, TrackerState, MonthNames, BavarianHolidays
    TimeExact.kt           arithmetic in whole seconds, rounding, limit decisions
    IndustrialTime.kt      seconds input, decimal hours (IZ), split
    TrackerCalculations.kt net time, break rules, working days, target, overlap
    TrackerRepository.kt   state, entries, import, closing a month, CSV, backup
    StatementParser.kt     statement text -> bookings, balance, day details
    StatementBatch.kt      batch import: checks per file and across the files (since 1.3.5)
    StatementCheck.kt      statement check (rules R1-R8)
    FlexMonitor.kt         flextime today, plan to the end of the month, preview
    Flextime.kt            flextime trend, status, recommendations, month analysis
    FinalReport.kt         final report by quarter
  src/androidMain/         LocalStorage (SharedPreferences)
  src/iosMain/             LocalStorage for iOS
  src/commonTest/, src/androidUnitTest/, src/scenarioTest/   tests
androidApp/
  src/main/kotlin/com/remotework/tracker/android/
    MainActivity.kt        navigation, dialogs, translations (t("…")), import/export flows
    Dashboard.kt           overview: week strip, tiles, ring, sparkline, open points
    FlexMonitorCard.kt     flextime monitor with plan
    FlexScreen.kt          trend, recommendations, month analysis
    StatementCheckUi.kt    findings in the import dialog and in the entries
    IndustrialTimeUi.kt    decimal-hour pills, exact duration, copying
    PdfParser.kt           PDF -> text (PDFBox) -> shared parser; readBatchFile for the batch import
    BatchImportUi.kt       dialog "Several statements", texts of the codes, localizeError (error texts translated)
    ReportGenerator.kt     PDF monthly report
    ExportFiles.kt, About.kt, Theme.kt, DesignTokens.kt, Format.kt, InputParsing.kt
  src/test/                JVM unit tests of the UI layer
  src/androidTest/         instrumented tests (emulator)
tools/check_privacy.py     privacy guard
tools/make_batch_statements.py, tools/batch_parity_desktop.py   invented statements, desktop side of the parity
```

### 1.3 Principles

- **One immutable state:** `TrackerState` is a data class. Every repository action returns a new state
  (`state.copy(...)`) or an error (`OperationResult(state, error)`); the UI keeps it in a Compose `mutableStateOf`
  and stores it with `saveState`.
- **Pure functions** for all calculations (`object`s without Android dependencies), so they can be tested on the JVM.
- **Same rules as the desktop app:** rounding, limits, break rules, check rules and texts are aligned; comments in
  the code point to the matching Python files.

---

## 2. Calculation rules

### 2.1 Whole seconds

Since 1.3.1 the app computes every duration, total and balance in whole seconds (`Long`). Hours as `Double` only
appear when storing and showing values.

- A stored hour value is turned back into seconds with `TimeExact.seconds(h)` (nearest second); values of older
  versions (e.g. 7.833333333333333 for 7:50) come back exactly.
- Figures of a time statement have two decimals and are exact: 0.01 h = 36 s, 41.50 h = 149,400 s
  (`statementSeconds`).
- Net time of an entry (`entryNetSeconds`): the stored hours; when they agree with start, end and break within
  18 s, the exact time of start, end and break is used (older entries were stored rounded).

### 2.2 Rounding

- Values are rounded **once**, only for the output, **halves away from zero** (`roundHalfAway`; not banker's
  rounding).
- Hours with two decimals: `centiHours(seconds)` = number of hundredths of an hour (36 s), from the exact seconds.
  Example: 28,200 s (7:50) → 783.33 → **7.83**.
- Totals and quotas are built from the exact seconds and then rounded, never from rounded single values.
- Percentages: ratio of the seconds, rounded once (`ratioRounded`).

### 2.3 Limit decisions at 0.01 h

Every limit (monthly and quarterly remote limit, flextime 35/40/60 h and −40/−60 h) is decided on the values as they
are shown – two decimals:

```
centiAbove(value, limit) = centiHours(value) > centiHours(limit)
centiBelow(value, limit) = centiHours(value) < centiHours(limit)
```

Example: 40 h + 12 s shows 40.00 → **not** above 40 h; 40 h + 18 s shows 40.01 → above the limit. Screen and rating
always agree. A quarter exactly at its limit counts as kept.

### 2.4 Decimal hours and the split of mixed days

`IndustrialTime.entryIz(entry, dayEntries)`:

- The **earliest entry** of a day (`firstOfDay`, earliest start) carries the day value: the total of the exact net
  seconds of all entries of the day, rounded once. Further entries show their own value.
- A day is **mixed** when it has remote and office seconds (one mixed entry or several entries). Then:

```
day = centiHours(net seconds of the day)
R   = centiHours(remote seconds of the day)
B   = day − R            (in whole hundredths)
```

  So R + B is always exactly the day value; B is never rounded on its own.
- Display: `centiText(centi, decimalComma)` ("8,26" German, "8.26" English), `durationText` ("8:00:18").

### 2.5 Input formats

| Field | Accepted | Stored |
|---|---|---|
| Start/end | `HH:MM` or `HH:MM:SS` (strict, `isValidTime`) | `HH:MM` when the seconds are 0, otherwise `HH:MM:SS` (`canonicalTime`) |
| Break | minutes `45`, `45,5`, `.5`; `MM:SS` (`45:30`); `H:MM:SS` | `pauseMinutes` = seconds / 60 |
| Remote (mixed) | decimal hours `4,25`; `H:MM` / `H:MM:SS` (`4:15:18`) | `remoteStundenHeute` = seconds / 3600, unrounded |

Numbers: digits with at most one `.` or `,` (`.5` allowed; `1e1`, `+5`, `5.` not) – the same rule as on the desktop
(since 1.3.3).

### 2.6 Breaks

**Own entries (warning under the German Working Hours Act)**, based on the gross time start–end:

| Gross | Minimum break |
|---|---|
| from 6 h | 30 min |
| from 9 h | 45 min |

A shorter break is saved with a warning. A break with seconds is shown exactly in the warning (`0:29:59h` instead of
the contradictory `0.50h < 0.50h`).

**Breaks of the time statement** (`statementBreakMinutes`, derived from real statements), for a day with `work`
minutes of booked time:

| Booked | Deduction |
|---|---|
| up to 6:00 | 0 |
| 6:00–6:30 | time above 6:00 (never below 6 h net) |
| 6:30–9:30 | 30 min |
| above 9:30 | up to 45 min (never below 9 h net) |

Gaps between the bookings count as break (overlapping bookings form no gap, since 1.3.3). Exception: a single booking
longer than 6 h keeps a deduction of at least 30 min. `assignStatementBreaks` puts the deduction on the longest
booking (the first on ties); no booking carries more than its own length.

### 2.7 Working days and target

- Working days: Monday to Friday without Bavarian public holidays (2025–2030 built in, `BavarianHolidays`).
- Special days (`specialDayFactor`): 24 December factor 0, 31 December factor 0.5 – like the target in the time
  statement.
- `sollSecondsMonth`: total of the daily target seconds, special days rounded to whole seconds (the same on all
  platforms since 1.3.3).
- Max remote = target × quota, to the second (`scalePercent`).
- Own entries on Saturday, Sunday and holidays are rejected (`isValidWorkingDay`); bookings of a statement are not.

### 2.8 Overlap and night work

`checkTimeOverlap` compares to the second: end = next start is fine, one second more is an overlap. An end before the
start means the end is on the next day (`spanSeconds`). Start = end is invalid.

---

## 3. Data model and stored formats

### 3.1 TrackerState

```kotlin
data class TrackerState(
    val aktuellerMonat: String,             // German month name, e.g. "November"
    val aktuellesJahr: Int,
    val currentMonthData: MonthData,
    val currentQuartal: String,             // "Q4/2030"
    val dailyRecords: Map<String, List<WorkEntry>> = emptyMap(),   // key: ISO date
    val monatlicheHistorie: List<MonthData> = emptyList(),
    val individuelleQuoteProzent: Double = 40.0,
    val sollStundenProTag: Double = 8.0,
    val language: String = "de",
    val darkMode: Boolean = false,          // older field, replaced by themeMode
    val gleitzeitSaldo: FlexBalance? = null,
    val gleitzeitVerlauf: List<FlexEntry> = emptyList(),
    val flexFreeDays: Map<String, String> = emptyMap(),  // date -> flex_day|leave
    val statementChecks: Map<String, MonthCheck> = emptyMap(),    // "YYYY-MM" -> findings
    val themeMode: String? = null           // "system" | "light" | "dark"
)
```

### 3.2 WorkEntry

```kotlin
data class WorkEntry(
    val id: String,
    val datum: String,                // "2030-11-21"
    val startTime: String,            // "08:00" or "07:41:27"
    val endTime: String,
    val pauseMinutes: Double,         // seconds / 60, e.g. 30.333333333333332 for 30:20
    val remoteStundenHeute: Double,   // seconds / 3600, unrounded
    val totalStundenHeute: Double,    // net hours, unrounded
    val pauseWarning: String? = null,
    val source: String? = null,       // "pdf_import" for bookings of a statement
    val location: String? = null,     // "remote" | "office" | "mixed"
    val edited: Boolean = false       // an import changed by hand
)
```

Without `location` (older data) the place follows from the remote hours. Entries with seconds need 1.3.2 or newer;
older versions do not read them correctly.

### 3.3 MonthData

`monat`, `jahr`, `individuelleQuote`, `sollStundenGesamt`, `maxRemoteStunden`, `istRemoteStundenLaufend`,
`istArbeitszeitLaufend`, `tatsaechlicheRemoteQuote`, `quartal`. Used for the current month and for every month of
the history (with the quota that applied in that month).

### 3.4 Flextime

- `FlexBalance` (`gleitzeitSaldo`): `previous`, `current`, `total` (hours of the statement), `year`, `month`,
  `keyDate`, `credited` (ISO date → credited hours), `carried` and `carriedUntil` (what closed months contributed, see
  `FlexMonitor.foldMonth`).
- `FlexEntry` (`gleitzeitVerlauf`): per month `jahr`, `monat`, `vorperiode`, `aktuell`, `gesamt` – the points of the
  trend.
- `flexFreeDays`: days marked in the plan, `flex_day` (costs the target) or `leave` (neutral).

### 3.5 Statement check

`MonthCheck(keyDate, findings, acknowledged)`; `CheckFinding(date, level: RED|YELLOW, code, textDe, textEn)`;
`acknowledged` holds keys `"date|code"`. A new statement of the same month replaces the findings; acknowledgements
stay for findings that are still there.

### 3.6 Storage

- `LocalStorage` (`expect/actual`): Android stores in `SharedPreferences("remote_work_tracker")`, key `tracker_state`,
  the whole state as JSON (`Json { ignoreUnknownKeys = true; prettyPrint = true }`).
- The last chosen work location is stored as well (`loadLastLocation`).
- On loading, missing fields get their defaults and the target/limit of the current month are recomputed
  (`refreshCurrentTarget`).

---

## 4. Repository and flows

`TrackerRepository` holds every change of the state:

| Function | Purpose |
|---|---|
| `loadState()` / `saveState()` / `clearAll()` | load, save, delete |
| `addWorkEntry(...)` / `updateEntry(...)` / `deleteEntry(...)` | entries with all checks; settles matching findings |
| `importStatement(state, entries, flexBalance, details)` | take over a statement (see 4.2) |
| `importBatch(state, reports, confirmed, today)` | batch import of the chosen months (see 4.4) |
| `acknowledgeFinding` / `unacknowledgeFinding` | finding checked / back |
| `recalculateMonthlyTotals` / `calculateMonthData` | monthly numbers from the entries (seconds) |
| `closeSpecificMonth` / `closeMonth` | close a month, quota per quarter |
| `switchToMonth` / `getMonthsFromEntries` | month change in the UI |
| `updateSettings(quote, soll)` | quota 40–60 %, target per day |
| `generateCsv` / `serializeState` / `restoreState` | export, backup, restore |
| `clearAllHistory` | "Clear All" |

### 4.1 Saving an entry

1. Check the times strictly and bring them to the stored form; read break and remote with `IndustrialTime`.
2. `isValidWorkingDay`, `checkTimeOverlap`, start ≠ end, remote ≤ net.
3. `calculateNetHours` → net seconds and break warning.
4. Place from the choice: remote = whole day, office = 0, mixed = the part entered.
5. The findings `INCOMPLETE_BOOKING`, `NO_BOOKING`, `ONLY_MORNING`, `ONLY_AFTERNOON` of the day count as settled
   (`FIXED_BY_EDIT`).
6. Recompute the monthly numbers.

### 4.2 Importing a statement

Per booking (`importSession`):

- the same booking (day, start, end) of an earlier import → corrected,
- an overlapping earlier import (edited by hand or not) → replaced; with several, the earliest,
- an own entry with exactly the same times → taken over (confirmed),
- an own entry with other times → kept; the booking is not taken over, error text
  "Eigener Eintrag … weicht vom Nachweis … ab – bitte prüfen" (the shared module returns the German text, the UI
  shows it in the app language through `localizeError` and the translation table, since 1.3.5: "Own entry … differs
  from the statement … – please check"),
- entries added by the same import are never replaced.

The flextime balance is taken over when the statement is not older than the stored one (`isNotOlder`). The check
(`StatementCheck.check`) always runs and never blocks. `importStatement` also has a `replaceMonth` mode in which
differing own entries reject the whole month ("Month not taken over …"); the single import calls it without this
mode, the batch import (4.4) with it.

### 4.3 Closing a month and the quota

`closeSpecificMonth` for the month shown:

1. Month numbers (`MonthData`) into the history, sorted (`normalizeHistory`); a month without entries is not added;
   a month already there is only refreshed.
2. `FlexMonitor.foldMonth`: move the days' contribution to the flextime into `carried`, then remove the entries.
3. Only when the month is **new** in the history and ends a quarter: `checkQuarterlyAdjustment`. Remote seconds of
   the quarter above the sum of the monthly limits (`centiAbove`) → quota −10 (min. 40), otherwise +10 (max. 60).
   It starts from the quota currently set.
4. Next month with new target and limit.

### 4.4 Several statements at once (since 1.3.5)

Port of `services/statement_import.py` of the desktop app, the same codes and limits (`StatementBatch`):

1. `PdfParser.readBatchFile(uri)` reads name, size and text (`BatchFile`); a file that is no PDF or over 10 MB is
   not read.
2. `StatementBatch.analyze(files, state, today)` – at most 36 files (`too_many_files`), per file `review`: period from
   the header ("vom … bis …"/"from … to …", an end in another month → `period_multi_month`) or from `YYYYMMDD` in the
   file name (warning `period_from_filename`); without any booking `parse_failed`; `reviewSessions` checks month/day
   in the future, date, time, end after start, overlap per day (errors) as well as weekend/holiday and more than
   10 h net (warnings) and counts days, bookings and hours (seconds). Across the files: `duplicate_month`; with the
   state (`stateIssues`): `overlaps_existing`, `has_manual_entries`, `replaces_history`. Sorted by month, files
   without a month last.
3. `TrackerRepository.importBatch` – at most 120 months (`too_many_months`); sorted by period it checks every month
   again against the state at that point, warnings only with confirmation (else `needs_confirmation`), then
   `importStatement(..., replaceMonth, details, allowNonWorkingDays = true)`: completely or not at all, a newer
   statement replaces the earlier imported bookings, balance of the newest statement (`isNotOlder`), check per
   month. The history stays unchanged (unlike the desktop, which writes past months into its history).

---

## 5. Time statement: parser and check

### 5.1 Flow

```
PDF (Uri)
  --PDFBox PDFTextStripper-->  Text
  --StatementParser.kt-->      ParsedWorkEntry[], FlexBalance, StatementDetails
  --StatementCheck.check-->    CheckFinding[]
```

`PdfParser.kt` (androidApp) reads the text in the background (`Dispatchers.IO`); everything else is plain text in the
shared module.

### 5.2 Parser (`StatementParser.kt`)

- **Period:** header "vom DD.MM.YYYY bis …" or "from … to …"; falls back to a plausible `YYYYMMDD` in the text.
  For the batch import there are variants with a known period (`parse`, `parseDetails`, `parseFlexBalance` with year
  and month).
- **Day lines:** `DD ABBR` with German (MO DI MI DO FR SA SO) or English (MO TU WE TH FR SA SU) abbreviations;
  booking lines ("Zeitbuchung" / "time posting") with clock-in–clock-out and the work location (remote or at the
  office).
- **Breaks:** per day with `assignStatementBreaks` (section 2.6).
- **Flextime:** "GLZ-Saldo Vorperiode / akt. Periode / Gesamt" or the English labels; German number format, trailing
  minus.
- **Details for the check** (`parseDetails`): per day target, credited and booked hours, absences, incomplete
  bookings (only clock-in or only clock-out), unreadable booking lines; plus the messages and the key date.

### 5.3 Check rules (`StatementCheck.kt`)

Working day = day with target > 0. One finding per (date, code), sorted by date, red before yellow.

| Rule | Code | Level | Detection |
|---|---|---|---|
| R1 | `INCOMPLETE_BOOKING` | red | booking with only clock-in or only clock-out |
| R2 | `SYSTEM_MESSAGE` | red | message "clock-out cannot be delimited" (any day) or "employee not at work" (working day without absence), German or English |
| R3 | `NO_BOOKING` | red | working day without booking and without absence |
| R4 | `ONLY_MORNING` / `ONLY_AFTERNOON` | red | all bookings end by 13:00 or start at 12:00 or later, no absence |
| R5 | `AUTO_DELIMITED` | yellow | message "pair automatically delimited" |
| R6 | `LONG_GAP` | yellow | gap of more than 90 min between two bookings |
| R7 | `UNREAD_LINE` | red | booking line not readable |
| R8 | `HOURS_MISMATCH` | yellow | booked hours differ by more than 0.1 h from the hours column (not on leave days) |

The thresholds live in `CheckSettings` (13:00, 12:00, 90 min, 0.1 h); the message patterns are the same as on the
desktop (case-insensitive, any whitespace).

---

## 6. Flextime: monitor, trend, analysis

### 6.1 FlexMonitor.compute

Balance today (`current`) in seconds:

```
balance of the statement on its key date
+ carried (closed months)
+ Σ days after the key date with entries: min(net, 10 h) − target of the day
+ Σ days up to the key date changed by hand: net − hours credited by the statement
− Σ target of the flextime days after the key date and before today
```

Working days after the key date without an entry are not counted but reported as "not recorded yet". If the key
date is older than 31 days, the app asks for a current statement.

**Plan:** the balance at the end of the month if every open working day is worked exactly at its target, minus the
planned flextime days. What is left up to 40 h is spread over the open days (at most 10 h net per day). "Leave at the
latest" = usual start (median of the last 10 working days, otherwise 08:00) + net + the break the time system deducts
(`latestEndSeconds`). The number of flextime days needed uses the real target of the open days (since 1.3.3). Below
−40 h: the missing hours in total and per open working day.

**Preview** (`previewEntry`): the balance after the planned entry; `needsConfirmation` asks when it rises above 40 h.

### 6.2 Limits (`Flextime`)

| Constant | Value | Meaning |
|---|---|---|
| `WARN_FROM` | 35 h | yellow from here |
| `LIMIT` | 40 h | red above; inform the supervisor |
| `CAP_LIMIT` | 60 h | cut off at the end of the month above this |
| `NEG_YELLOW` / `NEG_RED` | −40 h / −60 h | yellow / red below zero |
| `TARGET_BUFFER` | 30 h | goal of the recommendations |
| `LONG_DAY_HOURS` | 10 h | long day |

`Flextime.status(balance)` decides with `centiAbove`/`centiBelow` (section 2.3).

### 6.3 Trend, recommendations, month analysis

- **Trend:** `gleitzeitVerlauf`, one point per month from the statement; an older statement gets its point but never
  replaces the current balance. Missing months are dashed.
- **Recommendations** (`AdviceCode`, priority HIGH/MEDIUM/INFO): cut-off above 60 h, reduce below 30 h with flextime
  days or shorter days, trend (average of the last 3 months), long days, work before 06:00/after 20:00, weekend/holiday,
  negative balance.
- **Month analysis** (`MonthAnalysis`): days (net, target, Δ, running balance, flags), weeks, totals; days at 0.01 h
  like the statement, so a matching month shows a difference of 0.00.

---

## 7. User interface (androidApp)

### 7.1 Navigation

`MainActivity` has a `Scaffold` with a header (month, ‹ ›, ⋮) and a `NavigationBar` with four tabs:

| Tab | Contents |
|---|---|
| Overview (`TAB_OVERVIEW`) | `WeekStrip`, `FlexTile` (sparkline), `QuotaTile` (`QuotaRing`), `DashboardStats`, `OpenPointCard`, `RecentEntryRow` |
| Entries (`TAB_ENTRIES`) | `WorkEntryCard`, `PlaceholderDayCard` (finding without entry), "Close Month" |
| Trend (`TAB_TREND`) | `FlexMonitorCard`, `flexTrendItems` (chart, status, recommendations, month analysis) |
| Reports (`TAB_REPORTS`) | `MonthOverviewCard`, `RemoteProgressCard`, `QuickStatsRow`, `MonthExportCard`, `HistoryCard`, final report |

Since 1.3.4 the overview icon is a grid of four equal squares (`AppIcons.Overview`), like the desktop sidebar;
`OverviewIconTest` guards it.

The ⋮ menu holds Import PDF, Import several statements (file picker with multiple selection,
`ActivityResultContracts.OpenMultipleDocuments`, dialog `BatchImportDialog`: one card per file with the status as
text, the choice as a check box with role `Checkbox` and 48 dp height), Export CSV/PDF, Create backup, Restore, Settings, language switch and About the app. The
settings are a `ModalBottomSheet` (quota slider 40–60 in steps of 5, target per day, appearance, About the app,
danger zone "Clear All").

### 7.2 Texts and appearance

- Translations: table `translations` in `MainActivity.kt` (German/English), accessed with `t("key", lang)`;
  `TranslationsTest` checks that both languages have the same keys and that every key used in the sources exists.
  Error texts of the shared module (import, entry, PDF read errors) come in German and are translated with
  `localizeError` through the table.
- Numbers in the app language (comma/point); month names stored in German, shown translated.
- `Theme.kt`: Material 3 colours, `ThemeModes` system/light/dark; `DesignTokens.kt`: spacing, minimum button height.
- Accessibility: content descriptions for the ring, the sparkline, the days of the week strip and the decimal-hour
  pills ("Copy decimal hours 8.26").

### 7.3 Traffic lights

- Quota: `remainingLevel` – room left < 0 red, < 10 h yellow, otherwise green.
- Flextime: `Flextime.status` (section 6.2).
- Week strip: `dayDot` – red/yellow for open findings, otherwise the place of the day, empty or future.

---

## 8. Export, report, backup

### 8.1 CSV

`generateCsv` – header `Datum,Start,Ende,Pause (min),Remote (h),Gesamt (h)`, one line per entry, by date:

```
2030-11-20,08:00,16:30,30,3.52,8.00
2030-11-21,07:41:27,16:11:45,30:20,0.00,8.00
```

- Break: whole minutes as a number (`30`), with seconds as `M:SS` (`30:20`) (`pauseFieldText`, since 1.3.3).
- Hours: rounded to 2 decimals from the exact seconds and always written with 2 decimals (`8.00`, `4.26`, `0.00`;
  since 1.3.5, before `8.0`).
- File `Export_<month>_<year>.csv` in the cache folder `cache/shared`, shared through a `FileProvider` and the share
  sheet; older exports are deleted with every export.

### 8.2 PDF monthly report

`ReportGenerator` draws with `PdfDocument` (A4): title, key figures (target, actual, actual remote, max remote,
quota), a table of all entries (date, start, end, break, remote, total) with automatic page breaks, and the section
"Open items in the statement" (open findings of the month). Remote hours are rounded like on screen. File name
`Monthly_report_<month>_<year>.pdf` or `Monatsbericht_…`.

### 8.3 Backup and restore

- Backup: `serializeState` → `Backup_<month>_<year>.json` (own format of the KMP app, field names as in
  `TrackerState`).
- Restore: file at most 5 MB; `deserializeState` and `validateState`; the flextime trend is normalised, implausible
  balance figures are dropped; then the monthly numbers are recomputed. The UI asks before replacing the data.

---

## 9. Tests and parity with the desktop app

### 9.1 Running

```bash
./gradlew :shared:testDebugUnitTest :androidApp:testDebugUnitTest   # JVM, no emulator
./gradlew :androidApp:connectedDebugAndroidTest                     # emulator or device
```

For release 1.3.5, 777 tests passed (1.3.0: 588, 1.3.1: 651, 1.3.2: 701, 1.3.3: 747, 1.3.4: 749).

### 9.2 Test groups

| Place | Examples | Contents |
|---|---|---|
| `shared/src/commonTest` | `ExactTimeTest`, `LimitDecisionTest`, `IndustrialTimeTest`, `StatementCheckTest`, `FlexMonitorTest`, `DeepMathTest`, `RoundingParityTest`, `BreakWarningSecondsTest` | pure calculation rules, edge cases |
| `shared/src/androidUnitTest` | `TrackerRepositoryTest`, `SecondsEntryTest`, `NewerStatementOverOlderDataTest`, `MonthScenarioTest`, `DeepMathParityExportTest`, `StatementBatchTest`, `StatementBatchParityTest` | repository with simulated storage |
| `shared/src/scenarioTest` | `MonthScenarios.kt` | month scenarios December 2026 (invented values), also used on the emulator |
| `androidApp/src/test` | `DashboardTest`, `TranslationsTest`, `ScenarioParityTest`, `OverviewIconTest`, `StatementImportMessageTest`, `BatchImportTextsTest` | texts and pure UI logic |
| `androidApp/src/androidTest` | `MainActivityUiTest`, `FlexMonitorInstrumentedTest`, `MonthScenarioInstrumentedTest`, `StatementCheckUiInstrumentedTest`, `BatchImportDialogInstrumentedTest` | UI on the emulator |

Tests with real statements are not in the repository and skip themselves without the files. Every bug found gets
scenario and edge-case tests.

### 9.3 Parity

- **Rounding and arithmetic:** the same functions as `services/timeexact.py` of the desktop app; `RoundingParityTest`.
- **Maths snapshot:** with `RW_MATH_PARITY_OUT` set, `DeepMathParityExportTest` writes the same JSON schema as the
  desktop test `tests/test_deep_math.py`; both files are compared.
- **Seconds input vectors (1.3.2):** 17 test cases give identical values on both platforms (net, remote, decimal
  hours, split, break warning).
- **Month scenarios (1.3.3):** `MonthScenarios.kt` ↔ `tests/test_month_scenarios_132.py`, at screen level through
  `ScenarioParityTest` (room left, monthly report, break warning with seconds).
- **Batch import (1.3.5):** `tools/make_batch_statements.py` writes invented statements (two batches, text and PDF),
  `tools/batch_parity_desktop.py` sends the PDFs through the desktop batch import (Flask test client, `RW_DATA_FILE`,
  frozen clock) and writes JSON; `StatementBatchParityTest` sends the texts through `StatementBatch`/`importBatch`
  and compares with that JSON (`resources/batch/expected-desktop.json`): entries, balance, trend, check per month,
  report per file, result per month. The only intended difference: `replaces_history` (the desktop writes past
  months into its history).

---

## 10. Build, CI and signing

### 10.1 Local

```bash
./gradlew :androidApp:assembleDebug      # -> build/outputs/apk/debug/
./gradlew :androidApp:installDebug       # on a device/emulator
./gradlew :androidApp:assembleRelease    # release APK
./gradlew :androidApp:bundleRelease      # App Bundle (AAB)
```

The Android SDK is found through `ANDROID_HOME` or an unversioned `local.properties` (`sdk.dir=…`).

### 10.2 Release signing

If an unversioned `keystore.properties` with `storeFile`, `storePassword`, `keyAlias`, `keyPassword` exists in the
project folder, the release build is signed with it (signing config `upload`); otherwise it stays unsigned. The GitHub
releases contain the debug APK (`RemoteWorkTracker-<version>-debug.apk`) with `SHA256SUMS.txt`.

### 10.3 CI

Workflow `.github/workflows/android-build.yml` ("Android Build") on every push:

1. privacy check `python tools/check_privacy.py`,
2. JDK 17, Gradle cache,
3. `./gradlew :shared:testDebugUnitTest :androidApp:testDebugUnitTest`,
4. `./gradlew :androidApp:assembleDebug`, APK as artifact `android-debug-apk`.

### 10.4 Version

`versionName`/`versionCode` in `androidApp/build.gradle.kts` (1.3.5 / 11). The About dialog shows the version of the
build (`BuildConfig.VERSION_NAME`).

---

## 11. Privacy

- No internet permission, no analytics or advertising libraries; all data stays in the app.
- Exports stay only briefly in the cache and are deleted with the next export; only what the user picks in the share
  sheet is shared.
- The repository must never contain time statements, backups, screenshots with real data or personal addresses;
  `tools/check_privacy.py` checks this before every push and in CI. Images are only allowed as invented demo
  screenshots.

---

## 12. Version history

| Version | versionCode | Date | Contents |
|---|---|---|---|
| 1.0 | 1 | March 2026 | First KMP version: recording, remote quota, break rules, holidays, PDF import, CSV/PDF, backup |
| 1.1.0 | 1 | 2026-11-03 | First debug APK through GitHub Actions (versionName still 1.0 inside the app) |
| 1.1.1 | 3 | 2026-11-04 | Statement break rule (a single booking above 6 h keeps the minimum break), target API 36, optional release signing |
| 1.2.0 | 4 | 2026-11-30 | Flextime monitor with the 40 h limit, plan to the end of the month, work location per entry, preview, month names and report in the app language |
| 1.2.1 | 5 | 2026-12-01 | A newer statement replaces corrected bookings; own entries with the same times are confirmed |
| 1.3.0 | 6 | 2026-12-04 | Statement check (red/yellow), new design with bottom navigation, appearance system/light/dark, "About the app", quarter report without a broken percentage |
| 1.3.1 | 7 | 2026-12-04 | Computing in whole seconds, limits at 2 decimals, month analysis at 0.01 h; fixes (quarter exactly at the limit, "leave at the latest", rounding 1.25 → 1.3) |
| 1.3.2 | 8 | 2026-12-06 | Input to the second (`HH:MM:SS`, break `45:30`, remote `4:15:18`), decimal hours per day with ⏱ and the 🏠/🏢 split, copy by tapping |
| 1.3.3 | 9 | 2026-12-06 | CSV break `30:20`, break warning with seconds, room left from the shown values, flextime-day plan from the real target, overlapping bookings without a gap, one rule for typed numbers |
| 1.3.4 | 10 | 2026-12-06 | Neutral overview icon (2×2 grid), README pictures renewed |
| 1.3.5 | 11 | 2026-12-06 | Import several statements at once (as on the desktop), import error texts in the app language, CSV hours with 2 decimals |

Saved data and backups are compatible within 1.3.x; entries with seconds need 1.3.2 or newer.
