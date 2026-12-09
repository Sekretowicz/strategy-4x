# render-common

То, что нужно обоим рендерам (`render-proc`, `render-civ3`) и `desktop`, не принадлежа ни одному: `Projection` и
`IsoProjection` (единственное место изометрии), `FallbackPainter` (рисование города и юнита без листов),
`Fonts` (пути шрифтов). Зависит от `core` и `gdx`; не знает ни одного из рендеров и `assets`.
