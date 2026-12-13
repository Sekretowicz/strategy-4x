# gui

Общий слой GUI на чистой Java (зависит только от `core`; LibGDX, Civ3 и рендеров не знает — `ArchitectureTest` в `core`).
Решение пользователя: единый интерфейс рендера, одинаковая структура и раскладка окон во всех рендерах (эталон раскладки —
Civ3), рендер только рисует. План — `docs/PLAN_MODULARITY.md` (Фаза 2), устройство и опись — `docs/RENDER_CONTRACT.md`.

- Виджеты — данные: `Widget` (прямоугольник `Rect` в точках экрана GUI, Y вниз; наведена/нажата; дети), виды `Window`, `Label`,
  `Button`, `TilePreview`. Строит их общий слой; `Widget.paintTree(Render)` обходит дерево (родитель, затем дети).
- `Render` — контракт рендера: `begin/end` кадра, `paint(...)` для каждого вида виджета, `textWidth`/`lineHeight`, `sound`.
  Реализации: `render-civ3` (`Civ3Render`), `render-proc` (`ProcRender`); позже 3D. Виды окон и кнопок — перечисления
  (`WindowKind`, `ButtonKind`): рендер выбирает фон и картинку по виду.
- Ввод един: оболочка переводит события библиотеки в `FrameInput` (опрос кадра), экран возвращает `UiAction` (`PlaySound`,
  `Closed`), оболочка их исполняет; рендеры ввода не видят.
- `TileInfoScreen` — первый (пилотный) экран: окно «Tile Info» по раскладке Civ3 (256×173, ромб клетки на клетке карты,
  две строки слева и справа, крестик), закрывают крестик, Esc, Enter, щелчок мимо. Содержание — как у Civ3 (имя рельефа,
  ресурс, урожай, щиты). Тест — `TileInfoScreenTest` (без окна). Рендеры не принимают ввода, только рисуют.
- `ContextMenuScreen` + виджет `Menu` — контекстное меню клетки (раскладка, наведение, выбор строки → `UiAction.MenuPicked`, закрытие
  Esc/правой кнопкой/щелчком мимо); `TileNotes` + виджет `Notification` — уведомления над клеткой (оболочка знает, где клетка на
  экране, и зовёт `beginFrame` → `place` для каждого видимого повтора → `paint`). Обе рисует общий помощник `PlainPainter` из
  `render-common` (оба рендера — одинаково, код один). Тесты: `ContextMenuScreenTest`, `TileNotesTest`.
- `HudScreen` — верхняя панель из шести кнопок (режим, держава, исследование, конец хода), выпадающий список под кнопкой
  (`DropdownList`: столбцы, метки цвета). Оболочка отдаёт
  модель кадра (`HudScreen.Model`), ввод возвращает `UiAction.ButtonPressed` и `ListItemChosen`; режим щелчка по карте
  (`ClickMode`) остаётся в `desktop`. Рисует `PlainPainter` (общий вид для обоих рендеров). Тест — `HudScreenTest`.
  Кадры проверки: `hud-hover`, `hud-pressed`, `hud-list-*` (параметр `s4x.hudlist`).
- `ConsoleScreen` — нижняя панель по раскладке Civ3 (числа сняты автором со снимков оригинала): левая рамка с мини-картой, правая с
  сведениями и концом хода, кнопки перебора городов и юнитов над ней, квадратные D и E, два ряда круглых кнопок команд выбранного
  юнита, подсказка, рамка камеры на мини-карте, кнопки меню вверху слева. Команды и биты возможностей — `Commands`, подсказки —
  `CommandNames`. Оболочка задаёт `CommandState` (что умеет юнит) и `Model` каждый кадр; ввод возвращает `UiAction.CommandPressed` и
  `MinimapPointed`. Рисуют Civ3 (`Civ3ConsolePainter`, листы) и свой рендер (`PlainConsolePainter`, кодом); картинка мини-карты —
  `MinimapImage` в `render-common`. Тест — `ConsoleScreenTest` (раскладка сверена с формулами прежнего `Civ3Hud`).
- `DiplomacyScreen` — переговоры по раскладке Civ3 (портрет, разговор, стол торга, списки сторон со значками разделов, «New | Active»,
  советник): раскладка, попадания, наведение и чисто интерфейсное (раскрытие разделов, прокрутка, пункты на столе). Игру ведёт
  `desktop/DiplomacyDialog` (ответы, ИИ, реплики, окно суммы золота); события игрока — `UiAction.Dialog*`. Виджеты `Portrait`, `Advisor`,
  `Icon`, `Panel(DIALOG_BOX)`, подписи с ролями `DIALOG_*`. Рисуют `Civ3DiplomacyPainter` (листы; без них — запасной вид) и
  `PlainDialogPainter` (кодом, свой рендер). Тест — `DiplomacyScreenTest` (числа в точках фона 1024×768 выписаны вручную).
- Дальше по плану переезжают остальные экраны (переговоры, шпионаж, советники, город, окна, панели); пока они старые.
- `EspionageScreen` — экран шпионажа (раскладка Civ3 1024×768): `View` приходит от `desktop.EspionageDialog` каждый кадр, ввод — `UiAction.Espionage*`; виджеты `Row` (строка-полоса державы, города, казны) и `Checkbox`, кнопки `EXIT_OK`/`EXIT_CANCEL`, роли текста `SCREEN_*`.
- `AdvisorScreen` + `AdvisorPage` и страницы `DomesticPage`, `TradePage`, `MilitaryPage`, `ForeignPage`, `CulturePage`, `SciencePage` — экраны советников (раскладка Civ3 1024×768); данные приходят от `desktop.AdvisorDialog`, ввод — `UiAction.Advisor*`; виджеты `AdvisorFace`, `Picture` (значки, жители, юниты, ресурсы, технологии, цивилопедия, голова правителя), `Slider`, `TechBox`, `MapOverlay`, `ScrollBar`, `Segment`, `Tooltip`, `Label` с `Tone`.
