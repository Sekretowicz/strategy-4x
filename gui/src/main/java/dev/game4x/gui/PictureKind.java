package dev.game4x.gui;

/** Что показывает {@link Picture}. */
public enum PictureKind {
    /** Значок из листа города: {@link Picture#id()} — {@link CityIcon#ordinal()}. */
    CITY_ICON,
    /** Значок юнита по id типа ({@link Picture#key()}); {@link Picture#owner()} — чей цвет. */
    UNIT_ICON,
    /** Житель: нация, эпоха, номер, настроение. */
    CITIZEN,
    /** Значок ресурса по номеру значка листа ({@link Picture#id()}). */
    RESOURCE,
    /** Значок цивилопедии по ключу записи ({@link Picture#key()}), {@code id} — вариант. */
    PEDIA,
    /** Значок технологии по id ({@link Picture#key()}). */
    TECH,
    /** Пустая шкала культуры из листа {@code cultureometer}. */
    METER,
    /** Стрелка от выбранного города к его странице ({@code arrowdot}). */
    ARROW_DOT,
    /** Знак «для смены эпохи не нужна» на углу рамки технологии ({@code non_required}). */
    OPTIONAL_SIGN
}
