#!/usr/bin/env python3
"""Desktop side of the batch-import parity check (release 1.3.5).

    <desktop>/venv/bin/python tools/batch_parity_desktop.py <desktop dir> <statements dir> <output.json>

Runs the FICTIONAL statements of tools/make_batch_statements.py (batch1, then batch2, PDFs) through the desktop
batch import (Flask test client, a temporary state via RW_DATA_FILE, clock frozen at 2026-12-06 10:00) after typing
the own entries of OWN_ENTRIES, and writes the outcome in the schema of the Android test StatementBatchParityTest
(entries, flextime balance and trend, statement check per month, the report of every file, the result per month).
Every month without an error is imported, warnings confirmed. Nothing in the desktop folder is changed.
"""
import io
import json
import os
import sys
import tempfile

TODAY = '2026-12-06 10:00:00'
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from make_batch_statements import OWN_ENTRIES  # noqa: E402


def centi(seconds):
    c = (abs(seconds) * 100 + 1800) // 3600
    return -c if seconds < 0 else c


def two(value):
    return None if value is None else f"{value:.2f}"


def issue(i):
    return i['code'] + (f"|{i['date']}" if i.get('date') else '')


def run(desktop, statements, out_path):
    state_file = os.path.join(tempfile.mkdtemp(), 'state.json')
    os.environ['RW_DATA_FILE'] = state_file
    sys.path.insert(0, desktop)
    os.chdir(desktop)
    from freezegun import freeze_time
    with freeze_time(TODAY):
        from app import app
        import routes.api as api
        from services import timeexact
        api.state_service.data_file = state_file
        c = app.test_client()

        def ok(resp):
            body = resp.get_json()
            assert resp.status_code == 200 and body.get('success', True), body
            return body

        for day, start, end, pause in OWN_ENTRIES:
            ok(c.post('/api/protokoll', json={'datum': day, 'start': start, 'end': end, 'pause': pause,
                                              'location': 'remote'}))
        batches = []
        for batch in ('batch1', 'batch2'):
            folder = os.path.join(statements, batch)
            names = sorted(n for n in os.listdir(folder) if n.endswith('.pdf'))
            if batch == 'batch2':
                names.reverse()                                # the order of the files does not matter
            files = [(io.BytesIO(open(os.path.join(folder, n), 'rb').read()), n) for n in names]
            body = ok(c.post('/api/pdf/batch/analyze', data={'files': files}, content_type='multipart/form-data'))
            reports = body['reports']
            months = [dict(r, confirmed=True) for r in reports if r['status'] != 'error']
            results = ok(c.post('/api/pdf/batch/import', json={'months': months}))['results'] if months else []
            batches.append({
                'reports': [{
                    'filename': r['filename'], 'key': r['key'], 'status': r['status'],
                    'errors': [issue(i) for i in r['errors']], 'warnings': [issue(i) for i in r['warnings']],
                    'summary': None if not r['summary'] else
                    f"{r['summary']['days']}|{r['summary']['session_count']}|{two(r['summary']['net_hours'])}|{two(r['summary']['remote_hours'])}",
                    'checks': [f"{f['date']}|{f['code']}|{f['level']}" for f in r['checks']],
                } for r in reports],
                'results': [f"{x['key']}|{x['status']}|{','.join(x['codes'])}|{x['entries']}" for x in results],
            })
        st = c.get('/api/state').get_json()

    entries = []
    for day, items in st['daily_records'].items():
        for e in items:
            entries.append('|'.join([
                e['datum'], e['startTime'], e['endTime'], f"{float(e['pauseMinutes']):.2f}",
                str(centi(timeexact.entry_remote_seconds(e))), str(centi(timeexact.entry_net_seconds(e))),
                e.get('location') or '', e.get('source') or 'manual']))
    flex = st.get('gleitzeit_saldo') or {}
    out = {
        'batches': batches,
        'entries': sorted(entries),
        'flex': f"{flex.get('year')}-{flex.get('month')}|{two(flex.get('previous'))}|{two(flex.get('current'))}|"
                f"{two(flex.get('total'))}|{flex.get('key_date')}",
        'trend': [f"{e['jahr']}-{e['monat']}|{two(e.get('vorperiode'))}|{two(e.get('aktuell'))}|{two(e.get('gesamt'))}"
                  for e in st.get('gleitzeit_verlauf') or []],
        'checks': {k: [f"{f['date']}|{f['code']}|{f['level']}" for f in v['findings']]
                   for k, v in sorted((st.get('statement_checks') or {}).items())},
    }
    with open(out_path, 'w', encoding='utf-8') as f:
        json.dump(out, f, indent=1, ensure_ascii=False, sort_keys=True)
        f.write('\n')
    print(f"desktop batch parity written to {out_path}")


if __name__ == '__main__':
    run(os.path.abspath(sys.argv[1]), os.path.abspath(sys.argv[2]), os.path.abspath(sys.argv[3]))
