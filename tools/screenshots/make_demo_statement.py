#!/usr/bin/env python3
"""Writes the FICTIONAL time statement (PDF) of November 2030 for the feature screenshots.

    <python with reportlab> tools/screenshots/make_demo_statement.py <output.pdf>

Invented values only (no person, no personnel number): the same November as the demo state of the screenshot
test (androidApp/src/androidTest/.../screenshots/DemoData.kt) up to the key date Friday 22.11.2030.
Every day line ends with the columns hours / planned / credited / flex / overtime, as the parser expects. The hours
column is the length of the booking pair (break included), the credited column the net hours.
"""
import sys
from datetime import date, timedelta

HOLIDAYS = {date(2030, 11, 1)}
LONG_DAYS = {4, 5, 6, 7, 11, 12, 13, 14, 18}            # 08:00-17:00 (8.50 h net), the other days 08:00-16:30 (8.00 h net)
KEY_DATE = date(2030, 11, 22)
WEEKDAYS = ['MO', 'DI', 'MI', 'DO', 'FR', 'SA', 'SO']


def num(v):
    return f"{v:.2f}".replace('.', ',')


def lines():
    out = ["Zeitnachweis (Beispiel, erfundene Daten)",
           "vom 01.11.2030 bis 30.11.2030",
           f"Stichtag {KEY_DATE:%d.%m.%Y}",
           ""]
    day = date(2030, 11, 1)
    while day <= KEY_DATE:
        label = f"{day.day:02d} {WEEKDAYS[day.weekday()]}"
        if day in HOLIDAYS:
            out.append(f"{label}  Feiertag")
        elif day.weekday() >= 5:
            out.append(label)
        else:
            long_day = day.day in LONG_DAYS
            end = '17:00' if long_day else '16:30'
            hours = 8.5 if long_day else 8.0                 # credited (net, after the 30 min break)
            booked = hours + 0.5                             # Hrs column = length of the booking pair, as in real statements
            remote = day.weekday() == 0 or (day.weekday() == 3 and day.isocalendar()[1] % 2 == 0)  # Mon, Thu of even ISO weeks
            kind = 'Remote Work' if remote else 'Anwesend'
            out.append(f"{label}  Zeitbuchungen : {kind}  08:00  {end}  {num(booked)}  {num(8.0)}  {num(hours)}"
                       f"  {num(hours - 8.0)}  {num(0.0)}")
        day += timedelta(days=1)
    out += ["",
            "GLZ-Saldo Vorperiode  37,00",
            "GLZ-Saldo akt. Periode  4,50",
            "GLZ-Saldo Gesamt  41,50"]
    return out


def main(path):
    from reportlab.pdfgen import canvas
    c = canvas.Canvas(path)
    c.setFont('Helvetica', 9)
    y = 810
    for line in lines():
        c.drawString(36, y, line)
        y -= 14
    c.save()


if __name__ == '__main__':
    main(sys.argv[1])
