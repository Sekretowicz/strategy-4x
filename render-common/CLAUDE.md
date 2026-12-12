# render-common

То, что нужно обоим рендерам (`render-proc`, `render-civ3`) и `desktop`, не принадлежа ни одному: `Projection` и
`IsoProjection` (единственное место изометрии), `FallbackPainter` (рисование города и юнита без листов),
`Fonts` (пути шрифтов), `PreviewViewport` (превью клетки в окне GUI: камера и вьюпорт LibGDX, общее для 2D-рендеров), `UnitNames` (имя типа юнита для показа: «war_elephant» → «War elephant»; названий в ядре пока нет). Зависит от `core` и `gdx`; не знает ни одного из рендеров и `assets`.
