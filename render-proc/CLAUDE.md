# render-proc

Собственная графика без Civ3 на LibGDX. Зависит от `core` (снимок `MapSnapshot`, данные правил), `assets` (`ProcArt`,
`ProcEmoji` — картинки, нарисованные кодом, и запечённые эмодзи) и `gdx`. О Civ3, `desktop` и живом мире (`core.world`)
не знает — границы держит `ArchitectureTest` в `core`. Всё, что нужно от игры, приходит снимком или портом.

- `ProcSprites` — атлас из `ProcArt`, рисует город, маркер юнита, значок ресурса, эмодзи.
- `ProcTerrainRenderer` — плитки, реки, дороги, надстройки по снимку; проекцию спрашивает у `Projection`.
- Нижняя панель (рамки, кнопки команд, циклов и меню, мини-карта) рисуется `ProcRender` через общий `PlainConsolePainter` из `render-common` по раскладке Civ3 из `gui.ConsoleScreen`; значки команд — `ProcCommandIcons` (код эмодзи по номеру команды). Прежние `ProcCommandBar`, `ProcMinimap`, `ProcAdvisorButton` заменены ею.
- Экран города рисует `ProcRender` через `PlainCityPainter` (`render-common`) по общей раскладке Civ3 из `gui.CityScreen`: рамка полосами вокруг прозрачного окна на карту, плашка городов слева, значки квадратами с буквой, ряды и ящики квадратами.
- Экраны советников рисует `ProcRender` через `PlainAdvisorPainter` (`render-common`) по общей раскладке Civ3 из `gui.AdvisorScreen`: головы-закладки квадратами с буквой, реплика в рамке, значки буквами, ползунки линиями; свой экран технологий — рамки на местах из .biq, цвет по состоянию.
  (`setTechPositions`, экран 1024×768 сжат под окно; без них — столбцы по цепочке требований), эпохи — закладки
  внизу, колесо и стрелки). Переговоры — общий экран `gui.DiplomacyScreen` по раскладке Civ3: своя графика рисует его кодом (`PlainDialogPainter` из `render-common`), игру ведёт `desktop/DiplomacyDialog`; прежние `ProcDiplomacyScreen` и `DiplomacyPort` удалены.
  Экраны только рисуют и говорят, что под курсором; действия и ввод — в `desktop` (`PrototypeGame.handleProc*`).
- `ProcRender` — реализация `gui.Render` (единый контракт рендера GUI): окна, подписи и кнопки рисует кодом по раскладке Civ3; сейчас умеет окно «Tile Info» (`gui.TileInfoScreen`), превью клетки рисует `ProcTerrainRenderer` (его отдаёт `bindMap`). Остальные экраны пока — старые `Proc*Screen`, переезжают по плану `docs/PLAN_MODULARITY.md`.

Хозяин (`desktop`) собирает всё это под `-Ds4x.art=proc` или когда установки Civ3 нет. Не сделано: см. `desktop/CLAUDE.md`,
«Собственная графика без Civ3». Новая зависимость от `desktop` или Civ3 здесь — ошибка: добавь порт или интерфейс.
