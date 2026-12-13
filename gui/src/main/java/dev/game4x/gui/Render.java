package dev.game4x.gui;

/**
 * Единый контракт рендера для общего слоя GUI. Структуру и раскладку окон строит {@code gui}; рендер (Civ3, свой, позже
 * 3D) только рисует виджеты и измеряет текст. Для каждого вида виджета — свой метод: общий слой зовёт их по дереву
 * ({@link Widget#paintTree}), порядок — родитель, затем дети по порядку.
 *
 * <p>Координаты — {@link Rect}: точки экрана GUI, Y вниз. {@link #begin} задаёт размер экрана на кадр.
 */
public interface Render {

    /** Начало кадра GUI: размер «виртуального» экрана в точках. */
    void begin(int width, int height);

    /** Конец кадра GUI. */
    void end();

    void paint(Window window);

    void paint(Label label);

    void paint(Button button);

    void paint(TilePreview preview);

    void paint(Menu menu);

    void paint(Notification note);

    void paint(DropdownList list);

    void paint(Panel panel);

    void paint(Minimap minimap);

    void paint(MinimapFrame frame);

    void paint(Portrait portrait);

    void paint(Advisor advisor);

    void paint(Icon icon);

    void paint(Row row);

    void paint(Checkbox checkbox);

    void paint(Picture picture);

    void paint(Slider slider);

    void paint(AdvisorFace face);

    void paint(Tooltip tooltip);

    void paint(TechBox box);

    void paint(MapOverlay overlay);

    void paint(ScrollBar bar);

    void paint(Segment segment);

    void paint(IconRow row);

    void paint(IconBox box);

    void paint(ProgressBar bar);

    void paint(Toggle toggle);

    void paint(Combo combo);

    void paint(Field field);

    void paint(TrackSlider slider);

    /** Ширина строки в точках экрана: раскладка может подгонять размеры под текст. */
    float textWidth(TextRole role, String text);

    /** Высота абзаца, перенесённого по ширине {@code width}, с запасом под спуски строки. */
    float paragraphHeight(TextRole role, String text, float width);

    /** Высота строки в точках экрана. */
    float lineHeight(TextRole role);

    /** Высота заглавных букв в точках экрана: по ней подбирается высота плашек. */
    float capHeight(TextRole role);

    /** Сигнал интерфейса; без звука рендер его пропускает. */
    void sound(UiSound sound);
}
