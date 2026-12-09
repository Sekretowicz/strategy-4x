# render-civ3

Рендер на листах и звуках установленной Civ3 (пакет `dev.game4x.civ3render`): `Civ3*Renderer`, `Civ3Hud`,
`Civ3UnitSprites`, экраны города, советников, дипломатии и шпионажа, окна `Popup`/`PopupWindow`, `UnitAnimator`,
`CityLabels`, `SoundPlayer`. Зависит от `core`, `assets` (загрузчик Civ3), `render-common` и LibGDX.
О `render-proc`, `desktop` и `playtest` не знает (`ArchitectureTest` в `core`). Графика Civ3 в репозиторий не попадает.

- Подробности по экранам — правила `.claude/rules/desktop-*.md` (их `paths:` указывают сюда).
- Общее с `render-proc` — только в `render-common`: `Projection`/`IsoProjection`, `FallbackPainter`
  (`Civ3CityRenderer.setProc` / `Civ3UnitRenderer.setProc` принимают его, когда листов нет), `Fonts.FILES`.
- Ввод, выбор между рендерами и сама партия — в `desktop` (`PrototypeGame`).
