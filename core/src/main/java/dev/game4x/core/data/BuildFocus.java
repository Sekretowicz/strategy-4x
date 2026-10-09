package dev.game4x.core.data;

/**
 * На что цивилизация под управлением ИИ налегает в производстве городов и чего избегает
 * ({@link CivDef#buildOften}, {@link CivDef#buildNever}). Порядок — как у флагов «build often» и
 * «build never» в правилах Civ3.
 */
public enum BuildFocus {
    /** Сухопутные юниты для нападения. */
    OFFENSE,
    /** Сухопутные юниты для защиты. */
    DEFENSE,
    ARTILLERY,
    SETTLERS,
    WORKERS,
    /** Корабли. */
    NAVAL,
    /** Авиация. */
    AIR,
    /** Постройки ради роста города (амбар, акведук, гавань). */
    GROWTH,
    /** Постройки ради щитов. */
    PRODUCTION,
    /** Постройки ради довольства жителей. */
    HAPPINESS,
    /** Постройки ради науки. */
    SCIENCE,
    /** Постройки ради золота. */
    WEALTH,
    /** Постройки ради торговли. */
    TRADE,
    /** Юниты-разведчики. */
    EXPLORATION,
    /** Постройки ради культуры. */
    CULTURE
}
