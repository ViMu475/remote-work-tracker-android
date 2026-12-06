# Benutzerhandbuch – Remote Work Tracker (Android)

**Version 1.3.5** (versionCode 11) · Stand: Dezember 2026

Der Remote Work Tracker für Android erfasst Ihre Arbeitszeiten, prüft die Remote-Quote und überwacht den
Gleitzeit-Saldo. Er liest Zeitnachweise (PDF) ein, prüft sie auf fehlende Buchungen und rechnet alle Zeiten
sekundengenau. Alle Daten bleiben auf dem Gerät; die App hat keine Internet-Berechtigung.

Alle Zahlen in diesem Handbuch sind **erfunden** (Demo-Daten aus dem Jahr 2030). Die Abbildungen stammen aus der
englischen Oberfläche der App mit denselben Demo-Daten; die deutschen Bezeichnungen stehen im Text.

---

## Inhaltsverzeichnis

1. [Installation und erster Start](#1-installation-und-erster-start)
2. [Die Oberfläche im Überblick](#2-die-oberflache-im-uberblick)
3. [Arbeitszeit erfassen](#3-arbeitszeit-erfassen)
4. [Industriezeit (Dezimalstunden) und Kopieren](#4-industriezeit-dezimalstunden-und-kopieren)
5. [Zeitnachweis importieren (PDF)](#5-zeitnachweis-importieren-pdf)
6. [Offene Punkte (Nachweis-Prüfung)](#6-offene-punkte-nachweis-prufung)
7. [Gleitzeit: Überwachung, Plan und Verlauf](#7-gleitzeit-uberwachung-plan-und-verlauf)
8. [Remote-Quote, Monate und Quartale](#8-remote-quote-monate-und-quartale)
9. [Berichte und Export (CSV, PDF)](#9-berichte-und-export-csv-pdf)
10. [Backup und Wiederherstellen](#10-backup-und-wiederherstellen)
11. [Einstellungen und „Über die App“](#11-einstellungen-und-uber-die-app)
12. [Häufige Fragen](#12-haufige-fragen)

---

## 1. Installation und erster Start

### 1.1 Voraussetzungen

- Android 7.0 (API 24) oder neuer.
- Etwa 30 MB freier Speicher.
- Keine Internetverbindung nötig.

### 1.2 Installation

Die App wird als APK auf der Release-Seite des Projekts bereitgestellt (`RemoteWorkTracker-1.3.5-debug.apk`).

1. APK auf das Handy laden.
2. Die Datei öffnen. Android fragt, ob die Installation aus dieser Quelle erlaubt werden soll
   („Unbekannte Apps installieren“) – für den Browser bzw. Dateimanager erlauben.
3. **Installieren** tippen.

Die APK ist mit einem Testschlüssel signiert (Debug-Build). Prüfen Sie die Datei vorher mit `SHA256SUMS.txt`
(z. B. am Rechner mit `sha256sum -c SHA256SUMS.txt`). Ein Update installieren Sie einfach über die vorhandene App;
die Daten bleiben erhalten. Ziehen Sie vorher trotzdem ein Backup (Abschnitt 10).

### 1.3 Erster Start

Die App startet mit:

- **Remote-Quote** 40 %,
- **Soll-Stunden/Tag** 8,0,
- dem aktuellen Monat,
- Sprache Deutsch und Darstellung „Wie das System“.

Solange noch nichts erfasst ist, zeigt die App „Erfasse deinen ersten Arbeitstag, um die Remote-Quote zu verfolgen.“
mit dem Knopf **Ersten Eintrag erfassen**. Es gibt kein Konto und keine Anmeldung.

---

## 2. Die Oberfläche im Überblick

![Übersicht auf dem Handy: Wochenleiste, Gleitzeit, Remote-Quote, offene Punkte](../../screenshots/01-overview.png)

*Abbildung 1: Die Übersicht (Demo-Daten November 2030, englische Oberfläche).*

### 2.1 Navigation unten

| Tab | Inhalt |
|---|---|
| **Übersicht** (Symbol: Raster aus vier gleichen Quadraten) | Wochenleiste, Kacheln Gleitzeit und Remote-Quote, Ist/Remote/Spielraum, offene Punkte, letzte Einträge |
| **Einträge** | alle Einträge des angezeigten Monats, Tage mit Befunden, **Monat abschließen** |
| **Verlauf** | Gleitzeit-Überwachung mit Plan, Gleitzeit-Verlauf, Empfehlungen und Monatsanalyse |
| **Berichte** | Monatsübersicht, Remote-Stunden, Export, Historie und Abschlussbericht |

Auf **Übersicht** und **Einträge** steht unten rechts der Knopf **+ Eintrag hinzufügen**.

### 2.2 Kopfzeile

- Monat und Jahr, mit den Pfeilen **‹ ›** (*Vorheriger Monat* / *Nächster Monat*) blättern Sie durch die Monate.
- **⋮** (*Weitere Optionen*): **PDF importieren**, **Mehrere Nachweise importieren**, **CSV exportieren**,
  **PDF exportieren**, **Backup erstellen**, **Wiederherstellen**, **Einstellungen**, Sprachwechsel (**English** bzw. **Deutsch**) und **Über die App**.

### 2.3 Die Übersicht

- **Wochenleiste:** die Arbeitstage des Monats (plus jeder andere Tag mit Eintrag oder Befund) als Kacheln mit
  farbigem Punkt: Remote, Büro, Gemischt, *unvollständig* (rot), *prüfen* (gelb), kein Eintrag, *noch offen*
  (Zukunft). Ein Tipp auf einen Tag öffnet seinen ersten Eintrag zum Bearbeiten oder ein neues Formular für diesen Tag.
- **Gleitzeit heute:** der Saldo heute (groß), eine kleine Verlaufskurve und das Ampel-Etikett (z. B.
  *Rot · über der Grenze*). Tippen öffnet den Tab **Verlauf**. Ohne Nachweis: „Noch kein Zeitnachweis geladen“.
- **Remote-Quote:** Ring mit dem Anteil Remote an der Soll-Zeit und einer Marke bei Ihrer Quote, daneben
  **Ziel max.** (Ihre Quote) und das Etikett *Grün · im Rahmen*, *Gelb · knapp* (weniger als 10 h Spielraum) oder
  *Rot · überschritten*. Tippen öffnet **Berichte**.
- **Ist / Remote / Spielraum:** gearbeitete Stunden, Remote-Stunden und noch erlaubte Remote-Stunden des Monats.
- **Offene Punkte · n:** offene Befunde der Nachweis-Prüfung dieses Monats, jeweils mit **Geprüft** (Abschnitt 6).
- **Letzte Einträge:** die neuesten Einträge mit Zeit und Industriezeit; **Alle** öffnet den Tab **Einträge**.

---

## 3. Arbeitszeit erfassen

![Neuer Eintrag auf dem Handy mit Vorschau der Gleitzeit](../../screenshots/03-new-entry-with-preview.png)

*Abbildung 2: Formular „Arbeitszeit erfassen“ mit Vorschau.*

### 3.1 Neuer Eintrag

1. **+ Eintrag hinzufügen** tippen. Das Formular **Arbeitszeit erfassen** öffnet sich.
2. Ausfüllen:

    - **Datum (YYYY-MM-DD)**, vorbelegt mit heute.
    - **Arbeitsort:** *Remote Work*, *Büro (At work)* oder *Gemischt*. Die App merkt sich die letzte Wahl.
    - **Start (HH:MM)** und **Ende (HH:MM)**, vorbelegt 08:00 und 16:30. „Sekunden optional: HH:MM:SS“, z. B.
      `07:41:27`.
    - **Pause (Minuten):** „Minuten (45) oder MM:SS (45:30)“; auch `45,5` oder `1:05:30` ist möglich.
    - **Davon remote (h):** nur bei *Gemischt*: „Stunden (4,25) oder H:MM:SS (4:15:18)“. Bei *Remote Work* zählt
      der ganze Tag remote, bei *Büro* nichts.

3. Unter den Feldern zeigt die Vorschau „Gleitzeit nach diesem Eintrag: …“. Liegt der neue Saldo über 40 h,
   steht dort „über der Grenze von 40 h, bis Monatsende abbauen“, und beim Speichern fragt die App nach:
   „Mit diesem Eintrag liegt deine Gleitzeit bei …, über der Grenze von 40 h. … Trotzdem speichern?“
4. **Speichern**. Die Meldung „Eintrag gespeichert“ nennt auch die Änderung der Gleitzeit
   („Gleitzeit −1,00 → +40,50h“).

Einträge ohne Sekunden funktionieren genau wie früher; Sekunden werden nur gespeichert, wenn sie nicht 0 sind.
Ungültige Eingaben markiert das Formular („Ungültiges Datum (JJJJ-MM-TT)“, „Ungültige Zeitangabe!“,
„Ungültige Zahl“).

### 3.2 Regeln beim Speichern

| Prüfung | Verhalten |
|---|---|
| Samstag, Sonntag, bayerischer Feiertag | wird abgelehnt (Feiertage 2025–2030 sind hinterlegt) |
| Überschneidung mit einem Eintrag desselben Tages | wird abgelehnt (sekundengenau; Ende = nächster Start ist erlaubt) |
| Start = Ende | ungültig |
| Ende vor Start | gilt als Arbeit über Mitternacht (Ende am Folgetag) |
| Remote-Anteil größer als Netto-Zeit | wird abgelehnt |
| Pause unter dem gesetzlichen Minimum | **Warnung**, der Eintrag wird trotzdem gespeichert |

**Pausenregel (Arbeitszeitgesetz)** für eigene Einträge, bezogen auf die Zeit von Start bis Ende:

| Anwesenheit | Mindestpause |
|---|---|
| unter 6 Stunden | keine |
| ab 6 Stunden | 30 Minuten |
| ab 9 Stunden | 45 Minuten |

Eine Pause mit Sekunden wird in der Warnung genau angezeigt, z. B.
„WARNUNG: Pause (0:29:59h) < gesetzl. Minimum (0,50h)!“.

### 3.3 Ändern und löschen

Im Tab **Einträge** hat jede Karte die Symbole **Bearbeiten** und **Löschen**. Bearbeiten öffnet das Formular
**Eintrag bearbeiten**; ein unverändert gespeicherter Eintrag behält Pause und Remote-Stunden exakt. Löschen fragt
nach („Wirklich löschen?“) und meldet „Eintrag gelöscht“ samt Änderung der Gleitzeit.

Etiketten an der Karte: **Remote**, **Büro** oder **Gemischt**, **PDF Import** (aus einem Nachweis) und
**bearbeitet** (von Hand geändert).

---

## 4. Industriezeit (Dezimalstunden) und Kopieren

Viele Zeiterfassungen erwarten Stunden mit zwei Nachkommastellen („Industriezeit“, IZ). Die App zeigt diesen Wert
bei jedem Eintrag direkt neben Kommen–Gehen, im Tab **Einträge** und in den letzten Einträgen.

![Einträge auf dem Handy mit Sekunden, Industriezeit und Aufteilung](../../screenshots/05-entries-industrial-time.png)

*Abbildung 3: Einträge mit Sekunden, Industriezeit und Aufteilung remote/Büro.*

- **`8,01 IZ`** (gefüllte Marke): die Industriezeit des Tages. Hat ein Tag mehrere Einträge, trägt der früheste
  Eintrag den Tageswert **`8,00 IZ Tag`**; die weiteren Einträge zeigen ihren eigenen Wert gestrichelt.
- **⏱ 8:00:18:** die exakte Netto-Dauer in Stunden:Minuten:Sekunden.
- **Gemischte Tage** (ein gemischter Eintrag oder Remote- und Büro-Einträge am selben Tag) zeigen in einer eigenen
  Zeile die Aufteilung **= 🏠 4,24 + 🏢 3,76**. Der Remote-Anteil wird aus den exakten Sekunden gerundet, der
  Büro-Anteil ist *Tageswert minus Remote-Anteil*. Beide ergeben zusammen immer genau den Tageswert.
- **Antippen kopiert** den Wert in die Zwischenablage (deutsch mit Komma, z. B. `8,26`; englisch mit Punkt).
  „8,26 kopiert“ bestätigt es.

**Wie wird gerundet?** Die App rechnet intern in ganzen Sekunden. Erst die Anzeige rundet einmal auf 0,01 h
(= 36 Sekunden), Hälften von null weg. Beispiel: 7:50:00 h = 28 200 s = 7,8333 h → **7,83**. Summen werden aus den
exakten Sekunden gebildet und dann gerundet.

---

## 5. Zeitnachweis importieren (PDF)

### 5.1 Ablauf

1. **⋮ → PDF importieren** und die PDF-Datei des Zeitnachweises auswählen (Android-Dateiauswahl).
2. Der Dialog **PDF importieren** zeigt:
    - oben die Nachweis-Prüfung, z. B. „2 Tage unvollständig“ bzw. „Hinweise zum Nachweis“ mit Datum und Grund
      (Abschnitt 6) – nur ein Hinweis, der Import bleibt möglich,
    - „n Einträge gefunden:“ mit Datum und Kommen–Gehen jeder Buchung; Remote-Buchungen sind hervorgehoben und mit
      *Remote* markiert,
    - unter **Hinweise:** Zeilen, die nicht übernommen werden können.
3. **Alle importieren** übernimmt die Buchungen; **Abbrechen** verwirft. Die Meldung nennt die Zahl der
   importierten Einträge, davon remote, und ggf. „eigene Einträge bestätigt“. Danach zeigt die App den Monat des
   Nachweises.

Mehrere Nachweise auf einmal (z. B. ein ganzes Jahr) lädt **⋮ → Mehrere Nachweise importieren**, siehe
Abschnitt 5.4.

### 5.2 Was gelesen wird

- jede Buchung (Kommen/Gehen) mit Arbeitsort (remote oder im Büro),
- die Pause, die das Zeitsystem abzieht (aus allen Buchungen eines Tages berechnet; importierte Einträge bekommen
  deshalb keine Pausenwarnung),
- der **Stichtag** und der **Gleitzeit-Saldo** (Monatsbeginn, Änderung, Stand),
- die je Tag angerechneten Stunden, Abwesenheiten und die Meldungen des Zeitsystems (für die Prüfung).

Deutsche und englische Zeitnachweise werden erkannt. Der Text muss markierbar sein (keine Scans).

### 5.3 Erneuter Import und eigene Einträge

- Ein **neuerer Nachweis** desselben Monats korrigiert früher importierte Buchungen: gleiche Buchungen werden
  aktualisiert, überschnittene Importe ersetzt (z. B. andere Endzeit oder anderer Arbeitsort nach einer Korrektur im
  Zeitsystem). Doppelte Einträge entstehen nicht.
- **Eigene Einträge** mit genau den Zeiten einer Buchung werden übernommen und gelten als bestätigt
  („… eigene Einträge bestätigt“).
- Eigene Einträge mit **anderen** Zeiten werden nie ersetzt. Die überschneidende Buchung wird dann nicht übernommen,
  und die Meldung nennt sie, z. B. „Eigener Eintrag 08:00-16:30 weicht vom Nachweis 08:00-17:00 ab – bitte prüfen“.
  Korrigieren oder löschen Sie den Eintrag und importieren Sie den Nachweis erneut.
- Ein älterer Nachweis überschreibt nie den Gleitzeit-Saldo eines neueren.

### 5.4 Mehrere Nachweise auf einmal

Seit 1.3.5 lädt die App bis zu **36 Zeitnachweise** in einem Schritt, mit denselben Regeln wie die Desktop-App.

1. **⋮ → Mehrere Nachweise importieren**; in der Android-Dateiauswahl mehrere PDF-Dateien markieren (lange tippen)
   und **Auswählen**.
2. Der Dialog **Mehrere Nachweise** zeigt oben die Zusammenfassung („5 Dateien, 3 Monate, 45 Tage, 3 Fehler,
   3 Warnungen“) und darunter je Datei eine Karte, nach Monat sortiert (Dateien ohne Monat zuletzt):
    - Monat und Dateiname,
    - Status **In Ordnung**, **Bitte prüfen (Warnung)** oder **Fehler: wird nicht importiert** (als Text, nicht
      nur als Farbe),
    - Zusammenfassung („23 Tage, 185,00 h netto, 74,00 h remote“),
    - die Fehler und Warnungen mit Datum,
    - die Befunde der Nachweis-Prüfung (Abschnitt 6).
3. Monate ohne Warnung sind vorausgewählt (**Importieren**). Ein Monat mit Warnung wird nur übernommen, wenn Sie
   **Trotz Warnung importieren** ankreuzen – das ist die Bestätigung. Monate mit Fehler sind nicht wählbar.
4. **Ausgewählte Monate importieren (n)**. Die Meldung nennt „n Monate importiert, m abgelehnt“ und je abgelehntem
   Monat den Grund. Danach zeigt die App den neuesten importierten Monat.

Regeln:

- Höchstens 36 Dateien, je höchstens 10 MB, höchstens 120 Monate auf einmal.
- Die Monate werden in der Reihenfolge ihres Nachweis-Zeitraums übernommen, egal in welcher Reihenfolge Sie die
  Dateien wählen. Ein Monat wird **ganz oder gar nicht** übernommen.
- **Fehler** (Monat wird nicht importiert): keine PDF, Datei zu groß, Nachweis nicht lesbar, Monat nicht eindeutig
  erkannt, Nachweis über mehrere Monate, keine Buchungen, Monat oder Datum in der Zukunft, ungültiges Datum oder
  ungültige Uhrzeit, Ende nicht nach Beginn, überschneidende Buchungen, mehrere Dateien für denselben Monat,
  Überschneidung mit einem eigenen Eintrag.
- **Warnungen** (Import nach Bestätigung): Monat nur aus dem Dateinamen erkannt, Buchung an Wochenende/Feiertag
  (wird nach Bestätigung übernommen), mehr als 10 Stunden netto an einem Tag, Monat ist schon in der Historie,
  eigene Einträge des Monats bleiben erhalten.
- Ein **neuerer Nachweis** ersetzt die früher importierten Buchungen seines Monats (von Hand bearbeitete Importe
  bleiben, solange keine neue Buchung sie überschneidet). Eigene Einträge mit genau den Zeiten einer Buchung gelten
  als bestätigt.
- Der **Gleitzeit-Saldo** kommt aus dem neuesten Nachweis; jeder Monat bekommt seinen Punkt im Gleitzeit-Verlauf.
- Die **Nachweis-Prüfung** wird je Monat gespeichert.
- Anders als auf dem Desktop bleiben die Monate in den Tageseinträgen; die Historie ändert sich erst mit **Monat
  abschließen** (Abschnitt 8.2). Die Quote wird nie geändert.

---

## 6. Offene Punkte (Nachweis-Prüfung)

Nach jedem Import prüft die App jeden Arbeitstag (Tag mit Soll-Stunden) des Nachweises:

| Befund | Bedeutung | Farbe |
|---|---|---|
| Kommen fehlt / Gehen fehlt | eine Buchung mit nur einer Uhrzeit | rot |
| Meldung des Zeitsystems | z. B. „Gehen kann nicht abgegrenzt werden“ oder „Mitarbeiter nicht anwesend“ (ohne Abwesenheit) | rot |
| keine Arbeitszeit gebucht | Arbeitstag ohne Buchung und ohne Abwesenheit | rot |
| nur Vormittag / nur Nachmittag gebucht | alle Buchungen enden bis 13:00 bzw. beginnen ab 12:00, keine Abwesenheit deckt den Rest ab | rot |
| Buchungszeile nicht lesbar | eine Zeile des Nachweises konnte nicht gelesen werden | rot |
| vom System automatisch geschlossen | bitte die Zeiten prüfen | gelb |
| Unterbrechung von x h | Lücke über 1,5 Stunden zwischen zwei Buchungen | gelb |
| Stunden weichen vom Nachweis ab | die Buchungen ergeben mehr als 0,1 h andere Stunden als der Nachweis | gelb |

**Wo erscheinen die Befunde?** Im Import-Dialog, als roter/gelber Tag in der Wochenleiste, unter **Offene Punkte**
in der Übersicht, im Tab **Einträge** (auch Tage ohne Eintrag erscheinen dort mit „Kein Eintrag“), in der
Gleitzeit-Überwachung („Nachweis unvollständig: 3 Tage – Gleitzeit kann abweichen“) und im PDF-Monatsbericht.

**Was tun?**

- Den Tag antippen und die fehlende Zeit eintragen bzw. den Eintrag korrigieren. Ein neuer oder geänderter Eintrag
  an diesem Tag erledigt die Befunde *Kommen/Gehen fehlt*, *keine Arbeitszeit* und *nur Vormittag/Nachmittag*.
- **Geprüft** markiert einen Befund als erledigt; in der Liste erscheint dann **Geprüft ✓**, erneutes Tippen hebt
  die Markierung wieder auf.
- Ein neuerer Nachweis prüft den Monat erneut. Was Sie als geprüft markiert haben, bleibt geprüft, solange derselbe
  Befund wieder auftritt.

Der Import wird durch Befunde nie blockiert.

---

## 7. Gleitzeit: Überwachung, Plan und Verlauf

Der Tab **Verlauf** zeigt oben die **Gleitzeit-Überwachung** mit dem Plan, darunter den **Gleitzeit-Verlauf**,
die **Empfehlungen** und die **Monatsanalyse**. Ohne Nachweis steht dort „Noch kein Gleitzeit-Saldo. Lade einen
Zeitnachweis, dann überwacht die App die Grenze von 40 h am Monatsende.“

![Gleitzeit-Überwachung auf dem Handy: rot über 40 h, Plan bis Monatsende](../../screenshots/02-flextime-monitor.png)

*Abbildung 4: Gleitzeit-Überwachung über der Grenze.*

### 7.1 Saldo heute

**Gleitzeit heute** setzt sich so zusammen (alles sekundengenau):

- „Nachweis (Stichtag …)“: Stand des letzten Nachweises,
- „seitdem erfasst“: für jeden Tag nach dem Stichtag mit Einträgen Netto-Zeit minus Soll des Tages
  (höchstens 10 h pro Tag angerechnet),
- „Korrekturen“: von Hand geänderte Tage bis zum Stichtag (Netto minus im Nachweis angerechnet),
- „Gleittage“: minus Soll-Stunden jedes als Gleittag markierten Tages,
- „aus abgeschlossenen Monaten“: was abgeschlossene Monate beigetragen haben.

Unter **Seit dem Nachweis berücksichtigt** steht jeder Tag mit Begründung. Arbeitstage ohne Eintrag stehen unter
„Noch nicht erfasst“ – tragen Sie sie ein oder markieren Sie sie als Gleittag oder Urlaub. Ist der letzte Nachweis
älter als 31 Tage, bittet die App um einen aktuellen.

### 7.2 Grenzen und Ampel

| Saldo | Anzeige |
|---|---|
| bis 35 h | Grün · im Rahmen |
| über 35 h | Gelb · knapp |
| über 40 h | Rot · über der Grenze – „Du musst deinen Vorgesetzten (Teamleiter oder Abteilungsleiter) informieren.“ |
| über 60 h | was am Monatsende über 60 h liegt, wird gekappt und verfällt |
| unter −40 h | Gelb · im Minus (fehlende Buchungen prüfen) |
| unter −60 h | Rot · stark im Minus |

Entschieden wird auf den angezeigten Wert mit zwei Nachkommastellen: 40 h + 12 s zeigt 40,00 und ist nicht über der
Grenze, 40 h + 18 s zeigt 40,01 und ist es.

### 7.3 Plan bis Monatsende

„So bleibst du am Monatsende bei höchstens 40 h“ zeigt für jeden offenen Arbeitstag:

- **max. netto:** so viel dürfen Sie höchstens arbeiten (nie mehr als 10 h),
- **Gleitzeit:** die Änderung gegenüber dem Soll,
- **spätestens gehen:** Uhrzeit für Ihren üblichen Beginn (Median der letzten 10 Arbeitstage, sonst 08:00), z. B.
  „16:12 (Beginn 08:00)“, inklusive der Pause, die das Zeitsystem abzieht,
- **Planen:** Auswahl *Arbeiten*, *Gleittag* (kostet das Soll des Tages) oder *Urlaub* (neutral).

Darunter: „Mit diesem Plan endet der Monat bei …“ und ggf. „Alternative: n Gleittag(e) nehmen, dann endet der Monat
bei …“. Ist die Grenze nicht mehr erreichbar, sagt die App das; bei negativem Saldo zeigt sie, wie viele Stunden pro
offenem Arbeitstag fehlen, um über −40 h zu bleiben.

### 7.4 Verlauf, Empfehlungen, Monatsanalyse

![Gleitzeit-Verlauf auf dem Handy mit den Zonen](../../screenshots/04-flextime-trend.png)

*Abbildung 5: Gleitzeit-Verlauf mit gelben und roten Zonen.*

- **Gleitzeit-Verlauf:** Saldo am Monatsende je Nachweis als Kurve, Änderung im Monat als Balken, gelbe Zone
  (35 bis 40 h bzw. unter −40 h) und rote Zone (über 40 h bzw. unter −60 h), gestrichelt Monate ohne Nachweis;
  dazu Aktuell, Tiefstand, Höchststand und Status.
- **Empfehlungen** (Dringend / Empfohlen / Hinweis): z. B. wie viele Gleittage nötig wären, um unter 30 h zu
  kommen, oder wie viel früher Sie Feierabend machen müssten; Hinweise auf Tage über 10 h, Arbeit vor 06:00 oder
  nach 20:00 (zählt nicht) und Einträge an Wochenende oder Feiertag.
- **Monatsanalyse:** Monat über die Monats-Chips wählen: Saldo Monatsbeginn/-ende, Änderung (Nachweis) gegen
  „Netto minus Soll (Einträge)“, Differenz, Ø Netto pro Arbeitstag, Ø Beginn/Ende, längster Tag, Tabellen der Wochen
  und Tage mit Hinweisen. Die Tage werden auf 0,01 h addiert wie im Nachweis.

---

## 8. Remote-Quote, Monate und Quartale

### 8.1 Begriffe

- **Soll** = Arbeitstage × Soll-Stunden pro Tag. Wochenenden und bayerische Feiertage zählen nicht; der 24.12. ist
  frei, der 31.12. zählt halb.
- **Max Remote** = Soll × Quote (z. B. 160 h × 50 % = 80 h).
- **Ist Remote** = Remote-Stunden des Monats; **Verbleibend** = Max Remote − Ist Remote.

Ob ein Limit überschritten ist, wird auf die angezeigten Werte mit zwei Nachkommastellen entschieden.

### 8.2 Monat abschließen

Im Tab **Einträge** unten: **Monat abschließen** („Monat wirklich abschließen?“). Der angezeigte Monat

- kommt sortiert in die **Historie** (Monate über dem Limit mit rotem Hintergrund und „Überschritten“),
- verliert seine Tageseinträge; was sie zur Gleitzeit beigetragen haben, bleibt erhalten,
- wird ohne Einträge nicht in die Historie aufgenommen („enthält keine Einträge und wurde nicht in die Historie
  aufgenommen“).

Danach zeigt die App den Folgemonat.

### 8.3 Quote je Quartal

Wird der letzte Monat eines Quartals (März, Juni, September, Dezember) neu abgeschlossen, passt die App die Quote an:

- Remote-Zeit des Quartals **über** der Summe der Monatslimits → Quote −10 % (mindestens 40 %),
- sonst → Quote +10 % (höchstens 60 %).

Jeder Monat zählt mit seinem eigenen Limit; ein Quartal genau am Limit gilt als eingehalten. Wird ein Monat erneut
abgeschlossen (nur Aktualisierung), passt sich die Quote nicht ein zweites Mal an.

---

## 9. Berichte und Export (CSV, PDF)

### 9.1 Tab „Berichte“

- **Monatskarte:** Monat, Quartal und Quote (z. B. „Q4/2030 | Quote: 50,0%“).
- **Remote-Stunden:** Fortschrittsbalken („52 % genutzt“) und **Verbleibend** (grün, gelb unter 10 h, rot
  überschritten).
- **Soll**, **Max Remote**, **Ist Remote** und „GLZ-Saldo (Nachweis)“ mit Änderung und Stand (Σ).
- **Monat exportieren:** **CSV exportieren**, **PDF exportieren**.
- **Historie** mit **Abschlussbericht**: je abgeschlossenem Monat Remote/Limit und Quote.

**Abschlussbericht:** alle abgeschlossenen Monate nach Quartalen mit Bewertung: bis 90 % des Remote-Limits
**Gut: Limit eingehalten**, bis 100 % **Knapp eingehalten**, darüber **Überschritten**; dazu die Gleitzeit am
Quartalsende.

### 9.2 CSV-Export

**CSV exportieren** erzeugt `Export_<Monat>_<Jahr>.csv` und öffnet das Android-Teilen-Menü (Mail, Drive,
Dateien …). Spalten: `Datum, Start, Ende, Pause (min), Remote (h), Gesamt (h)`:

- Zeiten wie gespeichert (`08:00` oder `07:41:27`),
- Pause in ganzen Minuten (`30`), mit Sekunden als `M:SS` (`30:20`),
- Stunden mit Dezimalpunkt und immer 2 Nachkommastellen (`8.00`, `4.26`, `0.00`), aus den exakten Sekunden
  gerundet – wie in der CSV der Desktop-App.

### 9.3 PDF-Monatsbericht

**PDF exportieren** erzeugt `Monatsbericht_<Monat>_<Jahr>.pdf` (englisch `Monthly_report_…`) in der App-Sprache:
Soll-Stunden, Ist-Arbeitszeit, Ist-Remote, Max Remote, Quote, eine Tabelle aller Einträge und den Abschnitt
**Offene Punkte im Nachweis**. Lange Monate gehen auf mehrere Seiten.

Exportdateien liegen nur vorübergehend im App-Cache; beim nächsten Export werden ältere gelöscht.

---

## 10. Backup und Wiederherstellen

- **⋮ → Backup erstellen** speichert den gesamten Stand als `Backup_<Monat>_<Jahr>.json` und öffnet das
  Teilen-Menü – speichern Sie die Datei z. B. in „Dateien“ oder einem Cloud-Ordner Ihrer Wahl.
- **⋮ → Wiederherstellen:** JSON-Datei wählen. „Alle aktuellen Daten durch das Backup ersetzen?“ → **Ja**. Erfolg:
  „Daten wiederhergestellt“; zu große oder ungültige Dateien werden mit „Fehler beim Wiederherstellen“ abgelehnt.
- Ältere Backups lassen sich einlesen. Einträge mit Sekunden brauchen Version 1.3.2 oder neuer.
- Das Backup der Android-App hat ein eigenes Format; es ist nicht für die Desktop-App gedacht.

---

## 11. Einstellungen und „Über die App“

**⋮ → Einstellungen** öffnet ein Blatt von unten:

| Einstellung | Bedeutung |
|---|---|
| **Remote-Quote** | Schieberegler 40–60 % in Schritten von 5 % |
| **Soll-Stunden/Tag** | tägliche Soll-Zeit (Standard 8,0); **Speichern** übernimmt Quote und Soll |
| **Darstellung** | *Wie das System*, *Hell* oder *Dunkelmodus* |
| **Über die App** | öffnet den Dialog unten |
| **Gefahrenzone → Alles löschen** | setzt Historie, Einträge und Einstellungen zurück, auch die Gleitzeit-Überwachung (bis zum nächsten Nachweis); fragt vorher nach |

Die Sprache wechseln Sie über **⋮ → English** bzw. **Deutsch**.

**Über die App:** Version, Autor (ViMu475), Projekt-Link mit QR-Code und **Teilen**-Knopf, Lizenz (MIT),
Datenschutzerklärung und Kontakt.

---

## 12. Häufige Fragen

**Die PDF wird nicht erkannt („Keine Einträge gefunden“).**
Original-PDF verwenden (kein Scan, kein Passwort, Text markierbar). Deutsche und englische Zeitnachweise werden
erkannt; die Meldung unter „Hinweise:“ nennt Zeilen, die nicht gelesen werden konnten.

**Nach dem Import steht „… Fehler“ mit „Eigener Eintrag … weicht vom Nachweis … ab“.**
Ein eigener Eintrag überschneidet eine Buchung des Nachweises mit anderen Zeiten; diese Buchung wurde nicht
übernommen. Eintrag korrigieren oder löschen und den Nachweis erneut importieren.

**Warum weicht meine Gleitzeit vom Nachweis ab?**
Oft fehlen Tage nach dem Stichtag („Noch nicht erfasst“) oder es gibt offene Punkte. Tage eintragen oder als
Gleittag/Urlaub markieren und einen aktuellen Nachweis laden. Sekunden-Unterschiede zum Nachweis (der auf 0,01 h
rechnet) sind möglich.

**Die Vorschau im Formular weicht um 0,01 h vom gespeicherten Wert ab.**
Selten möglich; maßgeblich ist der Wert nach dem Speichern.

**Ein Eintrag am Samstag wird abgelehnt.**
Wochenenden und Feiertage sind für eigene Einträge gesperrt. Buchungen aus einem Nachweis werden auch an solchen
Tagen übernommen.

**Ich habe einen Eintrag gelöscht, der Befund bleibt „geprüft“.**
Das ist bekannt. Tippen Sie erneut auf **Geprüft ✓**, um die Markierung aufzuheben.

**Gehen meine Daten verloren, wenn ich die App deinstalliere?**
Ja. Die Daten liegen nur in der App. Erstellen Sie vorher ein Backup.

**Kann ich Handy und Desktop gemeinsam nutzen?**
Die Apps rechnen nach denselben Regeln, synchronisieren aber nicht. Importieren Sie denselben Zeitnachweis in
beiden Apps.
