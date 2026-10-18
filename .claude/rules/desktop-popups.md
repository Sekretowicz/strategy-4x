---
paths:
  - "desktop/src/main/java/dev/game4x/desktop/Popup.java"
  - "desktop/src/main/java/dev/game4x/desktop/PopupWindow.java"
---

# desktop: всплывающие окна

Общее о модуле — `desktop/CLAUDE.md`.

- Всплывающие окна оригинала: `Popup` — описание окна цепочкой (текст, заголовок, советник с настроением,
  пункты выбора, закладки, строки формы с выпадающими списками, полями ввода и ползунками, флажки, крестик отказа) и выбранное в нём
  после закрытия; `PopupWindow` рисует его поверх любого экрана, забирает весь ввод и по закрытии зовёт
  `Answer.closed(popup, ok)`; показанные при открытом окне ждут очереди. Листы: `PopUpandMenuBackground.pcx`
  (пергамент), `popupborders.pcx` (кайма), `X-o_ALLstates-sprite.pcx`, `buttonsFINAL.pcx`, `3checkboxes-USE.pcx`,
  `interface/comboTopBar.pcx`, `comboButtons.pcx`. `Civ3Script` (`assets`) читает `Text/script.txt` — описания
  окон оригинала (`#HURRY_CANNOT`, `#CHANGEMOBILIZATION`...), `Popup.of(запись, подстановки)` делает из записи
  окно. Раскладка — по трём снимкам оригинала; раскрытый выпадающий список и ширина по `#xs` (×1,62) — догадка.
  Поле ввода и ползунок рисует код (листов оригинала для них нет); набор в поле идёт через `keyTyped` → `PopupWindow.typed`;
  текст длиннее поля показывается концом. Окно с полем из игры — комментарий к ходу «Turn Note» (`PrototypeGame.openNote`, F10).
  Захват города игроком открывает окна оригинала (`announceCaptures`: добыча, «оставить или снести», затем
  сопротивляющиеся), потери и переходы городов за ход — `announceTurnCaptures`, разрушенные города — `announceRuins`; титул правителя и название народа —
  `Civ3Scenario.civWords`. Подстановки записи могут быть именованными (`NUM0=26`, `CITY1=Guam`).
  Образцы окон — `PrototypeGame.fightCorruption` (выбор меры и реплика советника) и `fundCity` (все элементы
  формы разом, советник пересказывает выбранное); кнопок у них нет, открываются только буквами K и F в `s4x.keys`;
  в мире ничего не меняется.
