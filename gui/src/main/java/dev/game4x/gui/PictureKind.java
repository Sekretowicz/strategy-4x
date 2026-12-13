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
    OPTIONAL_SIGN,
    /** Голова правителя ({@link Picture#owner()} — держава, {@code era}, {@code mood}: 0 доволен, 1 спокоен, 2 зол). */
    LEADER_HEAD,
    /** Обводка выбранного правителя цветом его державы. */
    SELECT_RING,
    /** Панель соглашений ({@code foreignTAB}): {@link Picture#id()} — открытая закладка. */
    FOREIGN_PANEL,
    /** Значок постройки: {@link Picture#key()} — id, {@code owner} — чья держава (эпоха и культурная группа). */
    BUILDING_ICON,
    /** Плашка городов слева от рамки: пергамент и швы. */
    CITY_PLAQUE,
    /** Значок вида роскоши: {@link Picture#id()} — клетка листа. */
    LUXURY_ICON,
    /** Юнит стоп-кадром ролика на кнопке производства. */
    STANDING_UNIT,
    /** Крупная картинка постройки на кнопке производства. */
    BUILDING_LARGE,
    /** Огонёк движения юнита гарнизона: {@link Picture#id()} — 0 не ходил, 1 ходил, 2 очков нет. */
    LED,
    /** Полоска здоровья юнита гарнизона: {@code id} — осталось, {@code index} — всего. */
    HEALTH_BAR,
    /** Подложка списка «что строить» ({@code ProductionQueueBox}). */
    CHOOSER_PANEL,
    /** Голова советника у всплывающего окна: {@code id} — советник, {@code mood}, {@code era}. */
    POPUP_PORTRAIT
}
