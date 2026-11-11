#!/usr/bin/env python3
"""Морские бои, нормированные на войну: атаки кораблей держав на корабли держав (без варваров) на 100 ходов войны пар
(сумма длительностей всех войн пар; конец — мир, выбывание или конец партии).

    python3 navrate.py <каталог серии> ...   # в каталоге — runs/standard3-<seed>.json
"""
import json,glob,os,sys,statistics as st
def warturns(r):
  o={};tot=0
  for e in r['events']:
    if e['type'] in('war','peace'):
      k=frozenset((e['player'],e['with']))
      if e['type']=='war': o[k]=e['turn']
      elif k in o: tot+=e['turn']-o.pop(k)
    elif e['type']=='defeated':
      for k in [k for k in o if e['player'] in k]: tot+=e['turn']-o.pop(k)
  tot+=sum(r['turnsPlayed']-t for t in o.values())
  return tot
for d in sys.argv[1:]:
  A=W=0; per=[]
  for f in glob.glob(d+'/runs/standard3-*[0-9].json'):
    r=json.load(open(f)); a=0
    for p,dd in r['unitTotals'].items():
      if p=='barbarians': continue
      for k,v in dd.items():
        if v.get('kind')=='naval': a+=v.get('attacked',0)-v.get('attackedBarbarians',0)
    w=warturns(r); A+=a; W+=w; per.append(a/max(1,w))
  print(d,'партий',len(per),'атак кораблей',A,'ходов войны пар',W,'атак на 100 ходов войны',round(100*A/W,1),'медиана по партиям',round(100*st.median(per),1))
