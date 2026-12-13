package dev.game4x.gui;

/** Рендер-заглушка для тестов: ничего не рисует, текст измеряет по 6 точек на символ; тесты переопределяют нужное. */
class StubRender implements Render {
    @Override public void begin(int width, int height) { }
    @Override public void end() { }
    @Override public void paint(Window window) { }
    @Override public void paint(Label label) { }
    @Override public void paint(Button button) { }
    @Override public void paint(TilePreview preview) { }
    @Override public void paint(Menu menu) { }
    @Override public void paint(Notification note) { }
    @Override public void paint(DropdownList list) { }
    @Override public void paint(Panel panel) { }
    @Override public void paint(Minimap minimap) { }
    @Override public void paint(MinimapFrame frame) { }
    @Override public void paint(Portrait portrait) { }
    @Override public void paint(Advisor advisor) { }
    @Override public void paint(Icon icon) { }
    @Override public void paint(Row row) { }
    @Override public void paint(Picture picture) { }
    @Override public void paint(Slider slider) { }
    @Override public void paint(AdvisorFace face) { }
    @Override public void paint(Tooltip tooltip) { }
    @Override public void paint(TechBox box) { }
    @Override public void paint(MapOverlay overlay) { }
    @Override public void paint(ScrollBar bar) { }
    @Override public void paint(Segment segment) { }
    @Override public void paint(IconRow row) { }
    @Override public void paint(IconBox box) { }
    @Override public void paint(ProgressBar bar) { }
    @Override public void paint(Toggle toggle) { }
    @Override public void paint(Combo combo) { }
    @Override public void paint(Field field) { }
    @Override public void paint(TrackSlider slider) { }
    @Override public float paragraphHeight(TextRole role, String text, float width) { return 14; }
    @Override public void paint(Checkbox checkbox) { }
    @Override public float textWidth(TextRole role, String text) { return text.length() * 6; }
    @Override public float lineHeight(TextRole role) { return 12; }
    @Override public float capHeight(TextRole role) { return 8; }
    @Override public void sound(UiSound sound) { }
}
