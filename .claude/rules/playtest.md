---
paths:
  - "playtest/**"
---

# Плейтесты: данные только из biq/conquests.biq

- Цивилизации, юниты, технологии, постройки, рельеф, ресурсы и числа правил в плейтесте берутся только из
  `Civ3Ruleset` (`civ`, `unit`, `tech`, `building`, `rules`). Создавать `UnitDef`, `CivDef`, `TechDef`, `BuildingDef`,
  `TerrainDef`, `ResourceDef`, `GovernmentDef`, `GameRules` руками нельзя: это ловят хук
  `.claude/hooks/no_invented_data.py` и тест `NoInventedDataTest`.
- Числа юнита или названия не вспоминать — спросить файл: `biq.unit("Legionary")`. Нет имени в файле —
  `Civ3Ruleset.UnknownName` перечислит, что есть.
- Правила меняются только через `GameRules.with...()` в `PlaytestRun.rules()`, и каждая подмена пишется в
  `ruleOverrides` отчёта.
- Новая метрика — константа в `Metric` (или `Metric.Global`) и её счёт в `Recorder`; в JSON и критериях она
  появится сама. В выжимку (`Summary.TABLE`) добавлять только то, что нужно читать каждый раз.
