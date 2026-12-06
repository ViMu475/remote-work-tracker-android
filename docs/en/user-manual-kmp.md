# User Manual – Remote Work Tracker (Android)

**Version 1.3.5** (versionCode 11) · December 2026

The Remote Work Tracker for Android records your working hours, checks the remote-work quota and watches your
flextime balance. It reads time statements (PDF), checks them for missing bookings and computes every time to the
second. All data stays on the device; the app has no internet permission.

All numbers and pictures in this manual are **invented** (demo data from the year 2030).

---

## Contents

1. [Installation and first start](#1-installation-and-first-start)
2. [The user interface at a glance](#2-the-user-interface-at-a-glance)
3. [Recording working time](#3-recording-working-time)
4. [Decimal hours (industrial time) and copying](#4-decimal-hours-industrial-time-and-copying)
5. [Importing a time statement (PDF)](#5-importing-a-time-statement-pdf)
6. [Open points (statement check)](#6-open-points-statement-check)
7. [Flextime: monitor, plan and trend](#7-flextime-monitor-plan-and-trend)
8. [Remote quota, months and quarters](#8-remote-quota-months-and-quarters)
9. [Reports and export (CSV, PDF)](#9-reports-and-export-csv-pdf)
10. [Backup and restore](#10-backup-and-restore)
11. [Settings and "About the app"](#11-settings-and-about-the-app)
12. [Frequently asked questions](#12-frequently-asked-questions)

---

## 1. Installation and first start

### 1.1 Requirements

- Android 7.0 (API 24) or newer.
- About 30 MB of free storage.
- No internet connection needed.

### 1.2 Installation

The app is provided as an APK on the project's release page (`RemoteWorkTracker-1.3.5-debug.apk`).

1. Download the APK to the phone.
2. Open the file. Android asks whether to allow installing from this source ("Install unknown apps") – allow it
   for the browser or file manager.
3. Tap **Install**.

The APK is signed with a test key (debug build). Check the file with `SHA256SUMS.txt` first (e.g. on a computer
with `sha256sum -c SHA256SUMS.txt`). An update is installed over the existing app; the data is kept. Still, make a
backup first (section 10).

### 1.3 First start

The app starts with:

- **Remote quota** 40 %,
- **Target hours/day** 8.0,
- the current month,
- German as language (switch in the ⋮ menu) and appearance "Like the system".

As long as nothing is recorded, the app shows "Record your first work day to track your remote quota." with the
button **Record first entry**. There is no account and no login.

---

## 2. The user interface at a glance

![Overview on the phone: week strip, flextime, remote quota, open points](../../screenshots/01-overview.png)

*Figure 1: The overview (demo data, November 2030).*

### 2.1 Bottom navigation

| Tab | Contents |
|---|---|
| **Overview** (icon: a grid of four equal squares) | week strip, flextime and remote quota tiles, worked/remote/room left, open points, recent entries |
| **Entries** | all entries of the month shown, days with findings, **Close Month** |
| **Trend** | flextime monitor with plan, flextime trend, recommendations and month analysis |
| **Reports** | month overview, remote hours, export, history and final report |

On **Overview** and **Entries** the button **+ Add Entry** sits at the bottom right.

### 2.2 Header

- Month and year; the arrows **‹ ›** (*Previous month* / *Next month*) step through the months.
- **⋮** (*More options*): **Import PDF**, **Import several statements**, **Export CSV**, **Export PDF**,
  **Create backup**, **Restore**, **Settings**, language switch (**Deutsch** or **English**) and **About the app**.

### 2.3 The overview

- **Week strip:** the working days of the month (plus any other day with an entry or a finding) as chips with a
  coloured dot: remote, office, mixed, *incomplete* (red), *check* (yellow), no entry, *still open* (future). Tapping
  a day opens its first entry for editing, or a new entry form for that day.
- **Flextime today:** today's balance (large), a small trend line and the traffic-light label (e.g.
  *Red · above the limit*). Tapping opens the **Trend** tab. Without a statement: "No time statement loaded yet".
- **Remote quota:** a ring with the remote share of the target time and a mark at your quota, next to it
  **Target max.** (your quota) and the label *Green · on track*, *Yellow · close* (less than 10 h room left) or
  *Red · exceeded*. Tapping opens **Reports**.
- **Worked / Remote / Room left:** hours worked, remote hours and remote hours still allowed this month.
- **Open points · n:** open findings of the statement check for this month, each with **Checked** (section 6).
- **Recent entries:** the latest entries with times and decimal hours; **All** opens the **Entries** tab.

---

## 3. Recording working time

![New entry on the phone with the flextime preview](../../screenshots/03-new-entry-with-preview.png)

*Figure 2: The "Record Work Time" form with the preview.*

### 3.1 New entry

1. Tap **+ Add Entry**. The form **Record Work Time** opens.
2. Fill in:

    - **Date (YYYY-MM-DD)**, today by default.
    - **Work location:** *Remote work*, *Office (at work)* or *Mixed*. The app remembers the last choice.
    - **Start (HH:MM)** and **End (HH:MM)**, 08:00 and 16:30 by default. "Seconds optional: HH:MM:SS", e.g.
      `07:41:27`.
    - **Pause (Minutes):** "Minutes (45) or MM:SS (45:30)"; `45.5` or `1:05:30` work too.
    - **Remote part (h):** only for *Mixed*: "Hours (4.25) or H:MM:SS (4:15:18)". With *Remote work* the whole day
      counts as remote, with *Office* nothing.

3. Below the fields the preview shows "Flextime after this entry: …". If the new balance is above 40 h it adds
   "above the limit of 40 h, reduce by the end of the month", and saving asks: "With this entry your flextime is …,
   above the limit of 40 h. … Save anyway?"
4. **Save**. The message "Entry saved" also shows the flextime change ("Flextime −1.00 → +40.50h").

Entries without seconds work exactly as before; seconds are only stored when they are not 0. Invalid input is
marked in the form ("Invalid date (YYYY-MM-DD)", "Invalid time!", "Invalid number").

### 3.2 Rules when saving

| Check | Behaviour |
|---|---|
| Saturday, Sunday, Bavarian public holiday | rejected (holidays 2025–2030 are built in) |
| Overlap with an entry of the same day | rejected (to the second; end = next start is fine) |
| Start = end | invalid |
| End before start | counts as work past midnight (end on the next day) |
| Remote part larger than the net time | rejected |
| Break below the legal minimum | **warning**, the entry is still saved |

**Break rule (German Working Hours Act)** for your own entries, based on the time from start to end:

| Presence | Minimum break |
|---|---|
| less than 6 hours | none |
| from 6 hours | 30 minutes |
| from 9 hours | 45 minutes |

A break with seconds is shown exactly in the warning, e.g.
"WARNING: break (0:29:59h) shorter than statutory minimum (0.50h)!".

### 3.3 Editing and deleting

In the **Entries** tab every card has an **edit** and a **delete** icon. Edit opens the form **Edit Entry**; an
entry saved unchanged keeps its break and remote hours exactly. Delete asks first ("Really delete?") and reports
"Entry deleted" with the flextime change.

Labels on a card: **Remote**, **Office** or **Mixed**, **PDF import** (from a statement) and **edited** (changed by
hand).

---

## 4. Decimal hours (industrial time) and copying

Many time-recording systems expect hours with two decimals (decimal hours, "industrial time"). The app shows this
value for every entry right next to the start–end times, in the **Entries** tab and in the recent entries.

![Entries on the phone with seconds, decimal hours and the split of a mixed day](../../screenshots/05-entries-industrial-time.png)

*Figure 3: Entries with seconds, decimal hours and the remote/office split.*

- **`8.01 dec`** (filled pill): the decimal hours of the day. When a day has several entries, the earliest entry
  carries the day value **`8.00 dec day`**; the other entries show their own value with a dashed border.
- **⏱ 8:00:18:** the exact net duration in hours:minutes:seconds.
- **Mixed days** (one mixed entry, or remote and office entries on the same day) show the split in a line of its
  own: **= 🏠 4.24 + 🏢 3.76**. The remote part is rounded from the exact seconds; the office part is *day value
  minus remote part*. Both always add up exactly to the day value.
- **Tapping copies** the value to the clipboard (with a decimal point in English, with a comma in German).
  "8.26 copied" confirms it.

**How is it rounded?** Internally the app computes in whole seconds. Only the display rounds, once, to 0.01 h
(= 36 seconds), halves away from zero. Example: 7:50:00 h = 28,200 s = 7.8333 h → **7.83**. Totals are built from
the exact seconds and then rounded.

---

## 5. Importing a time statement (PDF)

### 5.1 Steps

1. **⋮ → Import PDF** and choose the PDF of the time statement (Android file picker).
2. The dialog **Import PDF** shows:
    - at the top the statement check, e.g. "2 days incomplete" or "Notes on the statement" with date and reason
      (section 6) – only a warning, you can still import,
    - "n Entries found:" with date and start–end of every booking; remote bookings are highlighted and marked
      *Remote*,
    - under **Notes:** lines that cannot be taken over.
3. **Import All** takes the bookings over; **Cancel** discards. The message gives the number of imported entries,
   how many of them are remote, and "own entries confirmed" if any. The app then shows the month of the statement.

Several statements at once (e.g. a whole year) are loaded with **⋮ → Import several statements**, see section 5.4.

### 5.2 What is read

- every booking (clock-in/clock-out) with its work location (remote or at the office),
- the break the time system deducts (computed from all bookings of a day, so imported entries carry no break
  warning),
- the **key date** and the **flextime balance** (start of month, change, total),
- the hours credited per day, absences and the messages of the time system (for the check).

German and English time statements are recognised. The text must be selectable (no scans).

### 5.3 Importing again and your own entries

- A **newer statement** of the same month corrects earlier imported bookings: identical bookings are updated,
  overlapped imports are replaced (e.g. another end time or work location after a correction in the time system).
  No duplicates are created.
- **Your own entries** with exactly the times of a booking are taken over and count as confirmed
  ("… own entries confirmed").
- Own entries with **other** times are never replaced. The overlapping booking is then not taken over and the message
  names it ("Own entry 08:00-16:30 differs from the statement 08:00-17:00 – please check"; in the German app
  "Eigener Eintrag … weicht vom Nachweis … ab – bitte prüfen"). Correct or delete the entry and import the statement again.
- An older statement never overwrites the flextime balance of a newer one.

### 5.4 Several statements at once

Since 1.3.5 the app loads up to **36 time statements** in one step, with the same rules as the desktop app.

1. **⋮ → Import several statements**; in the Android file picker select several PDF files (long press) and tap
   **Select**.
2. The dialog **Several statements** shows the summary at the top ("5 files, 3 months, 45 days, 3 errors,
   3 warnings") and below it one card per file, sorted by month (files without a month last):
    - month and file name,
    - status **OK**, **Please check (warning)** or **Error: not imported** (as text, not only as a colour),
    - summary ("23 days, 185.00 h net, 74.00 h remote"),
    - the errors and warnings with their date,
    - the findings of the statement check (section 6).
3. Months without a warning are preselected (**Import**). A month with a warning is only taken over when you tick
   **Import despite the warning** – that is the confirmation. Months with an error cannot be chosen.
4. **Import selected months (n)**. The message says "n months imported, m rejected" and gives the reason for every
   rejected month. The app then shows the newest imported month.

Rules:

- At most 36 files, each at most 10 MB, at most 120 months at once.
- The months are taken over in the order of their statement period, whatever order you pick the files in. A month
  is taken over **completely or not at all**.
- **Errors** (the month is not imported): not a PDF, file too large, statement not readable, month not clearly
  recognised, statement covering several months, no bookings, month or date in the future, invalid date or time,
  end not after start, overlapping bookings, several files for the same month, overlap with an own entry.
- **Warnings** (imported after confirmation): month taken from the file name only, booking on a weekend/holiday
  (taken over after confirmation), more than 10 hours net on a day, month already in the history, own entries of the
  month stay.
- A **newer statement** replaces the earlier imported bookings of its month (imports edited by hand stay as long as
  no new booking overlaps them). Own entries with exactly the times of a booking count as confirmed.
- The **flextime balance** comes from the newest statement; every month gets its point in the flextime trend.
- The **statement check** is stored per month.
- Unlike on the desktop the months stay in the daily entries; the history only changes with **Close Month**
  (section 8.2). The quota is never changed.

---

## 6. Open points (statement check)

After every import the app checks each working day (a day with target hours) of the statement:

| Finding | Meaning | Colour |
|---|---|---|
| Clock-in / clock-out missing | a booking with only one time | red |
| Message of the time system | e.g. "Clock-out cannot be delimited" or "Employee not at work" (without an absence) | red |
| no working time booked | working day without a booking and without an absence | red |
| only morning / only afternoon booked | all bookings end by 13:00 or start at 12:00 or later, no absence covers the rest | red |
| Booking line not readable | a line of the statement could not be read | red |
| closed automatically by the system | please check the times | yellow |
| break of x h | a gap of more than 1.5 hours between two bookings | yellow |
| Hours differ from the statement | the bookings add up to more than 0.1 h other hours than the statement | yellow |

**Where are the findings shown?** In the import dialog, as a red/yellow day in the week strip, under **Open points**
on the overview, in the **Entries** tab (days without an entry appear there with "No entry"), in the flextime monitor
("Statement incomplete: 3 days – flextime may differ") and in the monthly PDF report.

**What to do?**

- Tap the day and enter the missing time or correct the entry. A new or changed entry on that day settles the
  findings *clock-in/out missing*, *no working time* and *only morning/afternoon*.
- **Checked** marks a finding as done; the list then shows **Checked ✓**, tapping it again removes the mark.
- A newer statement checks the month again. What you marked as checked stays checked while the same finding comes
  up again.

Findings never block the import.

---

## 7. Flextime: monitor, plan and trend

The **Trend** tab shows the **Flextime monitor** with the plan at the top, then the **Flextime trend**, the
**Recommendations** and the **Month analysis**. Without a statement it says "No flextime balance yet. Load a time
statement and the app watches the 40 h limit at the end of the month."

![Flextime monitor on the phone: red above 40 h, plan to the end of the month](../../screenshots/02-flextime-monitor.png)

*Figure 4: Flextime monitor above the limit.*

### 7.1 Balance today

**Flextime today** is made of (all to the second):

- "Statement (key date …)": the balance of the latest statement,
- "recorded since": for every day after the key date with entries, net time minus the day's target (at most 10 h
  credited per day),
- "Corrections": days up to the key date changed by hand (net minus the hours the statement credited),
- "Flextime days": minus the target hours of every day marked as flextime day,
- "from closed months": what closed months contributed.

**Counted since the statement** lists every day with its reason. Working days without an entry are listed as "Not
recorded yet" – enter them or mark them as flextime day or leave. If the latest statement is older than 31 days, the
app asks for a current one.

### 7.2 Limits and traffic light

| Balance | Shown as |
|---|---|
| up to 35 h | Green · on track |
| above 35 h | Yellow · close |
| above 40 h | Red · above the limit – "You must inform your supervisor (team leader or head of department)." |
| above 60 h | whatever is above 60 h at the end of the month is cut off and lost |
| below −40 h | Yellow · in deficit (check for missing bookings) |
| below −60 h | Red · deep deficit |

The decision is taken on the value shown with two decimals: 40 h + 12 s shows 40.00 and is not above the limit,
40 h + 18 s shows 40.01 and is.

### 7.3 Plan to the end of the month

"How to stay at 40 h or less at the end of the month" shows for every open working day:

- **max. net:** the most you may work (never more than 10 h),
- **Flextime:** the change against the target,
- **leave at the latest:** the time for your usual start (median of the last 10 working days, otherwise 08:00),
  e.g. "16:12 (start 08:00)", including the break the time system deducts,
- **Plan:** a choice of *Work*, *Flextime day* (costs the day's target) or *Leave* (neutral).

Below: "With this plan the month ends at …" and, if useful, "Alternative: take n flextime day(s), then the month
ends at …". If the limit cannot be reached any more, the app says so; with a negative balance it shows how many hours
per open working day are missing to stay above −40 h.

### 7.4 Trend, recommendations, month analysis

![Flextime trend on the phone with the zones](../../screenshots/04-flextime-trend.png)

*Figure 5: Flextime trend with yellow and red zones.*

- **Flextime trend:** the month-end balance of every statement as a line, the change per month as bars, a yellow
  zone (35 to 40 h or below −40 h) and a red zone (above 40 h or below −60 h), dashed months without a statement;
  plus current, lowest, highest and the status.
- **Recommendations** (Urgent / Recommended / Note): e.g. how many flextime days would bring the balance below 30 h,
  or how much earlier to finish; hints on days above 10 h, work before 06:00 or after 20:00 (does not count) and
  entries on weekends or holidays.
- **Month analysis:** choose a month with the month chips: balance at start/end, change (statement) against "net
  minus target (entries)", difference, average net per working day, average start/end, longest day, tables of weeks
  and days with hints. Days are added at 0.01 h like the statement.

---

## 8. Remote quota, months and quarters

### 8.1 Terms

- **Target** = working days × target hours per day. Weekends and Bavarian public holidays do not count;
  24 December is off, 31 December counts half.
- **Max Remote** = target × quota (e.g. 160 h × 50 % = 80 h).
- **Actual Remote** = remote hours of the month; **Remaining** = max remote − actual remote.

Whether a limit is exceeded is decided on the values shown with two decimals.

### 8.2 Closing a month

At the bottom of the **Entries** tab: **Close Month** ("Really close this month?"). The month shown

- goes into the **history**, sorted (months over the limit get a red background and "Exceeded"),
- loses its daily entries; what they added to the flextime balance is kept,
- is not added to the history when it has no entries ("has no entries and was not added to the history").

The app then shows the next month.

### 8.3 Quota per quarter

When the last month of a quarter (March, June, September, December) is newly closed, the app adjusts the quota:

- remote time of the quarter **above** the sum of the monthly limits → quota −10 % (at least 40 %),
- otherwise → quota +10 % (at most 60 %).

Each month counts with its own limit; a quarter exactly at its limit counts as kept. Closing a month again (which
only refreshes it) does not adjust the quota a second time.

---

## 9. Reports and export (CSV, PDF)

### 9.1 The "Reports" tab

- **Month card:** month, quarter and quota (e.g. "Q4/2030 | Quota: 50.0%").
- **Remote Hours:** progress bar ("52 % used") and **Remaining** (green, yellow below 10 h, red when exceeded).
- **Target**, **Max Remote**, **Actual Remote** and "Flextime balance (statement)" with change and total (Σ).
- **Export month:** **Export CSV**, **Export PDF**.
- **History** with **Final Report**: remote/limit and quota for every closed month.

**Final report:** all closed months by quarter with a rating: up to 90 % of the remote limit **Good: within the
limit**, up to 100 % **Tight**, above that **Exceeded**; plus the flextime at the end of the quarter.

### 9.2 CSV export

**Export CSV** creates `Export_<month>_<year>.csv` (German month name) and opens the Android share sheet (mail,
drive, files …). Columns: `Datum, Start, Ende, Pause (min), Remote (h), Gesamt (h)`:

- times as stored (`08:00` or `07:41:27`),
- break in whole minutes (`30`), with seconds as `M:SS` (`30:20`),
- hours with a decimal point and always 2 decimals (`8.00`, `4.26`, `0.00`), rounded from the exact seconds – as
  in the CSV of the desktop app.

### 9.3 PDF monthly report

**Export PDF** creates `Monthly_report_<month>_<year>.pdf` (German: `Monatsbericht_…`) in the app language: target
hours, actual working time, actual remote, max remote, quota, a table of all entries and the section **Open items in
the statement**. Long months continue on further pages.

Export files are kept only temporarily in the app cache; older exports are deleted with the next export.

---

## 10. Backup and restore

- **⋮ → Create backup** saves all data as `Backup_<month>_<year>.json` and opens the share sheet – save the file,
  e.g. in "Files" or a cloud folder of your choice.
- **⋮ → Restore:** choose the JSON file. "Replace all current data with the backup?" → **Yes**. Success: "Data
  restored"; files that are too large or invalid are rejected with "Error restoring data".
- Older backups can be read. Entries with seconds need version 1.3.2 or newer.
- The backup of the Android app has its own format; it is not meant for the desktop app.

---

## 11. Settings and "About the app"

**⋮ → Settings** opens a sheet from the bottom:

| Setting | Meaning |
|---|---|
| **Remote Quota** | slider 40–60 % in steps of 5 % |
| **Target Hours/Day** | daily target (default 8.0); **Save** applies quota and target |
| **Appearance** | *Like the system*, *Light* or *Dark mode* |
| **About the app** | opens the dialog below |
| **Danger zone → Clear All** | resets history, entries and settings, and the flextime monitor (until the next statement); asks first |

Switch the language with **⋮ → Deutsch** or **English**.

**About the app:** version, author (ViMu475), project link with QR code and a **Share** button, licence (MIT),
privacy policy and contact.

---

## 12. Frequently asked questions

**The PDF is not recognised ("No entries found").**
Use the original PDF (no scan, no password, selectable text). German and English time statements are recognised; the
lines under "Notes:" name what could not be read.

**After the import the message shows "… Errors" with "Own entry … differs from the statement …".**
An own entry overlaps a booking of the statement with other times; that booking was not taken over. Correct or
delete the entry and import the statement again.

**Why does my flextime differ from the statement?**
Often days after the key date are missing ("Not recorded yet") or there are open points. Enter the days or mark
flextime day/leave, and load a current statement. Differences of seconds against the statement (which works in
0.01 h) are possible.

**The preview in the form differs by 0.01 h from the saved value.**
Rarely possible; the value after saving counts.

**An entry on a Saturday is rejected.**
Weekends and holidays are blocked for your own entries. Bookings from a statement are taken over on such days too.

**I deleted an entry and the finding stays "checked".**
This is known. Tap **Checked ✓** again to remove the mark.

**Is my data lost if I uninstall the app?**
Yes. The data lives only inside the app. Make a backup first.

**Can I use the phone and the desktop app together?**
Both apps compute with the same rules but do not synchronise. Import the same time statement into both apps.
