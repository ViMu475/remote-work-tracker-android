#!/usr/bin/env python3
"""Writes the FICTIONAL time statements of the batch-import tests (release 1.3.5).

    <python> tools/make_batch_statements.py <output dir> [--pdf]

Invented values only (no person, no personnel number, no company). For every statement it writes the text
(`<name>.txt`, the lines of the statement, read by the shared Kotlin test `StatementBatchParityTest`) and with
`--pdf` (needs reportlab) the PDF (`<name>`), used for the desktop/Android parity run and on the emulator.

Two batches, imported one after the other into a state with three own entries (see OWN_ENTRIES):

batch 1  Zeitnachweis_2026-06_07.pdf   header over two months            -> error period_multi_month
         Zeitnachweis_2026-07.pdf      German, a Saturday booking, a day over 10 h, a split day, clock-out
                                       missing on 21.07 with a message, a gap of 2 h on 22.07
                                                                          -> warnings non_working_day, long_day;
                                                                             statement check: red 21.07, yellow 22.07
         TimeStatement_2026-08.pdf     English, clock-out missing on 12.08 and a message; an own entry clashes
                                                                          -> error overlaps_existing
         Zeitnachweis_2026-09_alt.pdf  September up to the key date 15.09; an own entry on 16.09 stays
                                                                          -> warning has_manual_entries
         Notiz.pdf                     no statement                       -> error parse_failed
batch 2  Zeitnachweis_20261001.pdf     no header, month from the file name -> warning period_from_filename
         Zeitnachweis_2026-09_neu.pdf  the whole of September, 03.09 corrected: replaces the older import
"""
import os
import sys
from datetime import date, timedelta

HOLIDAYS = {date(2026, 1, 1), date(2026, 1, 6), date(2026, 4, 3), date(2026, 4, 6), date(2026, 5, 1), date(2026, 5, 14),
            date(2026, 5, 25), date(2026, 6, 4), date(2026, 8, 15), date(2026, 10, 3), date(2026, 11, 1),
            date(2026, 12, 25), date(2026, 12, 26)}
WD_DE = ['MO', 'DI', 'MI', 'DO', 'FR', 'SA', 'SO']
WD_EN = ['MO', 'TU', 'WE', 'TH', 'FR', 'SA', 'SU']

# own entries typed by hand before batch 1 (date, start, end, break minutes)
OWN_ENTRIES = [
    ('2026-08-04', '09:00', '13:00', 0),     # clashes with the booking 08:00-16:30 of August
    ('2026-09-01', '08:00', '16:30', 30),    # exactly the booking of 01.09: confirmed, not a clash
    ('2026-09-16', '08:00', '16:30', 30),    # after the key date of the older September statement
]


def num(v):
    return f"{abs(v):.2f}".replace('.', ',') + ('-' if v < 0 else '')


def minutes(t):
    h, m = t.split(':')
    return int(h) * 60 + int(m)


def is_remote(day):
    return day.weekday() in (0, 3)                     # Mondays and Thursdays


def default_bookings(day):
    """Standard day: one booking, 08:00-16:30 (8.00 h net), Mondays until 17:00 (8.50 h)."""
    return [('08:00', '17:00' if day.weekday() == 0 else '16:30')]


def day_lines(day, bookings, lang, remote):
    wd = (WD_DE if lang == 'de' else WD_EN)[day.weekday()]
    label = f"{day.day:02d} {wd}"
    posting = 'Zeitbuchungen' if lang == 'de' else 'Time Postings'
    kind = 'Remote Work' if remote else ('Anwesend' if lang == 'de' else 'At work')
    planned = 0.0 if day.weekday() >= 5 or day in HOLIDAYS else 8.0
    if not bookings:
        if day in HOLIDAYS:
            return [f"{label}  {'Feiertag' if lang == 'de' else 'Public holiday'}"]
        return [label]
    gross = [(minutes(e) - minutes(s)) / 60 for s, e in bookings]
    span = (minutes(bookings[-1][1]) - minutes(bookings[0][0])) / 60
    worked = sum(gross)
    pause = 0.0 if worked <= 6 else (0.5 if worked <= 9 else 0.75)
    gap = span - worked
    credited = worked - max(0.0, pause - gap)
    out = []
    for i, (s, e) in enumerate(bookings):
        head = label if i == 0 else '   '
        tail = f"  {num(planned)}  {num(credited)}  {num(credited - planned)}  {num(0.0)}" if i == 0 else ''
        out.append(f"{head}  {posting} : {kind}  {s}  {e}  {num(gross[i])}{tail}")
    return out


def statement(lang, year, month, last_day, key_date, flex, special=None, header=True, extra=None, end=None):
    """Lines of a statement of year/month up to last_day; `special` maps a day to its bookings (list of pairs)."""
    special = special or {}
    first = date(year, month, 1)
    to = end or (date(year + (month == 12), month % 12 + 1, 1) - timedelta(days=1))
    out = ['Zeitnachweis (Beispiel, erfundene Daten)' if lang == 'de' else 'TimeStatement (example, invented data)']
    if header:
        out.append(f"vom {first:%d.%m.%Y} bis {to:%d.%m.%Y}" if lang == 'de' else f"from {first:%d.%m.%Y} to {to:%d.%m.%Y}")
    out.append(f"{'Stichtag' if lang == 'de' else 'Key Date'} {key_date:%d.%m.%Y}")
    out.append('')
    day = first
    while day.month == month and day.day <= last_day:
        if day.day in special:
            bookings = special[day.day]
        elif day.weekday() < 5 and day not in HOLIDAYS:
            bookings = default_bookings(day)
        else:
            bookings = []
        if isinstance(bookings, str):          # a raw line (incomplete booking)
            out.append(bookings)
        else:
            out += day_lines(day, bookings, lang, is_remote(day))
        day += timedelta(days=1)
    prev, curr, total = flex
    out.append('')
    if lang == 'de':
        out += [f"GLZ-Saldo Vorperiode  {num(prev)}", f"GLZ-Saldo akt. Periode  {num(curr)}", f"GLZ-Saldo Gesamt  {num(total)}"]
    else:
        out += [f"Monthly Overview for Key Date {key_date:%d.%m.%Y}", f"Flex. Bal. Prev. Period  {num(prev)}",
                f"Flextime Bal. Curr. Period  {num(curr)}", f"Flextime Balance Total  {num(total)}"]
    return out + (extra or [])


def files():
    july = statement('de', 2026, 7, 31, date(2026, 7, 31), (10.0, 2.5, 12.5), special={
        7: [('07:30', '12:00'), ('12:45', '17:00')],        # split day (Tuesday)
        11: [('09:00', '12:00')],                            # Saturday
        15: [('07:00', '18:30')],                            # 11.50 h booked: over 10 h net
        21: "21 DI  Zeitbuchungen : Anwesend  08:05  :  0,00  8,00  0,00  8,00-  0,00",   # clock-out missing
        22: [('07:00', '11:00'), ('13:00', '17:30')],        # a gap of 2 h between two bookings
    }, extra=['', 'Meldungen', '21.07.2026 Gehen kann nicht abgegrenzt werden'])
    august = statement('en', 2026, 8, 31, date(2026, 8, 31), (12.5, -1.0, 11.5), special={
        12: "12 WE  Time Postings : At work  08:13  :  0,00  8,00  0,00  8,00-  0,00",
    }, extra=['', 'Messages', '12.08.2026 Clock-out cannot be delimited'])
    sep_old = statement('de', 2026, 9, 15, date(2026, 9, 15), (11.5, 1.0, 12.5))
    sep_new = statement('de', 2026, 9, 30, date(2026, 9, 30), (11.5, 2.75, 14.25), special={3: [('08:00', '17:15')]})
    october = statement('de', 2026, 10, 31, date(2026, 10, 31), (14.25, 0.75, 15.0), header=False)
    two_months = statement('de', 2026, 6, 30, date(2026, 7, 31), (9.0, 1.0, 10.0), end=date(2026, 7, 31))
    note = ['Besprechungsnotiz (erfunden)', 'Themen: Planung, Urlaub, Raumbuchung', 'Keine Buchungen.']
    return {
        1: {'Zeitnachweis_2026-06_07.pdf': two_months, 'Zeitnachweis_2026-07.pdf': july,
            'TimeStatement_2026-08.pdf': august, 'Zeitnachweis_2026-09_alt.pdf': sep_old, 'Notiz.pdf': note},
        2: {'Zeitnachweis_20261001.pdf': october, 'Zeitnachweis_2026-09_neu.pdf': sep_new},
    }


def write_pdf(path, lines):
    from reportlab.pdfgen import canvas
    c = canvas.Canvas(path)
    y = 810
    for line in lines:
        if y < 40:
            c.showPage()
            y = 810
        c.setFont('Helvetica', 8)
        c.drawString(30, y, line)
        y -= 12
    c.save()


def main(out_dir, pdf):
    for batch, items in files().items():
        folder = os.path.join(out_dir, f'batch{batch}')
        os.makedirs(folder, exist_ok=True)
        for name, lines in items.items():
            with open(os.path.join(folder, name + '.txt'), 'w', encoding='utf-8') as f:
                f.write('\n'.join(lines) + '\n')
            if pdf:
                write_pdf(os.path.join(folder, name), lines)
    print(f"statements written to {out_dir}")


if __name__ == '__main__':
    main(os.path.abspath(sys.argv[1]), '--pdf' in sys.argv[2:])
