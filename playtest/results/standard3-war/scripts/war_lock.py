import json,glob,sys,statistics as st
locked=0; after=0; lock_turns=[]; before=[]
for f in glob.glob(sys.argv[1]+'/standard3-*[0-9].json'):
  r=json.load(open(f)); ev=r['events']; end=r['turnsPlayed']
  atwar=set(); lock={}; dead=set()
  for e in ev:
    if e['type']=='war': atwar.add(frozenset((e['player'],e['with'])))
    elif e['type']=='peace': atwar.discard(frozenset((e['player'],e['with'])))
    elif e['type']=='defeated':
      d=e['player']; dead.add(d)
      for k in list(atwar):
        if d in k:
          o=next(iter(k-{d}))
          if o not in dead and o not in lock: lock[o]=e['turn']
  for p,t in lock.items():
    if p in dead: continue
    locked+=1; lock_turns.append(end-t)
    after+=sum(1 for x in ev if x['type']=='war' and x['turn']>t and x.get('aggressor')==p)
    before.append(sum(1 for x in ev if x['type']=='war' and x['turn']<=t and x.get('aggressor')==p))
print('держав под замком:',locked,'; ходов под замком: медиана',st.median(lock_turns),'; войн объявили до замка (сумма)',sum(before),'; после',after)
