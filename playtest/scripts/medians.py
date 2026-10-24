"""Медианы метрик плейтеста по всем партиям и игрокам каталога: python3 playtest/scripts/medians.py каталог [ходы].

Ходы — через запятую (по умолчанию — все замеры); замер берётся последний не позже хода. Отношения считаются
по каждому игроку, потом медиана."""
import glob, json, statistics, sys

folder = sys.argv[1]
want = [int(t) for t in sys.argv[2].split(',')] if len(sys.argv) > 2 else None
runs = [json.load(open(f, encoding='utf-8')) for f in sorted(glob.glob(folder + '/*.json'))]
# Отношения: (имя, числитель, знаменатель, множитель)
RATIOS = [('oracle_worse_pct', 'oracle_worse', 'oracle_checks', 100),
          ('oracle_loss_per_check', 'oracle_loss', 'oracle_checks', 1),
          ('missed_growth_pct', 'oracle_missed_growth', 'oracle_checks', 100),
          ('raw_percent', 'raw_percent', None, 1)]
PLAIN = ['cities', 'citizens', 'shields', 'commerce', 'gold', 'income', 'techs', 'workers', 'workers_idle',
         'starving', 'disorder', 'entertainers', 'production_switches', 'field_replaced', 'settlers', 'settlers_lost',
         'units', 'luxuries', 'strategic', 'buildings']
turns = want or runs[0]['sampleTurns']
crashes = sum(1 for r in runs if r.get('crash'))
violations = sum(r['violations']['count'] for r in runs)
print(f'{folder}: {len(runs)} games, crashes {crashes}, violations {violations}, ends',
      dict((e, sum(1 for r in runs if r['end'] == e)) for e in sorted({r['end'] for r in runs})))
def at(run, turn):
    t = run['sampleTurns']
    return max((i for i, x in enumerate(t) if x <= turn), default=None)
print('%-24s' % 'metric' + ''.join('%10d' % t for t in turns))
for name in PLAIN + [r[0] for r in RATIOS]:
    row = []
    for turn in turns:
        vals = []
        for run in runs:
            if run['sampleTurns'][-1] < turn:
                continue
            i = at(run, turn)
            for player, s in run['series'].items():
                ratio = next((r for r in RATIOS if r[0] == name), None)
                if ratio:
                    num = s[ratio[1]][i]
                    den = s[ratio[2]][i] if ratio[2] else 1
                    if den:
                        vals.append(num * ratio[3] / den)
                elif name in s:
                    vals.append(s[name][i])
        row.append('%10.1f' % statistics.median(vals) if vals else '%10s' % '-')
    print('%-24s' % name + ''.join(row))
