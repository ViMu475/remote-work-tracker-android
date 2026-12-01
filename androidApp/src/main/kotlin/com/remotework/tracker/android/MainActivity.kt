package com.remotework.tracker.android

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.remotework.tracker.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter

// Feature 5: Translations
internal val translations = mapOf(
    "de" to mapOf(
        "add_entry" to "Eintrag hinzufügen",
        "edit_entry" to "Eintrag bearbeiten",
        "settings" to "Einstellungen",
        "remote_quote" to "Remote-Quote",
        "target_hours" to "Soll-Stunden/Tag",
        "save" to "Speichern",
        "cancel" to "Abbrechen",
        "delete" to "Löschen",
        "close_month" to "Monat abschließen",
        "clear_all" to "Alles löschen",
        "entries" to "Einträge",
        "no_entries" to "Noch keine Einträge",
        "history" to "Historie",
        "final_report" to "Abschlussbericht",
        "close" to "Schließen",
        "report_empty" to "Noch keine abgeschlossenen Monate vorhanden.",
        "report_overall" to "Gesamt",
        "report_quarter_incomplete" to "unvollständig",
        "report_months" to "Monate",
        "report_months_over" to "Monate über Limit",
        "report_limit" to "Limit",
        "report_quota" to "Quote",
        "rating_good" to "Gut: Limit eingehalten",
        "rating_tight" to "Knapp eingehalten (über 90 % des Limits)",
        "rating_exceeded" to "Überschritten",
        "report_rule" to "Bewertung je Quartal: bis 90 % des Remote-Limits gut, bis 100 % knapp, darüber überschritten.",
        "soll" to "Soll",
        "max_remote" to "Max Remote",
        "flex_balance" to "GLZ-Saldo (Nachweis)",
        "ist_remote" to "Ist Remote",
        "remaining" to "Verbleibend",
        "confirm_delete" to "Wirklich löschen?",
        "confirm_close" to "Monat wirklich abschließen?",
        "pdf_import" to "PDF importieren",
        "remote_hours" to "Remote-Stunden",
        "available_months" to "Verfügbare Monate",
        "entry_saved" to "Eintrag gespeichert",
        "entry_deleted" to "Eintrag gelöscht",
        "all_deleted" to "Alles gelöscht",
        "clear_confirm" to "Wirklich alles löschen? Historie, Einträge und Einstellungen werden zurückgesetzt. Die Gleitzeit-Überwachung wird ebenfalls zurückgesetzt (bis zum nächsten Zeitnachweis).",
        "month_closed" to "abgeschlossen",
        "month_empty" to "enthält keine Einträge und wurde nicht in die Historie aufgenommen",
        "date_label" to "Datum (YYYY-MM-DD)",
        "start_label" to "Start (HH:MM)",
        "end_label" to "Ende (HH:MM)",
        "pause_label" to "Pause (Minuten)",
        "remote_label" to "Davon remote (h)",
        "import_all" to "Alle importieren",
        "entries_found" to "Einträge gefunden:",
        "notes" to "Hinweise:",
        "entries_imported" to "Einträge importiert",
        "remote_count" to "Remote",
        "own_confirmed" to "eigene Einträge bestätigt",
        "month_rejected" to "Monat nicht übernommen: eigene Einträge weichen vom Nachweis ab",
        "errors" to "Fehler",
        "no_entries_found" to "Keine Einträge gefunden",
        "record_time" to "Arbeitszeit erfassen",
        "quote_label" to "Quote",
        "csv_export" to "CSV exportieren",
        "pdf_report" to "PDF exportieren",
        "backup" to "Backup erstellen",
        "restore" to "Wiederherstellen",
        "backup_success" to "Backup erstellt",
        "restore_success" to "Daten wiederhergestellt",
        "restore_error" to "Fehler beim Wiederherstellen",
        "export_import" to "Export / Import",
        "net_hours" to "Netto",
        "invalid_number" to "Ungültige Zahl",
        "export_error" to "Export fehlgeschlagen",
        "restore_confirm" to "Alle aktuellen Daten durch das Backup ersetzen?",
        "confirm_yes" to "Ja",
        "language" to "Sprache wechseln",
        "dark_mode" to "Dunkelmodus",
        "empty_hint" to "Erfasse deinen ersten Arbeitstag, um die Remote-Quote zu verfolgen.",
        "first_entry" to "Ersten Eintrag erfassen",
        "danger_zone" to "Gefahrenzone",
        "invalid_date" to "Ungültiges Datum (JJJJ-MM-TT)",
        "invalid_time" to "Ungültige Zeitangabe!",
        "progress_desc" to "%s von %s Stunden",
        "used_percent" to "%s %% genutzt",
        "file_too_big" to "Datei zu groß oder nicht lesbar",
        "read_error" to "Lesefehler",
        "edit_entry_for" to "Eintrag %s bearbeiten",
        "delete_entry_for" to "Eintrag %s löschen",
        "report_month_one" to "Monat",
        "report_month_over_one" to "Monat über Limit",
        "report_quarter_one" to "Quartal",
        "report_quarters" to "Quartale",
        "report_remote" to "Remote",
        "pause_warning" to "WARNUNG: Pause (%sh) < gesetzl. Minimum (%sh)!",
        "switch_on" to "an",
        "switch_off" to "aus",
        "flex_title" to "Gleitzeit-Verlauf",
        "flex_none" to "Noch keine Gleitzeit-Daten. Laden Sie Zeitnachweise, um den Verlauf zu sehen.",
        "flex_chart_desc" to "Gleitzeit-Saldo pro Monat in Stunden. Aktuell %1\$s, Tiefstand %2\$s, Höchststand %3\$s.",
        "flex_legend_total" to "Saldo am Monatsende",
        "flex_legend_change" to "Änderung im Monat",
        "flex_band_yellow" to "Gelb: 35 bis 40 h bzw. unter −40 h",
        "flex_band_red" to "Rot: über 40 h bzw. unter −60 h",
        "flex_gap_note" to "Gestrichelt: Monate ohne Nachweis",
        "flex_latest" to "Aktuell",
        "flex_min" to "Tiefstand",
        "flex_max" to "Höchststand",
        "flex_status_label" to "Status",
        "flex_status_ok" to "Im grünen Bereich",
        "flex_status_yellow_pos" to "Gelb: über 35 h (knapp)",
        "flex_status_red_pos" to "Rot: über 40 h (Grenze)",
        "flex_status_yellow_neg" to "Gelb: unter −40 h",
        "flex_status_red_neg" to "Rot: unter −60 h",
        "flex_quarter_end" to "Gleitzeit Quartalsende",
        "flex_short" to "GLZ",
        "flex_advice_title" to "Empfehlungen",
        "flex_advice_as_of" to "Grundlage: Saldo %1\$s am Ende %2\$s. Ziel: unter %3\$s h.",
        "flex_month_title" to "Monatsanalyse",
        "advice_prio_high" to "Dringend",
        "advice_prio_medium" to "Empfohlen",
        "advice_prio_info" to "Hinweis",
        "advice_cap_cut" to "Das Saldo liegt über %1\$s h. Stunden über %1\$s h werden am Monatsende abgeschnitten (%2\$s h gehen verloren).",
        "advice_reduce" to "Das Saldo von %1\$s h liegt %2\$s h über der Grenze von %3\$s h. Am Monatsende darf es höchstens %3\$s h sein. Ziel: unter %4\$s h, also %5\$s h abbauen.",
        "advice_near_limit" to "Das Saldo von %1\$s h liegt nur %2\$s h unter der Grenze von %3\$s h. Ein Puffer bis %4\$s h wäre sicherer (%5\$s h abbauen).",
        "advice_flex_days" to "Gleitzeittage nehmen: %1\$s Tage à %2\$s h (volle Tage: %3\$s, dazu %4\$s h).",
        "advice_shorter_days" to "Oder früher Feierabend machen: %1\$s h pro Tag an jedem der %2\$s Arbeitstage bis %3\$s.",
        "advice_approval" to "Liegt das Saldo über %1\$s h, musst du deinen Vorgesetzten (Teamleiter oder Abteilungsleiter) informieren.",
        "advice_trend_up" to "Das Saldo wächst im Schnitt um %1\$s h pro Monat. Ohne Gegenmaßnahme ist die gelbe Grenze von %2\$s h in etwa %3\$s Monaten erreicht.",
        "advice_trend_up_over" to "Das Saldo wächst im Schnitt um %1\$s h pro Monat und steigt ohne Gegenmaßnahme weiter.",
        "advice_long_days" to "Tage mit mehr als %1\$s h im letzten Monat: %2\$s. Tagesenden und Pausen prüfen, solche Tage vermeiden.",
        "advice_daily_surplus" to "Im Schnitt %1\$s h mehr als das Soll von %2\$s h pro Tag, das sind rund %3\$s h im Monat.",
        "advice_weekend_work" to "Einträge an Wochenende oder Feiertag: %1\$s. Dafür ist eine vorherige Genehmigung nötig.",
        "advice_outside_window" to "Tage mit Arbeit vor 06:00 oder nach 20:00 Uhr: %1\$s. Diese Zeiten zählen nicht ins Gleitzeitkonto.",
        "advice_build_up" to "Das Saldo ist negativ (%1\$s h). Zum Ausgleich %2\$s h mehr arbeiten oder Fehlbuchungen prüfen.",
        "advice_check_missing" to "Das Saldo von %1\$s h ist stark negativ. Eventuell fehlen Arbeitszeiten: Buchungen prüfen (sechs Wochen rückwirkend selbst änderbar).",
        "advice_on_track" to "Das Saldo von %1\$s h liegt im grünen Bereich. Keine Maßnahme nötig.",
        "fm_balance_start" to "Saldo Monatsbeginn",
        "fm_balance_end" to "Saldo Monatsende",
        "fm_change_sap" to "Änderung (Nachweis)",
        "fm_change_calc" to "Netto minus Soll (Einträge)",
        "fm_difference" to "Differenz",
        "fm_avg_day" to "Ø Netto pro Arbeitstag",
        "fm_avg_times" to "Ø Beginn / Ende",
        "fm_longest" to "Längster Tag",
        "fm_long_days" to "Tage über 10 h",
        "fm_outside" to "Vor 06:00 / nach 20:00",
        "fm_non_working" to "Wochenende / Feiertag",
        "fm_missing" to "Werktage ohne Eintrag",
        "fm_diff_hint" to "Die Differenz entsteht durch Tage ohne Eintrag (Urlaub, Gleitzeittag, Abwesenheit) und die Rundung des Nachweises.",
        "fm_weeks" to "Wochen",
        "fm_days" to "Tage",
        "fm_week_short" to "KW",
        "fm_col_net" to "Netto",
        "fm_col_soll" to "Soll",
        "fm_col_delta" to "Δ Soll",
        "fm_col_balance" to "Saldo",
        "fm_flag_no_entry" to "kein Eintrag",
        "fm_flag_long_day" to "über 10 h",
        "fm_flag_early" to "vor 06:00",
        "fm_flag_late" to "nach 20:00",
        "fm_flag_non_working_day" to "Wochenende/Feiertag",
        "fm_no_data" to "Für diesen Monat sind keine Tageseinträge mehr vorhanden (zum Beispiel nach „Monat abschließen“). Es gelten die Zahlen des Nachweises.",
        "fm_incomplete" to "Der Monat läuft noch: das Soll zählt nur bis heute.",
        "location" to "Arbeitsort",
        "loc_remote" to "Remote Work",
        "loc_office" to "Büro (At work)",
        "loc_mixed" to "Gemischt",
        "badge_office" to "Büro",
        "badge_mixed" to "Gemischt",
        "edited_badge" to "bearbeitet",
        "pdf_import_badge" to "PDF Import",
        "fmon_title" to "Gleitzeit-Überwachung",
        "fmon_none" to "Noch kein Gleitzeit-Saldo. Lade einen Zeitnachweis, dann überwacht die App die Grenze von 40 h am Monatsende.",
        "fmon_today" to "Gleitzeit heute",
        "fmon_statement" to "Nachweis (Stichtag %1\$s)",
        "fmon_since" to "seitdem erfasst",
        "fmon_carried" to "aus abgeschlossenen Monaten (bis %1\$s)",
        "fmon_corrections" to "Korrekturen",
        "fmon_flex_taken" to "Gleittage",
        "fmon_limit_line" to "Grenze am Monatsende: höchstens %1\$s h",
        "fmon_over_now" to "%1\$s h über der Grenze",
        "fmon_must" to "Deine Gleitzeit liegt %1\$s h über der Grenze von %2\$s h. Du musst deinen Vorgesetzten (Teamleiter oder Abteilungsleiter) informieren.",
        "fmon_previous_over" to "Ende %1\$s lag der Saldo bei %2\$s, über der Grenze von %3\$s h.",
        "fmon_unrecorded" to "Noch nicht erfasst (%1\$s): Trage diese Tage ein oder markiere sie als Gleittag oder Urlaub, sonst stimmt der Saldo nicht.",
        "fmon_plan_title" to "So bleibst du am Monatsende bei höchstens %1\$s h",
        "fmon_plan_none" to "Keine offenen Arbeitstage mehr in diesem Monat.",
        "fmon_col_max" to "max. netto",
        "fmon_col_delta" to "Gleitzeit",
        "fmon_col_leave" to "spätestens gehen",
        "fmon_col_plan" to "Planen",
        "fmon_kind_work" to "Arbeiten",
        "fmon_kind_flex_day" to "Gleittag",
        "fmon_kind_leave" to "Urlaub",
        "fmon_leave_at" to "%1\$s (Beginn %2\$s)",
        "fmon_plan_end" to "Mit diesem Plan endet der Monat bei %1\$s.",
        "fmon_plan_unreachable" to "Mit den offenen Arbeitstagen nicht mehr erreichbar: Der Monat endet bei mindestens %1\$s.",
        "fmon_flex_alt" to "Alternative: %1\$s Gleittag(e) nehmen, dann endet der Monat bei %2\$s.",
        "fmon_preview" to "Gleitzeit nach diesem Eintrag: %1\$s",
        "fmon_preview_over" to "über der Grenze von %1\$s h, bis Monatsende abbauen",
        "fmon_confirm_over" to "Mit diesem Eintrag liegt deine Gleitzeit bei %1\$s, über der Grenze von %2\$s h. Dann musst du deinen Vorgesetzten (Teamleiter oder Abteilungsleiter) informieren. Trotzdem speichern?",
        "fmon_err" to "Fehler beim Speichern: ",
        "fmon_saved" to "Gleitzeit %1\$s → %2\$s",
        "fmon_changes_title" to "Seit dem Nachweis berücksichtigt",
        "fmon_entered" to "eingetragen",
        "fmon_basis_soll" to "Soll %1\$s h",
        "fmon_basis_credited" to "im Nachweis angerechnet %1\$s h",
        "fmon_reason_soll" to "%1\$s h eingetragen, Soll %2\$s h",
        "fmon_reason_credited" to "%1\$s h am Tag, im Nachweis angerechnet %2\$s h",
        "fmon_reason_not_counted" to "Tag liegt im Nachweis, zählt nicht extra",
        "fmon_old_statement" to "Dein letzter Nachweis reicht nur bis %1\$s (%2\$s Tage her). Lade einen aktuellen Zeitnachweis, damit die Gleitzeit stimmt.",
        "fmon_and_more" to "und %1\$s weitere",
        "fmon_cap_now" to "Deine Gleitzeit liegt %1\$s h über %2\$s h. Was am Monatsende über %2\$s h liegt, wird gekappt und verfällt.",
        "fmon_negative" to "Dein Saldo liegt mit %1\$s unter −40 h (gelb). Prüfe fehlende Buchungen (vergessenes Stempeln, Urlaub, Gleittage).",
        "fmon_negative_red" to "Dein Saldo liegt mit %1\$s unter −60 h (rot). Prüfe fehlende Buchungen (vergessenes Stempeln, Urlaub, Gleittage).",
        "fmon_negative_need" to "Um am Monatsende über −40 h zu liegen, fehlen %1\$s h, also %2\$s h pro offenem Arbeitstag mehr.",
        "fmon_negative_unreachable" to "Bis zum Monatsende kommst du nicht mehr über −40 h (es fehlen %1\$s h)."
    ),
    "en" to mapOf(
        "add_entry" to "Add Entry",
        "edit_entry" to "Edit Entry",
        "settings" to "Settings",
        "remote_quote" to "Remote Quota",
        "target_hours" to "Target Hours/Day",
        "save" to "Save",
        "cancel" to "Cancel",
        "delete" to "Delete",
        "close_month" to "Close Month",
        "clear_all" to "Clear All",
        "entries" to "Entries",
        "no_entries" to "No entries yet",
        "history" to "History",
        "final_report" to "Final Report",
        "close" to "Close",
        "report_empty" to "No closed months yet.",
        "report_overall" to "Total",
        "report_quarter_incomplete" to "incomplete",
        "report_months" to "months",
        "report_months_over" to "months over limit",
        "report_limit" to "Limit",
        "report_quota" to "Quota",
        "rating_good" to "Good: within the limit",
        "rating_tight" to "Tight (above 90 % of the limit)",
        "rating_exceeded" to "Exceeded",
        "report_rule" to "Rating per quarter: up to 90 % of the remote limit good, up to 100 % tight, above that exceeded.",
        "soll" to "Target",
        "max_remote" to "Max Remote",
        "flex_balance" to "Flextime balance (statement)",
        "ist_remote" to "Actual Remote",
        "remaining" to "Remaining",
        "confirm_delete" to "Really delete?",
        "confirm_close" to "Really close this month?",
        "pdf_import" to "Import PDF",
        "remote_hours" to "Remote Hours",
        "available_months" to "Available Months",
        "entry_saved" to "Entry saved",
        "entry_deleted" to "Entry deleted",
        "all_deleted" to "All deleted",
        "clear_confirm" to "Really delete everything? History, entries and settings will be reset. The flextime monitor is reset as well (until the next time statement).",
        "month_closed" to "closed",
        "month_empty" to "has no entries and was not added to the history",
        "date_label" to "Date (YYYY-MM-DD)",
        "start_label" to "Start (HH:MM)",
        "end_label" to "End (HH:MM)",
        "pause_label" to "Pause (Minutes)",
        "remote_label" to "Remote part (h)",
        "import_all" to "Import All",
        "entries_found" to "Entries found:",
        "notes" to "Notes:",
        "entries_imported" to "Entries imported",
        "remote_count" to "Remote",
        "own_confirmed" to "own entries confirmed",
        "month_rejected" to "Month not taken over: own entries differ from the statement",
        "errors" to "Errors",
        "no_entries_found" to "No entries found",
        "record_time" to "Record Work Time",
        "quote_label" to "Quota",
        "csv_export" to "Export CSV",
        "pdf_report" to "Export PDF",
        "backup" to "Create backup",
        "restore" to "Restore",
        "backup_success" to "Backup created",
        "restore_success" to "Data restored",
        "restore_error" to "Error restoring data",
        "export_import" to "Export / Import",
        "net_hours" to "Net",
        "invalid_number" to "Invalid number",
        "export_error" to "Export failed",
        "restore_confirm" to "Replace all current data with the backup?",
        "confirm_yes" to "Yes",
        "language" to "Switch language",
        "dark_mode" to "Dark mode",
        "empty_hint" to "Record your first work day to track your remote quota.",
        "first_entry" to "Record first entry",
        "danger_zone" to "Danger zone",
        "invalid_date" to "Invalid date (YYYY-MM-DD)",
        "invalid_time" to "Invalid time!",
        "progress_desc" to "%s of %s hours",
        "used_percent" to "%s %% used",
        "file_too_big" to "File too large or not readable",
        "read_error" to "Read error",
        "edit_entry_for" to "Edit entry %s",
        "delete_entry_for" to "Delete entry %s",
        "report_month_one" to "month",
        "report_month_over_one" to "month over limit",
        "report_quarter_one" to "quarter",
        "report_quarters" to "quarters",
        "report_remote" to "Remote",
        "pause_warning" to "WARNING: break (%sh) shorter than statutory minimum (%sh)!",
        "switch_on" to "on",
        "switch_off" to "off",
        "flex_title" to "Flextime trend",
        "flex_none" to "No flextime data yet. Load time statements to see the trend.",
        "flex_chart_desc" to "Flextime balance per month in hours. Current %1\$s, lowest %2\$s, highest %3\$s.",
        "flex_legend_total" to "Balance at month end",
        "flex_legend_change" to "Change during the month",
        "flex_band_yellow" to "Yellow: 35 to 40 h or below −40 h",
        "flex_band_red" to "Red: above 40 h or below −60 h",
        "flex_gap_note" to "Dashed: months without a statement",
        "flex_latest" to "Current",
        "flex_min" to "Lowest",
        "flex_max" to "Highest",
        "flex_status_label" to "Status",
        "flex_status_ok" to "In the green zone",
        "flex_status_yellow_pos" to "Yellow: above 35 h (close)",
        "flex_status_red_pos" to "Red: above 40 h (limit)",
        "flex_status_yellow_neg" to "Yellow: below −40 h",
        "flex_status_red_neg" to "Red: below −60 h",
        "flex_quarter_end" to "Flextime at quarter end",
        "flex_short" to "Flex",
        "flex_advice_title" to "Recommendations",
        "flex_advice_as_of" to "Based on: balance %1\$s at the end of %2\$s. Goal: below %3\$s h.",
        "flex_month_title" to "Month analysis",
        "advice_prio_high" to "Urgent",
        "advice_prio_medium" to "Recommended",
        "advice_prio_info" to "Note",
        "advice_cap_cut" to "The balance is above %1\$s h. Hours above %1\$s h are cut off at the end of the month (%2\$s h are lost).",
        "advice_reduce" to "The balance of %1\$s h is %2\$s h above the limit of %3\$s h. At the end of the month it must be at most %3\$s h. Goal: below %4\$s h, so reduce %5\$s h.",
        "advice_near_limit" to "The balance of %1\$s h is only %2\$s h below the limit of %3\$s h. A buffer down to %4\$s h would be safer (reduce %5\$s h).",
        "advice_flex_days" to "Take flextime days: %1\$s days of %2\$s h (full days: %3\$s, plus %4\$s h).",
        "advice_shorter_days" to "Or finish earlier: %1\$s h per day on each of the %2\$s working days until %3\$s.",
        "advice_approval" to "If the balance is above %1\$s h, you must inform your supervisor (team leader or head of department).",
        "advice_trend_up" to "The balance grows by %1\$s h per month on average. Without counter-measures the yellow limit of %2\$s h is reached in about %3\$s months.",
        "advice_trend_up_over" to "The balance grows by %1\$s h per month on average and keeps rising without counter-measures.",
        "advice_long_days" to "Days with more than %1\$s h last month: %2\$s. Check the end of the day and breaks, avoid such days.",
        "advice_daily_surplus" to "On average %1\$s h more than the target of %2\$s h per day, about %3\$s h per month.",
        "advice_weekend_work" to "Entries on a weekend or holiday: %1\$s. They need prior approval.",
        "advice_outside_window" to "Days with work before 06:00 or after 20:00: %1\$s. These hours do not count towards flextime.",
        "advice_build_up" to "The balance is negative (%1\$s h). To compensate, work %2\$s h more or check wrong bookings.",
        "advice_check_missing" to "The balance of %1\$s h is strongly negative. Working hours may be missing: check the bookings (you can change them yourself up to six weeks back).",
        "advice_on_track" to "The balance of %1\$s h is in the green zone. No action needed.",
        "fm_balance_start" to "Balance at start of month",
        "fm_balance_end" to "Balance at end of month",
        "fm_change_sap" to "Change (statement)",
        "fm_change_calc" to "Net minus target (entries)",
        "fm_difference" to "Difference",
        "fm_avg_day" to "Avg net per working day",
        "fm_avg_times" to "Avg start / end",
        "fm_longest" to "Longest day",
        "fm_long_days" to "Days above 10 h",
        "fm_outside" to "Before 06:00 / after 20:00",
        "fm_non_working" to "Weekend / holiday",
        "fm_missing" to "Working days without an entry",
        "fm_diff_hint" to "The difference comes from days without an entry (leave, flextime day, absence) and the rounding of the statement.",
        "fm_weeks" to "Weeks",
        "fm_days" to "Days",
        "fm_week_short" to "Wk",
        "fm_col_net" to "Net",
        "fm_col_soll" to "Target",
        "fm_col_delta" to "Δ target",
        "fm_col_balance" to "Balance",
        "fm_flag_no_entry" to "no entry",
        "fm_flag_long_day" to "over 10 h",
        "fm_flag_early" to "before 06:00",
        "fm_flag_late" to "after 20:00",
        "fm_flag_non_working_day" to "weekend/holiday",
        "fm_no_data" to "There are no daily entries left for this month (for example after \"close month\"). The figures of the statement apply.",
        "fm_incomplete" to "The month is still running: the target only counts until today.",
        "location" to "Work location",
        "loc_remote" to "Remote work",
        "loc_office" to "Office (at work)",
        "loc_mixed" to "Mixed",
        "badge_office" to "Office",
        "badge_mixed" to "Mixed",
        "edited_badge" to "edited",
        "pdf_import_badge" to "PDF import",
        "fmon_title" to "Flextime monitor",
        "fmon_none" to "No flextime balance yet. Load a time statement and the app watches the 40 h limit at the end of the month.",
        "fmon_today" to "Flextime today",
        "fmon_statement" to "Statement (key date %1\$s)",
        "fmon_since" to "recorded since",
        "fmon_carried" to "from closed months (until %1\$s)",
        "fmon_corrections" to "Corrections",
        "fmon_flex_taken" to "Flextime days",
        "fmon_limit_line" to "Limit at the end of the month: at most %1\$s h",
        "fmon_over_now" to "%1\$s h above the limit",
        "fmon_must" to "Your flextime is %1\$s h above the limit of %2\$s h. You must inform your supervisor (team leader or head of department).",
        "fmon_previous_over" to "At the end of %1\$s the balance was %2\$s, above the limit of %3\$s h.",
        "fmon_unrecorded" to "Not recorded yet (%1\$s): enter these days or mark them as flextime day or leave, otherwise the balance is wrong.",
        "fmon_plan_title" to "How to stay at %1\$s h or less at the end of the month",
        "fmon_plan_none" to "No open working days left this month.",
        "fmon_col_max" to "max. net",
        "fmon_col_delta" to "Flextime",
        "fmon_col_leave" to "leave at the latest",
        "fmon_col_plan" to "Plan",
        "fmon_kind_work" to "Work",
        "fmon_kind_flex_day" to "Flextime day",
        "fmon_kind_leave" to "Leave",
        "fmon_leave_at" to "%1\$s (start %2\$s)",
        "fmon_plan_end" to "With this plan the month ends at %1\$s.",
        "fmon_plan_unreachable" to "No longer possible with the open working days: the month ends at %1\$s at least.",
        "fmon_flex_alt" to "Alternative: take %1\$s flextime day(s), then the month ends at %2\$s.",
        "fmon_preview" to "Flextime after this entry: %1\$s",
        "fmon_preview_over" to "above the limit of %1\$s h, reduce by the end of the month",
        "fmon_confirm_over" to "With this entry your flextime is %1\$s, above the limit of %2\$s h. Then you must inform your supervisor (team leader or head of department). Save anyway?",
        "fmon_err" to "Error while saving: ",
        "fmon_saved" to "Flextime %1\$s → %2\$s",
        "fmon_changes_title" to "Counted since the statement",
        "fmon_entered" to "entered",
        "fmon_basis_soll" to "target %1\$s h",
        "fmon_basis_credited" to "credited in the statement %1\$s h",
        "fmon_reason_soll" to "%1\$s h entered, target %2\$s h",
        "fmon_reason_credited" to "%1\$s h on the day, credited in the statement %2\$s h",
        "fmon_reason_not_counted" to "day is in the statement, not counted again",
        "fmon_old_statement" to "Your latest statement only goes up to %1\$s (%2\$s days ago). Load a current time statement so the flextime is right.",
        "fmon_and_more" to "and %1\$s more",
        "fmon_cap_now" to "Your flextime is %1\$s h above %2\$s h. Whatever is above %2\$s h at the end of the month is cut off and lost.",
        "fmon_negative" to "Your balance of %1\$s is below −40 h (yellow). Check for missing bookings (forgotten clock-in, leave, flextime days).",
        "fmon_negative_red" to "Your balance of %1\$s is below −60 h (red). Check for missing bookings (forgotten clock-in, leave, flextime days).",
        "fmon_negative_need" to "To be above −40 h at the end of the month you need %1\$s h more, %2\$s h more per open working day.",
        "fmon_negative_unreachable" to "You can no longer get above −40 h by the end of the month (%1\$s h missing)."
    )
)

internal fun t(key: String, lang: String): String = translations[lang]?.get(key) ?: key

/** Content column width on wide screens (landscape, tablets). */
private val MaxContentWidth = 640.dp

class MainActivity : ComponentActivity() {

    private lateinit var repository: TrackerRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val storage = LocalStorage(applicationContext)
        repository = TrackerRepository(storage)

        setContent {
            val state = remember { mutableStateOf(repository.loadState()) }
            val dark = state.value.darkMode
            // The app bar is the brand colour (dark indigo in light mode, light indigo in dark mode):
            // status bar icons must contrast with it; the navigation bar is transparent over the page.
            DisposableEffect(dark) {
                val transparent = AndroidColor.TRANSPARENT
                enableEdgeToEdge(
                    statusBarStyle = if (dark) SystemBarStyle.light(transparent, transparent) else SystemBarStyle.dark(transparent),
                    navigationBarStyle = if (dark) SystemBarStyle.dark(transparent) else SystemBarStyle.light(transparent, transparent)
                )
                onDispose { }
            }
            RemoteWorkTrackerTheme(darkMode = dark) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    TrackerApp(repository, state)
                }
            }
        }
    }
}

@Composable
private fun largeFont(): Boolean = LocalDensity.current.fontScale > 1.15f

private val ButtonMinHeight = 48.dp

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        color = color,
        modifier = modifier.semantics { heading() }
    )
}

/** Toggle with Switch role and a spoken state (real DarkMode icons are not in the bundled icon set). */
@Composable
private fun TopBarToggle(checked: Boolean, label: String, lang: String, onChange: (Boolean) -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .semantics {
                contentDescription = label
                stateDescription = if (checked) t("switch_on", lang) else t("switch_off", lang)
            },
        contentAlignment = Alignment.Center
    ) { content() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackerApp(repository: TrackerRepository, stateHolder: MutableState<TrackerState>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var state by stateHolder
    val lang = state.language
    // dialog and edit state survives rotation / process death
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var showClearConfirm by rememberSaveable { mutableStateOf(false) }
    var showFinalReport by rememberSaveable { mutableStateOf(false) }
    var showFlexDialog by rememberSaveable { mutableStateOf(false) }
    var showCloseConfirm by rememberSaveable { mutableStateOf(false) }
    var pendingDeleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var showSettingsSheet by rememberSaveable { mutableStateOf(false) }
    var editingEntryId by rememberSaveable { mutableStateOf<String?>(null) }
    var editDatum by rememberSaveable { mutableStateOf("") }
    var editStart by rememberSaveable { mutableStateOf("") }
    var editEnd by rememberSaveable { mutableStateOf("") }
    var editPause by rememberSaveable { mutableStateOf("") }
    var editRemote by rememberSaveable { mutableStateOf("") }
    var editLocation by rememberSaveable { mutableStateOf(WorkLocations.REMOTE) }
    // not saveable (large objects), recreated on demand
    var pendingRestore by remember { mutableStateOf<TrackerState?>(null) }
    var showPdfResultDialog by remember { mutableStateOf(false) }
    var pdfParseResult by remember { mutableStateOf<PdfParseResult?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    val pdfParser = remember { PdfParser(context.applicationContext) }
    // the daily flextime monitor: derived from the state (and today's date), never stored
    val monitor = remember(state) { FlexMonitor.compute(state) }

    // Get available months from entries
    val availableMonths = remember(state.dailyRecords) {
        repository.getMonthsFromEntries(state)
    }
    val currentMonthNum = MonthNames.getMonthNumber(state.aktuellerMonat)
    val currentMonthEntries = remember(state.dailyRecords, state.aktuellesJahr, currentMonthNum) {
        repository.getEntriesForMonth(state, state.aktuellesJahr, currentMonthNum).sortedByDescending { it.datum }
    }

    fun switchToMonthOf(datum: String, from: TrackerState): TrackerState {
        val year = datum.substring(0, 4).toIntOrNull() ?: return from
        val month = datum.substring(5, 7).toIntOrNull() ?: return from
        return repository.switchToMonth(from, year, month)
    }

    fun openNewEntryDialog() {
        editingEntryId = null
        showAddDialog = true
    }

    // File work happens off the main thread; failures are reported instead of crashing
    fun shareFile(buildFile: () -> java.io.File, mime: String, chooserTitle: String, successMessage: String? = null) {
        scope.launch {
            busy = true
            try {
                val file = withContext(Dispatchers.IO) { buildFile() }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(intent, chooserTitle))
                if (successMessage != null) message = successMessage
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = t("export_error", lang)
            } finally {
                busy = false
            }
        }
    }

    val pdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                busy = true
                val result = withContext(Dispatchers.IO) { pdfParser.parsePdf(uri) }
                busy = false
                pdfParseResult = result
                if (result.entries.isNotEmpty()) {
                    showPdfResultDialog = true
                } else {
                    message = result.errors.firstOrNull() ?: t("no_entries_found", lang)
                }
            }
        }
    }

    // Restore launcher: read + validate off the main thread, then ask before replacing the data
    val restoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                busy = true
                val result = withContext(Dispatchers.IO) {
                    try {
                        val json = context.contentResolver.openInputStream(uri)?.use { readTextLimited(it, 5_000_000) }
                        if (json == null) OperationResult(error = t("file_too_big", lang))
                        else repository.restoreState(json)
                    } catch (e: Exception) {
                        OperationResult(error = e.message ?: t("read_error", lang))
                    }
                }
                busy = false
                val restored = result.state
                if (restored != null) {
                    pendingRestore = restored
                } else {
                    message = "${t("restore_error", lang)}${result.error?.let { ": $it" } ?: ""}"
                }
            }
        }
    }

    LaunchedEffect(message) {
        val m = message
        if (m != null) {
            snackbarHostState.showSnackbar(m)
            message = null
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "Remote Work Tracker",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary
                ),
                actions = {
                    // Language toggle
                    IconButton(
                        modifier = Modifier.semantics {
                            contentDescription = t("language", lang)
                            stateDescription = if (state.language == "de") "Deutsch" else "English"
                        },
                        onClick = {
                            val newLang = if (state.language == "de") "en" else "de"
                            state = state.copy(language = newLang)
                            repository.saveState(state)
                        }
                    ) {
                        Text(
                            if (state.language == "de") "EN" else "DE",
                            color = MaterialTheme.colorScheme.onPrimary,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    // Dark mode toggle
                    TopBarToggle(
                        checked = state.darkMode,
                        label = t("dark_mode", lang),
                        lang = lang,
                        onChange = {
                            state = state.copy(darkMode = it)
                            repository.saveState(state)
                        }
                    ) {
                        Text(
                            if (state.darkMode) "☀" else "☽",
                            color = MaterialTheme.colorScheme.onPrimary,
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                    // Settings
                    IconButton(onClick = { showSettingsSheet = true }) {
                        Icon(Icons.Default.Settings, contentDescription = t("settings", lang))
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { openNewEntryDialog() },
                modifier = Modifier.semantics { contentDescription = t("add_entry", lang) },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text(t("add_entry", lang)) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = MaxContentWidth)
                .fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (busy) {
                item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            }

            // Month Selector (if multiple months available)
            if (availableMonths.size > 1) {
                item {
                    MonthSelectorRow(
                        months = availableMonths,
                        currentYear = state.aktuellesJahr,
                        currentMonthNum = MonthNames.getMonthNumber(state.aktuellerMonat),
                        onMonthSelected = { year, monthNum ->
                            state = repository.switchToMonth(state, year, monthNum)
                            repository.saveState(state)
                        },
                        lang = lang
                    )
                }
            }

            // Month Overview
            item {
                MonthOverviewCard(state.currentMonthData, monthNameText(state.aktuellerMonat, lang), state.aktuellesJahr, state.currentQuartal, lang)
            }

            // Remote Hours Progress
            item {
                RemoteProgressCard(state.currentMonthData, lang)
            }

            // Quick Stats
            item {
                QuickStatsRow(state.currentMonthData, lang)
                FlexBalanceLine(state.gleitzeitSaldo, lang)
                if (Flextime.series(state).isNotEmpty()) {
                    OutlinedButton(
                        onClick = { showFlexDialog = true },
                        modifier = Modifier.padding(top = 8.dp).heightIn(min = ButtonMinHeight)
                    ) {
                        Text(t("flex_title", lang), maxLines = 1)
                    }
                }
            }

            // Flextime monitor: balance today, notices and the plan for the rest of the month
            item {
                FlexMonitorCard(monitor, lang) { datum, kind ->
                    val result = FlexMonitor.setFreeDay(state, datum, kind)
                    val newState = result.state
                    if (newState != null) {
                        state = newState
                        repository.saveState(state)
                    } else {
                        message = t("fmon_err", lang) + (result.error ?: "")
                    }
                }
            }

            // Current Month Entries
            item {
                SectionTitle(
                    "${t("entries", lang)} (${monthNameText(state.aktuellerMonat, lang)} ${state.aktuellesJahr})",
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            if (currentMonthEntries.isEmpty()) {
                item {
                    EmptyState(lang, onAdd = { openNewEntryDialog() })
                }
            } else {
                items(currentMonthEntries, key = { it.id }) { entry ->
                    WorkEntryCard(
                        entry = entry,
                        lang = lang,
                        onDelete = { pendingDeleteId = entry.id },
                        onEdit = {
                            editingEntryId = entry.id
                            editDatum = entry.datum
                            editStart = entry.startTime
                            editEnd = entry.endTime
                            editPause = minutesText(entry.pauseMinutes)
                            editLocation = WorkLocations.of(entry)
                            editRemote = if (editLocation == WorkLocations.MIXED) entry.remoteStundenHeute.toString() else ""
                            showAddDialog = true
                        }
                    )
                }
            }

            // Primary action of the month
            item {
                Button(
                    onClick = { showCloseConfirm = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = ButtonMinHeight),
                    enabled = currentMonthEntries.isNotEmpty()
                ) {
                    Text(t("close_month", lang))
                }
            }

            // History
            if (state.monatlicheHistorie.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SectionTitle(t("history", lang), modifier = Modifier.weight(1f))
                        OutlinedButton(
                            onClick = { showFinalReport = true },
                            modifier = Modifier.heightIn(min = ButtonMinHeight)
                        ) {
                            Text(t("final_report", lang), maxLines = 1)
                        }
                    }
                }
                items(FinalReport.sortHistory(state.monatlicheHistorie, newestFirst = true)) { month ->
                    HistoryCard(month, lang)
                }
            }

            // Export / Import Section (secondary, at the bottom)
            item {
                ExportImportCard(
                    lang = lang,
                    onCsv = {
                        val snapshot = state
                        shareFile(
                            buildFile = {
                                val monthNum = MonthNames.getMonthNumber(snapshot.aktuellerMonat)
                                val csv = repository.generateCsv(snapshot, snapshot.aktuellesJahr, monthNum)
                                newExportFile(context, "Export_${snapshot.aktuellerMonat}_${snapshot.aktuellesJahr}.csv")
                                    .also { it.writeText(csv) }
                            },
                            mime = "text/csv",
                            chooserTitle = t("csv_export", lang)
                        )
                    },
                    onPdfReport = {
                        val snapshot = state
                        shareFile(
                            buildFile = {
                                val monthNum = MonthNames.getMonthNumber(snapshot.aktuellerMonat)
                                val entries = repository.getEntriesForMonth(snapshot, snapshot.aktuellesJahr, monthNum)
                                ReportGenerator.generateMonthlyPdf(context, snapshot.currentMonthData, entries, snapshot.language)
                            },
                            mime = "application/pdf",
                            chooserTitle = t("pdf_report", lang)
                        )
                    },
                    onBackup = {
                        val snapshot = state
                        shareFile(
                            buildFile = {
                                newExportFile(context, "Backup_${snapshot.aktuellerMonat}_${snapshot.aktuellesJahr}.json")
                                    .also { it.writeText(repository.serializeState(snapshot)) }
                            },
                            mime = "application/json",
                            chooserTitle = t("backup", lang),
                            successMessage = t("backup_success", lang)
                        )
                    },
                    onRestore = { restoreLauncher.launch(arrayOf("application/json")) },
                    onPdfImport = { pdfLauncher.launch(arrayOf("application/pdf")) }
                )
            }

            // Danger zone
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = appCardColors(container = MaterialTheme.colorScheme.background),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            t("danger_zone", lang),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.semantics { heading() }
                        )
                        Button(
                            onClick = { showClearConfirm = true },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ),
                            modifier = Modifier.fillMaxWidth().heightIn(min = ButtonMinHeight)
                        ) {
                            Text(t("clear_all", lang))
                        }
                    }
                }
            }

            // room for the extended FAB
            item { Spacer(modifier = Modifier.height(88.dp)) }
        }
        }
    }

    pendingDeleteId?.let { id ->
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            title = { Text(t("delete", lang)) },
            text = { Text(t("confirm_delete", lang)) },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDeleteId = null
                        val before = monitor?.current
                        state = repository.deleteEntry(state, id)
                        repository.saveState(state)
                        message = t("entry_deleted", lang) + flexSavedNote(before, FlexMonitor.compute(state), null, lang)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.heightIn(min = ButtonMinHeight)
                ) { Text(t("delete", lang)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteId = null }, modifier = Modifier.heightIn(min = ButtonMinHeight)) { Text(t("cancel", lang)) }
            }
        )
    }

    if (showFinalReport) {
        FinalReportDialog(FinalReport.build(state.monatlicheHistorie, Flextime.series(state)), lang) { showFinalReport = false }
    }

    if (showFlexDialog) {
        FlexDialog(state, lang) { showFlexDialog = false }
    }

    if (showCloseConfirm) {
        AlertDialog(
            onDismissRequest = { showCloseConfirm = false },
            title = { Text(t("close_month", lang)) },
            text = { Text("${t("confirm_close", lang)} (${monthNameText(state.aktuellerMonat, lang)} ${state.aktuellesJahr})") },
            confirmButton = {
                Button(
                    onClick = {
                        showCloseConfirm = false
                        val closedName = monthNameText(state.aktuellerMonat, lang)
                        if (!repository.monthHasEntries(state, state.aktuellesJahr, currentMonthNum)) {
                            message = "$closedName ${t("month_empty", lang)}"
                        } else {
                            val (newState, quarterMsg) = repository.closeSpecificMonth(state, state.aktuellesJahr, currentMonthNum)
                            state = newState
                            repository.saveState(state)
                            message = "$closedName ${t("month_closed", lang)}" + (quarterMsg?.let { "\n$it" } ?: "")
                        }
                    },
                    modifier = Modifier.heightIn(min = ButtonMinHeight)
                ) { Text(t("confirm_yes", lang)) }
            },
            dismissButton = {
                TextButton(onClick = { showCloseConfirm = false }, modifier = Modifier.heightIn(min = ButtonMinHeight)) { Text(t("cancel", lang)) }
            }
        )
    }

    pendingRestore?.let { restored ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text(t("restore", lang)) },
            text = { Text(t("restore_confirm", lang)) },
            confirmButton = {
                Button(
                    onClick = {
                        pendingRestore = null
                        state = restored
                        repository.saveState(state)
                        message = t("restore_success", lang)
                    },
                    modifier = Modifier.heightIn(min = ButtonMinHeight)
                ) { Text(t("confirm_yes", lang)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestore = null }, modifier = Modifier.heightIn(min = ButtonMinHeight)) { Text(t("cancel", lang)) }
            }
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text(t("clear_all", lang)) },
            text = { Text(t("clear_confirm", lang)) },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirm = false
                        state = repository.clearAllHistory(state)
                        repository.saveState(state)
                        message = t("all_deleted", lang)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.heightIn(min = ButtonMinHeight)
                ) { Text(t("delete", lang)) }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }, modifier = Modifier.heightIn(min = ButtonMinHeight)) { Text(t("cancel", lang)) }
            }
        )
    }

    // Add/Edit Entry Dialog
    if (showAddDialog) {
        AddEntryDialog(
            lang = lang,
            isEditing = editingEntryId != null,
            initialDatum = if (editingEntryId != null) editDatum else null,
            initialStart = if (editingEntryId != null) editStart else null,
            initialEnd = if (editingEntryId != null) editEnd else null,
            initialPause = if (editingEntryId != null) editPause else null,
            initialRemote = if (editingEntryId != null) editRemote else null,
            initialLocation = if (editingEntryId != null) editLocation else repository.loadLastLocation(),
            preview = { datum, start, end, pause ->
                entryPreview(state, monitor, datum, start, end, pause, editingEntryId)
            },
            onDismiss = {
                showAddDialog = false
                editingEntryId = null
            },
            onAdd = { datum, start, end, pause, remote, location ->
                val id = editingEntryId
                val preview = entryPreview(state, monitor, datum, start, end, pause, id)
                val before = monitor?.current
                val result = if (id != null) {
                    repository.updateEntry(state, id, datum, start, end, pause, remote, location)
                } else {
                    repository.addWorkEntry(state, datum, start, end, pause, remote, location)
                }
                val newState = result.state
                if (newState != null) {
                    state = if (id == null) switchToMonthOf(datum, newState) else newState
                    repository.saveState(state)
                    if (id == null) repository.saveLastLocation(location)
                    message = t("entry_saved", lang) + flexSavedNote(before, FlexMonitor.compute(state), preview, lang)
                    showAddDialog = false
                    editingEntryId = null
                    null
                } else {
                    result.error ?: t("errors", lang)
                }
            }
        )
    }

    // Settings Bottom Sheet
    if (showSettingsSheet) {
        SettingsBottomSheet(
            state = state,
            lang = lang,
            onDismiss = { showSettingsSheet = false },
            onSave = { newQuote, newSollStunden ->
                val result = repository.updateSettings(state, newQuote, newSollStunden)
                val newState = result.state
                if (newState != null) {
                    state = newState
                    repository.saveState(state)
                    showSettingsSheet = false
                    null
                } else {
                    result.error ?: t("errors", lang)
                }
            }
        )
    }

    val parseResult = pdfParseResult
    if (showPdfResultDialog && parseResult != null) {
        PdfImportDialog(
            result = parseResult,
            lang = lang,
            onDismiss = {
                showPdfResultDialog = false
                pdfParseResult = null
            },
            onImport = { entries ->
                // bookings and flextime balance (with key date and credited hours) of the statement; an earlier
                // import that a booking overlaps is corrected, an own entry with the same times is confirmed,
                // an older statement keeps the newer balance
                val result = repository.importStatement(state, entries, parseResult.flexBalance)
                state = result.state
                // Show the month of the statement that was just loaded, even if every entry in it
                // was already there (otherwise the screen would keep showing the old month).
                entries.maxOfOrNull { it.datum }?.let { state = switchToMonthOf(it, state) }
                repository.saveState(state)
                message = statementImportMessage(result, lang)
                showPdfResultDialog = false
                pdfParseResult = null
            }
        )
    }
}

/** The message after importing a statement: bookings taken over (remote), own entries confirmed, the first errors; or that the month was rejected. */
internal fun statementImportMessage(result: StatementImportResult, lang: String): String {
    val errors = result.errors
    if (result.rejected) {
        return t("month_rejected", lang) + " (${errors.size} ${t("errors", lang)})\n" + errors.take(3).joinToString("\n") +
            if (errors.size > 3) "\n…" else ""
    }
    return "${result.imported} ${t("entries_imported", lang)} (${result.remote} ${t("remote_count", lang)})" +
        (if (result.confirmed > 0) ", ${result.confirmed} ${t("own_confirmed", lang)}" else "") +
        if (errors.isNotEmpty()) {
            ", ${errors.size} ${t("errors", lang)}\n" + errors.take(3).joinToString("\n") +
                if (errors.size > 3) "\n…" else ""
        } else ""
}

@Composable
private fun EmptyState(lang: String, onAdd: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(t("no_entries", lang), style = MaterialTheme.typography.titleMedium)
        Text(
            t("empty_hint", lang),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedButton(onClick = onAdd, modifier = Modifier.heightIn(min = ButtonMinHeight)) {
            Text(t("first_entry", lang))
        }
    }
}

@Composable
private fun ExportImportCard(
    lang: String,
    onCsv: () -> Unit,
    onPdfReport: () -> Unit,
    onBackup: () -> Unit,
    onRestore: () -> Unit,
    onPdfImport: () -> Unit
) {
    val stacked = largeFont()
    @Composable
    fun Btn(label: String, onClick: () -> Unit, modifier: Modifier) {
        OutlinedButton(
            onClick = onClick,
            modifier = modifier.heightIn(min = ButtonMinHeight),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
        ) { Text(label) }
    }
    Card(modifier = Modifier.fillMaxWidth(), colors = appCardColors()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                t("export_import", lang),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )
            if (stacked) {
                Btn(t("csv_export", lang), onCsv, Modifier.fillMaxWidth())
                Btn(t("pdf_report", lang), onPdfReport, Modifier.fillMaxWidth())
                Btn(t("backup", lang), onBackup, Modifier.fillMaxWidth())
                Btn(t("restore", lang), onRestore, Modifier.fillMaxWidth())
                Btn(t("pdf_import", lang), onPdfImport, Modifier.fillMaxWidth())
            } else {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Btn(t("csv_export", lang), onCsv, Modifier.weight(1f).fillMaxHeight())
                    Btn(t("pdf_report", lang), onPdfReport, Modifier.weight(1f).fillMaxHeight())
                }
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Btn(t("backup", lang), onBackup, Modifier.weight(1f).fillMaxHeight())
                    Btn(t("restore", lang), onRestore, Modifier.weight(1f).fillMaxHeight())
                }
                Btn(t("pdf_import", lang), onPdfImport, Modifier.fillMaxWidth())
            }
        }
    }
}

// Feature 2: Settings Bottom Sheet
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsBottomSheet(
    state: TrackerState,
    lang: String,
    onDismiss: () -> Unit,
    /** Returns an error message if the values were rejected (the sheet then stays open). */
    onSave: (Double, Double) -> String?
) {
    var quoteValue by rememberSaveable { mutableStateOf(state.individuelleQuoteProzent.toFloat()) }
    var sollStunden by rememberSaveable { mutableStateOf(minutesText(state.sollStundenProTag)) }
    var sollInvalid by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .imePadding()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            SectionTitle(t("settings", lang))

            // Remote Quote Slider
            Text("${t("remote_quote", lang)}: ${quoteValue.toInt()}%", style = MaterialTheme.typography.bodyLarge)
            Slider(
                value = quoteValue,
                onValueChange = { quoteValue = it },
                valueRange = 40f..60f,
                steps = 3, // 45, 50, 55 between 40 and 60
                modifier = Modifier.fillMaxWidth()
            )

            // Soll-Stunden TextField (accepts "7,5" and "7.5")
            OutlinedTextField(
                value = sollStunden,
                onValueChange = { sollStunden = it; sollInvalid = false; error = null },
                label = { Text(t("target_hours", lang)) },
                isError = sollInvalid,
                supportingText = if (sollInvalid) ({ Text(t("invalid_number", lang)) }) else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            Button(
                onClick = {
                    val parsed = parseDecimalOrNull(sollStunden)
                    if (parsed == null) {
                        sollInvalid = true
                    } else {
                        error = onSave(quoteValue.toDouble(), parsed)
                    }
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = ButtonMinHeight)
            ) {
                Text(t("save", lang))
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
fun PdfImportDialog(
    result: PdfParseResult,
    lang: String,
    onDismiss: () -> Unit,
    onImport: (List<ParsedWorkEntry>) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("pdf_import", lang)) },
        text = {
            Column {
                Text(
                    "${result.entries.size} ${t("entries_found", lang)}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                LazyColumn(
                    modifier = Modifier.heightIn(max = 300.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(result.entries) { entry ->
                        val container = if (entry.isRemote) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                        val content = if (entry.isRemote) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                        Card(
                            colors = appCardColors(container, content),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(8.dp).semantics(mergeDescendants = true) {},
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${fmtDate(entry.datum, lang)}: ${entry.startTime} - ${entry.endTime}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                if (entry.isRemote) {
                                    Text(
                                        t("remote_count", lang),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
                if (result.errors.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        t("notes", lang),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.status.warning
                    )
                    result.errors.forEach { error ->
                        Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onImport(result.entries) },
                enabled = result.entries.isNotEmpty(),
                modifier = Modifier.heightIn(min = ButtonMinHeight)
            ) {
                Text(t("import_all", lang))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = ButtonMinHeight)) {
                Text(t("cancel", lang))
            }
        }
    )
}

@Composable
fun MonthOverviewCard(data: MonthData, month: String, year: Int, quartal: String, lang: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = appCardColors(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
    ) {
        Column(modifier = Modifier.padding(16.dp).semantics(mergeDescendants = true) {}) {
            Text(
                "$month $year",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                "$quartal | ${t("quote_label", lang)}: ${fmtL(data.individuelleQuote, 1, lang)}%",
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
fun RemoteProgressCard(data: MonthData, lang: String) {
    val progress = if (data.maxRemoteStunden > 0) {
        (data.istRemoteStundenLaufend / data.maxRemoteStunden).coerceIn(0.0, 1.0).toFloat()
    } else 0f

    val rawRemaining = data.maxRemoteStunden - data.istRemoteStundenLaufend
    val remaining = rawRemaining.coerceAtLeast(0.0)
    val status = MaterialTheme.status
    val scheme = MaterialTheme.colorScheme
    val (progressColor, onProgressColor) = when (remainingLevel(rawRemaining)) {
        RemainingLevel.OVER_QUOTA -> scheme.error to scheme.onError
        RemainingLevel.LOW -> status.warning to status.onWarning
        RemainingLevel.OK -> status.success to status.onSuccess
    }
    val used = fmtL(data.istRemoteStundenLaufend, 2, lang)
    val max = fmtL(data.maxRemoteStunden, 2, lang)
    val percent = if (data.maxRemoteStunden > 0) Math.round(data.istRemoteStundenLaufend / data.maxRemoteStunden * 100).toInt() else 0

    Card(modifier = Modifier.fillMaxWidth(), colors = appCardColors()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                t("remote_hours", lang),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )
            Spacer(modifier = Modifier.height(12.dp))

            LinearProgressIndicator(
                progress = progress,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .semantics { contentDescription = t("progress_desc", lang).format(used, max) },
                color = progressColor,
                trackColor = MaterialTheme.colorScheme.outlineVariant
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("${used}h", style = MaterialTheme.typography.bodyMedium)
                Text(
                    t("used_percent", lang).format("$percent"),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold
                )
                Text("${max}h", style = MaterialTheme.typography.bodyMedium)
            }

            Spacer(modifier = Modifier.height(12.dp))

            Surface(
                color = progressColor,
                contentColor = onProgressColor,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "${t("remaining", lang)}: ${fmtL(remaining, 2, lang)}h",
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun QuickStatsRow(data: MonthData, lang: String) {
    val items = listOf(
        t("soll", lang) to "${fmtL(data.sollStundenGesamt, 1, lang)}h",
        t("max_remote", lang) to "${fmtL(data.maxRemoteStunden, 1, lang)}h",
        t("ist_remote", lang) to "${fmtL(data.istRemoteStundenLaufend, 1, lang)}h"
    )
    if (largeFont()) {
        // large text: the three cards go below each other (label left, value right)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEach { (label, value) -> StatCard(label, value, Modifier.fillMaxWidth(), horizontal = true) }
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items.forEach { (label, value) -> StatCard(label, value, Modifier.weight(1f).fillMaxHeight()) }
        }
    }
}

/** Flextime balance of the last imported statement: current period and total, e.g. "+2.5h / Σ 12.0h". */
@Composable
fun FlexBalanceLine(balance: FlexBalance?, lang: String) {
    if (balance == null) return
    fun fmt(v: Double) = (if (v > 0) "+" else "") + fmtL(v, 2, lang) + "h"
    val parts = listOfNotNull(balance.current?.let { fmt(it) }, balance.total?.let { "Σ " + fmt(it) })
    if (parts.isEmpty()) return
    Text(
        "${t("flex_balance", lang)}: ${parts.joinToString("  ")}",
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(top = 8.dp)
    )
}

@Composable
fun StatCard(label: String, value: String, modifier: Modifier = Modifier, horizontal: Boolean = false) {
    Card(modifier = modifier, colors = appCardColors()) {
        if (horizontal) {
            Row(
                modifier = Modifier.padding(12.dp).fillMaxWidth().semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        } else {
            Column(
                modifier = Modifier.padding(12.dp).fillMaxWidth().semantics(mergeDescendants = true) {},
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun WorkEntryCard(entry: WorkEntry, lang: String, onDelete: () -> Unit, onEdit: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), colors = appCardColors()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                Text(fmtDate(entry.datum, lang), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("${entry.startTime} - ${entry.endTime}", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "${t("remote_count", lang)}: ${fmtL(entry.remoteStundenHeute, 2, lang)}h | ${t("net_hours", lang)}: ${fmtL(entry.totalStundenHeute, 2, lang)}h",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                    EntryBadge(locationBadgeText(entry, lang))
                    if (entry.source == SOURCE_PDF_IMPORT) {
                        EntryBadge("📄 ${t("pdf_import_badge", lang)}" + if (entry.edited) " · ${t("edited_badge", lang)}" else "")
                    }
                }
                entry.pauseWarning?.takeIf { entry.source != SOURCE_PDF_IMPORT }?.let {
                    Text(
                        localizePauseWarning(it, lang),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            Row {
                IconButton(onClick = onEdit) {
                    Icon(
                        Icons.Default.Edit,
                        contentDescription = t("edit_entry_for", lang).format(entry.datum),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = t("delete_entry_for", lang).format(entry.datum),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

/** "🏠 Remote", "🏢 Büro" or "🏠🏢 Gemischt" (older entries: the location follows from the hours). */
internal fun locationBadgeText(entry: WorkEntry, lang: String): String = when (WorkLocations.of(entry)) {
    WorkLocations.OFFICE -> "🏢 ${t("badge_office", lang)}"
    WorkLocations.MIXED -> "🏠🏢 ${t("badge_mixed", lang)}"
    else -> "🏠 ${t("remote_count", lang)}"
}

@Composable
private fun EntryBadge(text: String) {
    Text(
        text, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 8.dp, vertical = 2.dp)
    )
}

/** What saving the form does to the flextime balance (null without a monitor or with incomplete times). */
internal fun entryPreview(
    state: TrackerState, monitor: FlexMonitorResult?, datum: String, start: String, end: String, pause: Double?, editingId: String?
): EntryPreview? {
    if (monitor == null || pause == null || !isValidTime(start) || !isValidTime(end) || start.trim() == end.trim()) return null
    val net = maxOf(0.0, TrackerCalculations.calculateNetHours(start.trim(), end.trim(), pause).netHours)
    return FlexMonitor.previewEntry(state, monitor, datum.trim(), net, editingId)
}

@Composable
fun HistoryCard(month: MonthData, lang: String) {
    // Remote limit exceeded -> error container (same rule on every platform, see FinalReport)
    val over = FinalReport.isOverQuota(month)
    val scheme = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = if (over) appCardColors(scheme.errorContainer, scheme.onErrorContainer) else appCardColors()
    ) {
        Column(modifier = Modifier.padding(16.dp).semantics(mergeDescendants = true) {}) {
            Text(
                "${monthNameText(month.monat, lang)} ${month.jahr}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                "${t("remote_count", lang)}: ${fmtL(month.istRemoteStundenLaufend, 2, lang)}h / ${fmtL(month.maxRemoteStunden, 2, lang)}h",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                "${t("quote_label", lang)}: ${fmtL(month.tatsaechlicheRemoteQuote, 1, lang)}%",
                style = MaterialTheme.typography.bodyMedium
            )
            if (over) {
                // not by colour alone
                Text(t("rating_exceeded", lang), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEntryDialog(
    lang: String,
    isEditing: Boolean = false,
    initialDatum: String? = null,
    initialStart: String? = null,
    initialEnd: String? = null,
    initialPause: String? = null,
    initialRemote: String? = null,
    initialLocation: String = WorkLocations.REMOTE,
    /** The flextime balance after saving the form (datum, start, end, pause), or null. */
    preview: (String, String, String, Double?) -> EntryPreview? = { _, _, _, _ -> null },
    onDismiss: () -> Unit,
    /** Returns an error message if the entry was rejected (the dialog then stays open and shows it). */
    onAdd: (String, String, String, Double, Double?, String) -> String?
) {
    var datum by rememberSaveable { mutableStateOf(initialDatum ?: LocalDate.now().format(DateTimeFormatter.ISO_DATE)) }
    var start by rememberSaveable { mutableStateOf(initialStart ?: "08:00") }
    var end by rememberSaveable { mutableStateOf(initialEnd ?: "16:30") }
    var pause by rememberSaveable { mutableStateOf(initialPause ?: "30") }
    var remote by rememberSaveable { mutableStateOf(initialRemote ?: "") }
    var location by rememberSaveable { mutableStateOf(initialLocation) }
    var confirmOver by rememberSaveable { mutableStateOf<String?>(null) }
    var datumInvalid by rememberSaveable { mutableStateOf(false) }
    var startInvalid by rememberSaveable { mutableStateOf(false) }
    var endInvalid by rememberSaveable { mutableStateOf(false) }
    var pauseInvalid by rememberSaveable { mutableStateOf(false) }
    var remoteInvalid by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val scroll = rememberScrollState()
    // a rejected entry shows its message at the top of the form: make sure it is in view
    LaunchedEffect(error) { if (error != null) scroll.animateScrollTo(0) }

    val next = KeyboardOptions(imeAction = ImeAction.Next)
    val nextDecimal = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isEditing) t("edit_entry", lang) else t("record_time", lang)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(scroll).imePadding(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
                OutlinedTextField(
                    value = datum,
                    onValueChange = { datum = it; datumInvalid = false; error = null },
                    label = { Text(t("date_label", lang)) },
                    isError = datumInvalid,
                    supportingText = if (datumInvalid) ({ Text(t("invalid_date", lang)) }) else null,
                    keyboardOptions = next,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = start,
                        onValueChange = { start = it; startInvalid = false; error = null },
                        label = { Text(t("start_label", lang), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        isError = startInvalid,
                        supportingText = if (startInvalid) ({ Text(t("invalid_time", lang)) }) else null,
                        keyboardOptions = next,
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = end,
                        onValueChange = { end = it; endInvalid = false; error = null },
                        label = { Text(t("end_label", lang), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        isError = endInvalid,
                        supportingText = if (endInvalid) ({ Text(t("invalid_time", lang)) }) else null,
                        keyboardOptions = next,
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = pause,
                    onValueChange = { pause = it; pauseInvalid = false; error = null },
                    label = { Text(t("pause_label", lang)) },
                    isError = pauseInvalid,
                    supportingText = if (pauseInvalid) ({ Text(t("invalid_number", lang)) }) else null,
                    keyboardOptions = nextDecimal,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(t("location", lang), style = MaterialTheme.typography.labelLarge, modifier = Modifier.semantics { heading() })
                Column(Modifier.selectableGroup()) {
                    for ((key, label) in listOf(
                        WorkLocations.REMOTE to t("loc_remote", lang), WorkLocations.OFFICE to t("loc_office", lang),
                        WorkLocations.MIXED to t("loc_mixed", lang)
                    )) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = ButtonMinHeight)
                                .selectable(selected = location == key, role = Role.RadioButton, onClick = {
                                    location = key; error = null
                                    if (key != WorkLocations.MIXED) { remote = ""; remoteInvalid = false }
                                })
                                .testTag("location_$key"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = location == key, onClick = null)
                            Text(label, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
                // only a mixed day asks for the remote hours
                if (location == WorkLocations.MIXED) {
                    OutlinedTextField(
                        value = remote,
                        onValueChange = { remote = it; remoteInvalid = false; error = null },
                        label = { Text(t("remote_label", lang)) },
                        isError = remoteInvalid,
                        supportingText = if (remoteInvalid) ({ Text(t("invalid_number", lang)) }) else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("remote_hours")
                    )
                }
                val p = preview(datum, start, end, if (pause.isBlank()) 30.0 else parseDecimalOrNull(pause))
                if (p != null) {
                    Text(
                        flexPreviewText(p, lang), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                        color = if (isOverLimit(p)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("flex_preview").semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    // field-wise validation; blank pause = 30 min, blank remote = whole day
                    val pauseMinutes = if (pause.isBlank()) 30.0 else parseDecimalOrNull(pause)
                    val mixed = location == WorkLocations.MIXED
                    val remoteHours = if (!mixed || remote.isBlank()) null else parseDecimalOrNull(remote)
                    datumInvalid = !isValidIsoDate(datum)
                    startInvalid = !isValidTime(start)
                    endInvalid = !isValidTime(end)
                    pauseInvalid = pauseMinutes == null
                    remoteInvalid = mixed && remoteHours == null          // a mixed day needs its remote hours
                    if (!datumInvalid && !startInvalid && !endInvalid && pauseMinutes != null && !remoteInvalid) {
                        // ask first when the entry takes the flextime above the limit (and higher than before)
                        val p = preview(datum, start, end, pauseMinutes)
                        if (FlexMonitor.needsConfirmation(p)) confirmOver = flexConfirmText(p!!, lang)
                        else error = onAdd(datum.trim(), start.trim(), end.trim(), pauseMinutes, remoteHours, location)
                    }
                },
                modifier = Modifier.heightIn(min = ButtonMinHeight)
            ) {
                Text(t("save", lang))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = ButtonMinHeight)) {
                Text(t("cancel", lang))
            }
        }
    )

    confirmOver?.let { question ->
        AlertDialog(
            onDismissRequest = { confirmOver = null },
            title = { Text(t("fmon_title", lang)) },
            text = { Text(question) },
            confirmButton = {
                Button(
                    onClick = {
                        confirmOver = null
                        val pauseMinutes = if (pause.isBlank()) 30.0 else parseDecimalOrNull(pause)
                        val remoteHours = if (location != WorkLocations.MIXED || remote.isBlank()) null else parseDecimalOrNull(remote)
                        if (pauseMinutes != null) error = onAdd(datum.trim(), start.trim(), end.trim(), pauseMinutes, remoteHours, location)
                    },
                    modifier = Modifier.heightIn(min = ButtonMinHeight).testTag("confirm_over")
                ) { Text(t("confirm_yes", lang)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmOver = null }, modifier = Modifier.heightIn(min = ButtonMinHeight)) { Text(t("cancel", lang)) }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun MonthSelectorRow(
    months: List<Pair<Int, Int>>,
    currentYear: Int,
    currentMonthNum: Int,
    onMonthSelected: (Int, Int) -> Unit,
    lang: String
) {
    Card(modifier = Modifier.fillMaxWidth(), colors = appCardColors()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                t("available_months", lang),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp).semantics { heading() }
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                months.forEach { (year, monthNum) ->
                    val isSelected = year == currentYear && monthNum == currentMonthNum
                    val monthName = MonthNames.getMonthName(monthNum)
                    val shortName = monthName.take(3)

                    FilterChip(
                        selected = isSelected,
                        onClick = { onMonthSelected(year, monthNum) },
                        modifier = Modifier.heightIn(min = ButtonMinHeight),
                        label = { Text("$shortName $year", style = MaterialTheme.typography.labelLarge) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun ratingColors(rating: FinalReport.Rating?): Pair<Color, Color> {
    val s = MaterialTheme.status
    val scheme = MaterialTheme.colorScheme
    return when (rating) {
        FinalReport.Rating.GOOD -> s.successContainer to s.onSuccessContainer
        FinalReport.Rating.TIGHT -> s.warningContainer to s.onWarningContainer
        FinalReport.Rating.EXCEEDED -> scheme.errorContainer to scheme.onErrorContainer
        null -> scheme.surfaceVariant to scheme.onSurface
    }
}

internal fun ratingText(rating: FinalReport.Rating?, lang: String): String = when (rating) {
    FinalReport.Rating.GOOD -> t("rating_good", lang)
    FinalReport.Rating.TIGHT -> t("rating_tight", lang)
    FinalReport.Rating.EXCEEDED -> t("rating_exceeded", lang)
    null -> ""
}

/** One report line: label on the left, value on the right (tabular figures come from the theme). */
@Composable
private fun ReportRow(label: String, value: String, modifier: Modifier = Modifier, bold: Boolean = false) {
    Row(
        modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = if (bold) FontWeight.Bold else null, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = if (bold) FontWeight.Bold else null, textAlign = TextAlign.End)
    }
}

/** Quarterly final report: quarters in order, each with its months and a rating. */
@Composable
fun FinalReportDialog(report: FinalReport.Report, lang: String, onDismiss: () -> Unit) {
    fun h(v: Double) = fmtL(v, 2, lang) + "h"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("final_report", lang)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (report.quarters.isEmpty()) {
                    Text(t("report_empty", lang))
                } else {
                    val o = report.overall
                    val (oBg, oFg) = ratingColors(o.rating)
                    Card(colors = appCardColors(oBg, oFg), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "${t("report_overall", lang)}: ${ratingText(o.rating, lang)}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            ReportRow("${monthsText(o.months, lang)}, ${quartersText(o.quarters, lang)}", "")
                            ReportRow(t("report_remote", lang), "${h(o.remote)} / ${t("report_limit", lang)} ${h(o.maxRemote)}")
                            ReportRow(t("report_quota", lang), "${fmtL(o.actualQuote, 2, lang)}%")
                            Text(monthsOverText(o.monthsOver, lang), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    if (report.flex.series.isNotEmpty()) {
                        Card(colors = appCardColors(), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    t("flex_title", lang), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.semantics { heading() }
                                )
                                FlexChart(report.flex.series, lang)
                            }
                        }
                    }
                    for (q in report.quarters) {
                        val (bg, fg) = ratingColors(q.rating)
                        Card(colors = appCardColors(), modifier = Modifier.fillMaxWidth()) {
                            Column {
                                Column(Modifier.fillMaxWidth().background(bg).padding(10.dp).semantics(mergeDescendants = true) {}) {
                                    Text(
                                        q.quartal + if (q.complete) "" else " (${t("report_quarter_incomplete", lang)}: ${q.monthCount}/3)",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold, color = fg,
                                        modifier = Modifier.semantics { heading() }
                                    )
                                    Text(ratingText(q.rating, lang), style = MaterialTheme.typography.bodySmall, color = fg)
                                }
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    ReportRow(
                                        t("report_remote", lang),
                                        "${h(q.remote)} / ${t("report_limit", lang)} ${h(q.maxRemote)} (${Math.round(q.usage * 100)} %)"
                                    )
                                    ReportRow(t("report_quota", lang), "${fmtL(q.actualQuote, 2, lang)}%")
                                    Text(monthsOverText(q.monthsOver, lang), style = MaterialTheme.typography.bodyMedium)
                                    q.flexEnd?.let { end ->
                                        ReportRow(
                                            t("flex_quarter_end", lang),
                                            signedHours(end, lang) + (q.flexChange?.let { " (Δ ${signedHours(it, lang)})" } ?: ""),
                                            bold = true
                                        )
                                        FlexStatusBadge(q.flexStatus, lang, Modifier.padding(top = 2.dp))
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    for (m in q.months) {
                                        val rowBg = if (m.over) MaterialTheme.colorScheme.errorContainer else Color.Transparent
                                        val rowFg = if (m.over) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface
                                        CompositionLocalProvider(LocalContentColor provides rowFg) {
                                            ReportRow(
                                                "${monthNameText(m.monat, lang)} ${m.jahr}",
                                                "${h(m.remote)} / ${h(m.maxRemote)} | ${fmtL(m.actualQuote, 2, lang)}%" +
                                                    (m.flexTotal?.let {
                                                        "\n${t("flex_short", lang)} ${signedHours(it, lang)}" +
                                                            (m.flexChange?.let { c -> " (${signedHours(c, lang)})" } ?: "") +
                                                            if (m.flexStatus != null && m.flexStatus != FlexStatus.OK) " ⚠" else ""
                                                    } ?: ""),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(rowBg)
                                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                                                bold = m.over
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Text(t("report_rule", lang), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = ButtonMinHeight)) { Text(t("close", lang)) } }
    )
}
