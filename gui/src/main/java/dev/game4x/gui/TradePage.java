package dev.game4x.gui;

import java.util.List;

/**
 * Торговый советник: свои ресурсы значками («Local»), ввоз и вывоз по сделкам, города в сети столицы и вне её, знакомые
 * игроки с товарами, которые они могут продать. Над значком — подпись.
 */
public final class TradePage extends AdvisorPage {
    private static final int[] ROW_Y = {141, 201, 260};
    private static final int ICON_X = 137;
    private static final int ICON_STEP = 36;
    private static final int ICON_SPAN = 600;
    private static final int LIST_Y = 384;
    private static final int LIST_STEP = 44;
    public static final int LIST_ROWS = 8;
    private static final int UNCONNECTED_X = 285;
    private static final int PARTNER_X = 589;
    private static final int ICON = 50;

    /** Значок ресурса и подпись над ним. */
    public record Good(int icon, String tip) {
    }

    /** Город вне сети: имя, подпись «We need a Land Route…» и значки ресурсов, что до него дошли. */
    public record Unconnected(String name, String tip, List<Integer> icons) {
        public Unconnected {
            icons = List.copyOf(icons);
        }
    }

    /** Строка списка знакомых: игрок с товарами или заголовок «Cannot Trade With». */
    public record Partner(String name, boolean header, List<Good> goods) {
        public Partner {
            goods = List.copyOf(goods);
        }
    }

    public record View(String title, List<Good> local, List<Good> imports, List<Good> exports, List<String> trading,
                       List<Unconnected> unconnected, List<Partner> partners) {
        public View {
            local = List.copyOf(local);
            imports = List.copyOf(imports);
            exports = List.copyOf(exports);
            trading = List.copyOf(trading);
            unconnected = List.copyOf(unconnected);
            partners = List.copyOf(partners);
        }
    }

    private View view = new View("", List.of(), List.of(), List.of(), List.of(), List.of(), List.of());

    public void setView(View view) {
        this.view = view;
    }

    @Override
    public void update(FrameInput input, AdvisorScreen.Frame frame, float x, float y, List<UiAction> actions) {
    }

    private void icons(Window window, AdvisorScreen.Frame frame, List<Good> goods, int row, float step) {
        for (int i = 0; i < goods.size(); i++) {
            float at = ICON_X + i * step;
            Picture icon = new Picture(PictureKind.RESOURCE, goods.get(i).icon(), "", -1, 0, 0, 0);
            icon.setBounds(frame.r(at, ROW_Y[row] - ICON / 2f, ICON, ICON));
            window.add(icon);
            tip(at + 7, ROW_Y[row] - 16, Math.min(36, step), 32, goods.get(i).tip());
        }
    }

    @Override
    public void build(Window window, AdvisorScreen.Frame frame, float x, float y) {
        small(window, frame, view.title(), 99, 92, 600, TextAlign.LEFT, Tone.BLACK);
        String[] rows = {"Local", "Import", "Export"};
        for (int row = 0; row < rows.length; row++) {
            small(window, frame, rows[row], 99, ROW_Y[row] - 6, 60, TextAlign.LEFT, Tone.BLACK);
        }
        // Значки идут вплотную, а когда не помещаются — внахлёст.
        icons(window, frame, view.local(), 0, Math.min(ICON_STEP, ICON_SPAN / (float) Math.max(1, view.local().size())));
        icons(window, frame, view.imports(), 1, ICON_STEP);
        icons(window, frame, view.exports(), 2, ICON_STEP);
        small(window, frame, "Trading Cities", 96, 335, 150, TextAlign.LEFT, Tone.GOOD);
        small(window, frame, "Unconnected Cities", 295, 335, 200, TextAlign.LEFT, Tone.ALERT);
        for (int i = 0; i < Math.min(20, view.trading().size()); i++) {
            small(window, frame, view.trading().get(i), 96, 365 + i * 16, 150, TextAlign.LEFT, Tone.GOOD);
        }
        for (int i = 0; i < Math.min(LIST_ROWS, view.unconnected().size()); i++) {
            Unconnected city = view.unconnected().get(i);
            float top = LIST_Y + i * LIST_STEP;
            small(window, frame, city.name(), UNCONNECTED_X, top - 6, 76, TextAlign.LEFT, Tone.ALERT);
            tip(UNCONNECTED_X, top - 16, 230, 32, city.tip());
            for (int j = 0; j < city.icons().size(); j++) {
                Picture icon = new Picture(PictureKind.RESOURCE, city.icons().get(j), "", -1, 0, 0, 0);
                icon.setBounds(frame.r(UNCONNECTED_X + 80 + j * ICON_STEP, top - ICON / 2f, ICON, ICON));
                window.add(icon);
            }
        }
        small(window, frame, "Can trade with", PARTNER_X, 334, 300, TextAlign.LEFT, Tone.ALERT);
        for (int i = 0; i < Math.min(LIST_ROWS, view.partners().size()); i++) {
            Partner partner = view.partners().get(i);
            float top = LIST_Y + i * LIST_STEP;
            if (partner.header()) {
                small(window, frame, partner.name(), PARTNER_X, top - 6, 300, TextAlign.LEFT, Tone.ALERT);
                continue;
            }
            small(window, frame, partner.name(), PARTNER_X, top - 6, 82, TextAlign.LEFT, Tone.BLACK);
            for (int j = 0; j < Math.min(6, partner.goods().size()); j++) {
                Picture icon = new Picture(PictureKind.RESOURCE, partner.goods().get(j).icon(), "", -1, 0, 0, 0);
                icon.setBounds(frame.r(PARTNER_X + 90 + j * ICON_STEP, top - ICON / 2f, ICON, ICON));
                window.add(icon);
                tip(PARTNER_X + 97 + j * ICON_STEP, top - 16, 36, 32, partner.goods().get(j).tip());
            }
        }
    }
}
