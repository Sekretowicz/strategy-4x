---
paths:
  - "gui/src/main/java/dev/game4x/gui/Popup.java"
  - "gui/src/main/java/dev/game4x/gui/PopupScreen.java"
  - "desktop/src/main/java/dev/game4x/desktop/PopupDialog.java"
  - "desktop/src/main/java/dev/game4x/desktop/PopupScripts.java"
  - "render-civ3/src/main/java/dev/game4x/civ3render/Civ3PopupPainter.java"
---

# desktop: всплывающие окна

Общее о модуле — `desktop/CLAUDE.md`.

- Устройство: `gui.Popup` — описание окна, `gui.PopupScreen` — раскладка, ввод и виджеты (по снимкам оригинала), `desktop.PopupDialog` — очередь окон, ответы `Answer.closed(popup, ok)` и звуки, `desktop.PopupScripts` — окна из `script.txt`; рисуют `Civ3PopupPainter` (листы) и `PlainPopupPainter` (кодом: своя графика и запас без листов). Ниже — содержание, снятое с оригинала.
- Всплывающие окна оригинала: `Popup` — описание окна цепочкой (текст, заголовок, советник с настроением,
  пункты выбора, закладки, строки формы с выпадающими списками, полями ввода и ползунками, флажки, крестик отказа) и выбранное в нём
  после закрытия; `PopupScreen` рисует его (через `Render`) поверх любого экрана, забирает весь ввод и по закрытии зовёт
  `Answer.closed(popup, ok)`; показанные при открытом окне ждут очереди. Листы: `PopUpandMenuBackground.pcx`
  (пергамент), `popupborders.pcx` (кайма), `X-o_ALLstates-sprite.pcx`, `buttonsFINAL.pcx`, `3checkboxes-USE.pcx`,
  `interface/comboTopBar.pcx`, `comboButtons.pcx`. `Civ3Script` (`assets`) читает `Text/script.txt` — описания
  окон оригинала (`#HURRY_CANNOT`, `#CHANGEMOBILIZATION`...), `PopupScripts.of(запись, подстановки)` делает из записи
  окно. Раскладка — по трём снимкам оригинала; раскрытый выпадающий список и ширина по `#xs` (×1,62) — догадка.
  Поле ввода и ползунок рисует код (листов оригинала для них нет); набор в поле идёт через `keyTyped` → `PopupDialog.typed`;
  текст длиннее поля показывается концом. Окно с полем из игры — комментарий к ходу «Turn Note» (`PrototypeGame.openNote`, F10).
  Захват города игроком открывает окна оригинала (`announceCaptures`: добыча, «оставить или снести», затем
  сопротивляющиеся), потери и переходы городов за ход — `announceTurnCaptures`, разрушенные города — `announceRuins`, погибшие космические корабли — `announceSpaceships` (`#DESTROYEDSPACESHIP`,
  `#LOSTSPACESHIP`),
  объявленные игроку за конец хода войны — `announceWars` (`#SUMMARY_THEY_DECLARE_WAR_ON_US`); титул правителя и название народа —
  `Civ3Scenario.civWords`. Подстановки записи могут быть именованными (`NUM0=26`, `CITY1=Guam`).
  Выпадающий список посреди текста (`$DROPLINK` записи) — `Popup.dropdown`: под текстом по середине, над пунктами,
  окно остаётся репликой (`PopupScreen.arrangeDropdown`). На нём выбор исследования (`PrototypeGame.askResearch`):
  `#TECH_FIRST` — в первый ход и при попытке кончить ход, ничего не изучая (ход не кончается, пока игрок не выбрал;
  заданные свойствами ходы выбор оставляют ядру), `#TECH_ADVANCED` — изучена технология, а очередь следующей не дала;
  в списке открытые технологии со сроком, отмечена самая дешёвая; отказаться нельзя, «What's the big picture?» вдобавок
  открывает научного советника. `$WISEMEN` — имена учёных эпохи игрока (`Civ3Scenario.eraResearchers`, запись ERAS),
  какое из них — по ходу (как выбирает оригинал, не сверено); значка изученной технологии в окне нет. Кадр —
  `s4x.askresearch=first|advanced`.
  Образцы окон — `PrototypeGame.fightCorruption` (выбор меры и реплика советника) и `fundCity` (все элементы
  формы разом, советник пересказывает выбранное); кнопок у них нет, открываются только буквами K и F в `s4x.keys`;
  в мире ничего не меняется.
