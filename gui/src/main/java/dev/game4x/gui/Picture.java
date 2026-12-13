package dev.game4x.gui;

/** Картинка: значок, житель, юнит, ресурс. Что именно — {@link #kind()}; числа и ключ уточняют, рендер знает листы. */
public final class Picture extends Widget {
    private final PictureKind kind;
    private final int id;
    private final String key;
    private final int owner;
    private final int era;
    private final int index;
    private final int mood;
    private String fallback = "";

    public Picture(PictureKind kind, int id, String key, int owner, int era, int index, int mood) {
        this.kind = kind;
        this.id = id;
        this.key = key;
        this.owner = owner;
        this.era = era;
        this.index = index;
        this.mood = mood;
    }

    public static Picture cityIcon(CityIcon icon) {
        return new Picture(PictureKind.CITY_ICON, icon.ordinal(), "", -1, 0, 0, 0);
    }

    /**
     * Мелкая картинка цивилопедии ({@code key}); без записи — значок юнита {@code fallbackUnit} цвета {@code owner}.
     * {@code era} — эпоха игрока: у построек картинок по эпохам четыре.
     */
    public static Picture pedia(String key, String fallbackUnit, int owner, int era) {
        Picture picture = new Picture(PictureKind.PEDIA, 0, key == null ? "" : key, owner, era, 0, 0);
        picture.fallback = fallbackUnit == null ? "" : fallbackUnit;
        return picture;
    }

    public static Picture building(String id, int owner, int era) {
        return new Picture(PictureKind.BUILDING_ICON, 0, id, owner, era, 0, 0);
    }

    public static Picture of(PictureKind kind, int id, String key, int owner, int era, int index) {
        return new Picture(kind, id, key, owner, era, index, 0);
    }

    public static Picture tech(String id) {
        return new Picture(PictureKind.TECH, 0, id, -1, 0, 0, 0);
    }

    public String fallback() {
        return fallback;
    }

    public static Picture of(PictureKind kind) {
        return new Picture(kind, 0, "", -1, 0, 0, 0);
    }

    public static Picture unit(String typeId, int owner) {
        return new Picture(PictureKind.UNIT_ICON, 0, typeId, owner, 0, 0, 0);
    }

    public static Picture citizen(int nation, int era, int index, int mood) {
        return new Picture(PictureKind.CITIZEN, nation, "", -1, era, index, mood);
    }

    public PictureKind kind() {
        return kind;
    }

    public int id() {
        return id;
    }

    public String key() {
        return key;
    }

    public int owner() {
        return owner;
    }

    public int era() {
        return era;
    }

    public int index() {
        return index;
    }

    public int mood() {
        return mood;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
