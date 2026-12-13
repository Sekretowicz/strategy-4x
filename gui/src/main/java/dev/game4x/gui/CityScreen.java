package dev.game4x.gui;

import java.util.ArrayList;
import java.util.List;

/**
 * Экран города (раскладка Civ3, рамка 1024×768): рамка тремя полосами вокруг прозрачного окна на карту — верхняя полоса
 * прибита к верху окна, нижняя к низу, окно между ними растёт с окном; шапка с именем города, крестик и стрелки к соседним
 * городам. Карту округи под окном рисует слой карты, остальное — {@link Render}. Данные даёт контроллер ({@link View}).
 */
public final class CityScreen {
    public static final int WIDTH = 1024;
    public static final int HEIGHT = 768;
    /** Окно в рамке, сквозь которое видна карта. */
    public static final int WINDOW_TOP = 92;
    public static final int WINDOW_BOTTOM = 508;
    /** Всё, что в рамке ниже этой строки, прибито к низу окна. */
    public static final int ANCHOR_Y = 120;
    /** С такой высоты окна в пикселях рамка рисуется вдвое крупнее. */
    private static final int DOUBLE_HEIGHT = 2 * 1080;
    private static final int[] ARROW_X = {368, 608};
    private static final int ARROW_Y = 21;
    private static final int ARROW_W = 42;
    private static final int ARROW_H = 47;
    private static final int CLOSE_X = 955;
    private static final int CLOSE_Y = 16;
    private static final int CLOSE_W = 37;
    private static final int CLOSE_H = 44;
    private static final int POPULATION_UNIT = 10_000;

    /** Всё, что показывает шапка; пустая строка — не показывать. */
    public record View(String name, String founded, String gold, String population, String government, String turn,
                       boolean siblings, Plaque plaque, Body body, List<ChooserEntry> chooser, int owner, int era) {
    }

    /** Строка списка «что строить»: номер, значок, название, подпись и срок. */
    public record ChooserEntry(int item, String unit, String building, String name, String detail, String turns,
                               boolean current, boolean isUnit) {
    }

    /** Житель: нация, настроение, промежутков перед ним. */
    public record Citizen(int nation, int mood, int gapsBefore) {
    }

    /** Стратегический ресурс в шапке: клетка листа, название и число источников в сети. */
    public record Strategic(int icon, String name, int count) {
    }

    /** Постройка в списке слева: значки содержания, культуры и довольных. */
    public record Improvement(String id, String name, int upkeep, int culture, int happy) {
    }

    /** Вид роскоши: клетка листа значков, название, число источников и лиц. */
    public record Luxury(int cell, String name, int count, int faces) {
    }

    /** Юнит гарнизона: тип, здоровье и огонёк движения (0 не ходил, 1 ходил, 2 очков нет). */
    public record Soldier(String type, int hp, int maxHp, int led) {
    }

    /**
     * Что строится: {@code kind} 0 ничего, 1 юнит, 2 постройка; {@code stock} и {@code cost} — щиты в ящике.
     *
     * @param status «Complete in N turns» и подобное под кнопкой
     */
    public record Product(int kind, String id, String name, String status, int stock, int cost) {
    }

    /**
     * Середина и боковые панели: шапки, ящики, ряды значков, жители, гарнизон.
     *
     * @param cultureFraction доля культуры от порога расширения или -1, когда порога нет
     * @param mood            «CIVIL DISORDER», праздник или пусто
     */
    public record Body(List<Strategic> strategic, String cultureGain, String cultureExpand, float cultureFraction,
                       String cultureTotal, int owner, int era, List<Citizen> citizens, String mood,
                       List<Improvement> improvements, List<Luxury> luxuries, boolean market, String productionText,
                       int shields, Product product, String foodText, int eaten, int surplus, String growth,
                       boolean starving, int foodStock, int foodBox, String commerceText, int taxes, int science,
                       int luxury, String taxText, String scienceText, String luxuryText, List<Soldier> garrison) {
        public Body {
            strategic = List.copyOf(strategic);
            citizens = List.copyOf(citizens);
            improvements = List.copyOf(improvements);
            luxuries = List.copyOf(luxuries);
            garrison = List.copyOf(garrison);
        }

        public static Body empty() {
            return new Body(List.of(), "", "", -1, "", 0, 0, List.of(), "", List.of(), List.of(), false, "", 0,
                    new Product(0, "", "", "", 0, 0), "", 0, 0, "", false, 0, 0, "", 0, 0, 0, "", "", "", List.of());
        }
    }

    /** Карточка города в плашке: имя, размер, четыре числа, производство. */
    public record Card(int city, String name, String size, List<String> values, boolean starving, String build,
                       String buildTurns, String buildUnit, String buildBuilding, int owner, int era) {
        public Card {
            values = List.copyOf(values);
        }
    }

    /** Плашка городов владельца: шапка о державе и карточки; {@code current} — номер открытого города. */
    public record Plaque(String title, String gold, String culture, String research, List<Card> cards, int current) {
        public Plaque {
            cards = List.copyOf(cards);
        }
    }

    private boolean open;
    private View view = new View("", "", "", "", "", "", false, new Plaque("", "", "", "", List.of(), -1),
            Body.empty(), List.of(), 0, 0);
    private int listScroll;
    private float scale = 1;
    private float screenH = HEIGHT;
    private float frameX;
    private float drop;
    private boolean closePressed;

    public boolean isOpen() {
        return open;
    }

    public void open() {
        open = true;
    }

    public void close() {
        open = false;
    }

    public void setView(View view) {
        this.view = view;
        int index = -1;
        for (int i = 0; i < view.plaque().cards().size(); i++) {
            if (view.plaque().cards().get(i).city() == view.plaque().current()) {
                index = i;
            }
        }
        // Открытый город должен быть виден в плашке.
        if (index >= 0) {
            listScroll = Math.max(index - listRows() + 1, Math.min(listScroll, index));
        }
        listScroll = Math.max(0, Math.min(Math.max(0, view.plaque().cards().size() - listRows()), listScroll));
    }

    // ---- Плашка городов

    private static final int LIST_MIN = 220;
    private static final int LIST_BUILD_W = 132;
    private static final int LIST_PAD = 8;
    private static final int LIST_FIRST_ROW = 98;
    private static final int LIST_ROW = 64;
    private static final int LIST_CARD_H = 60;
    private static final int LIST_CARD_INSET = 4;
    private static final int LIST_ICON = 32;
    private static final int LIST_GRID_Y = 23;
    private static final int LIST_GRID_ROW = 17;
    private static final int LIST_GRID_COLUMNS = 2;
    private static final int LIST_GRID_ICON = 14;
    private static final int LIST_GRID_ICONS_W = 26;

    /** Ширина плашки в точках рамки: всё левое поле; уже {@link #LIST_MIN} её нет. */
    private float listWidth() {
        return frameX < LIST_MIN ? 0 : frameX;
    }

    private int listRows() {
        return Math.max(1, (int) (HEIGHT + drop - LIST_FIRST_ROW - 8) / LIST_ROW);
    }

    /** Прямоугольник плашки: её точки заданы от левого края окна, плашка прибита к верху. */
    private Rect lr(float x, float yFromTop, float width, float height) {
        return new Rect(x * scale, yFromTop * scale, width * scale, height * scale);
    }

    /** Колесо мыши над плашкой листает города. */
    public void scrollList(int amount, int mouseX) {
        if (listWidth() > 0 && mouseX < listWidth() * scale) {
            listScroll = Math.max(0, Math.min(Math.max(0, view.plaque().cards().size() - listRows()), listScroll + amount));
        }
    }

    private int cardAt(int mouseX, int mouseY) {
        float x = mouseX / scale;
        float y = mouseY / scale;
        if (listWidth() == 0 || x >= listWidth() || y < LIST_FIRST_ROW) {
            return -1;
        }
        int row = (int) (y - LIST_FIRST_ROW) / LIST_ROW;
        int index = listScroll + row;
        return row < listRows() && index < view.plaque().cards().size() ? index : -1;
    }

    private boolean overBuild(int mouseX) {
        float x = mouseX / scale;
        return listWidth() > 0 && x >= listWidth() - LIST_CARD_INSET - LIST_PAD - LIST_BUILD_W && x < listWidth();
    }

    private void addPlaque(Window window, int mouseX, int mouseY) {
        float width = listWidth();
        if (width == 0) {
            return;
        }
        Plaque plaque = view.plaque();
        Picture paper = Picture.of(PictureKind.CITY_PLAQUE);
        paper.setBounds(lr(0, 0, width, HEIGHT + drop));
        window.add(paper);
        float cardX = LIST_CARD_INSET;
        float cardW = width - 2 * LIST_CARD_INSET;
        float textX = cardX + LIST_PAD;
        float buildX = cardX + cardW - LIST_PAD - LIST_BUILD_W;
        float cellW = (buildX - 6 - textX) / LIST_GRID_COLUMNS;
        window.add(label(TextRole.CITY, TextAlign.LEFT, plaque.title(), lr(textX, 9, width - 2 * LIST_PAD, 14), Tone.NORMAL));
        float lineX = textX + 24;
        float lineW = width - 2 * LIST_PAD - 24;
        window.add(icon(CityIcon.CHEST, lr(textX, 26, 16, 16)));
        window.add(label(TextRole.CITY, TextAlign.LEFT, plaque.gold(), lr(lineX, 29, lineW, 14), Tone.NORMAL));
        window.add(icon(CityIcon.NOTE, lr(textX + 2, 45, 16, 16)));
        window.add(label(TextRole.CITY, TextAlign.LEFT, plaque.culture(), lr(lineX, 48, lineW, 14), Tone.NORMAL));
        window.add(icon(CityIcon.FLASK, lr(textX + 4, 62, 20, 20)));
        window.add(label(TextRole.CITY, TextAlign.LEFT, plaque.research(), lr(lineX, 67, lineW, 14), Tone.NORMAL));
        int hover = cardAt(mouseX, mouseY);
        boolean buildHover = overBuild(mouseX);
        CityIcon[] cellIcons = {CityIcon.FOOD, CityIcon.SHIELD, CityIcon.FLASK, CityIcon.COMMERCE};
        CityIcon[] lossIcons = {null, CityIcon.WASTE, null, CityIcon.CORRUPTION};
        int shown = Math.min(listRows(), plaque.cards().size() - listScroll);
        for (int i = 0; i < shown; i++) {
            Card card = plaque.cards().get(listScroll + i);
            float top = LIST_FIRST_ROW + i * LIST_ROW;
            Row row = new Row(RowKind.CITY_CARD);
            row.setBounds(lr(cardX, top, cardW, LIST_CARD_H));
            row.setSelected(card.city() == plaque.current());
            row.setState(listScroll + i == hover, false);
            row.setEmphasis(listScroll + i == hover && buildHover);
            window.add(row);
            float nameW = cardW - 2 * LIST_PAD - 60;
            window.add(label(TextRole.CITY, TextAlign.LEFT, card.name(), lr(textX, top + 6, nameW, 14), Tone.BLACK));
            window.add(label(TextRole.CITY, TextAlign.RIGHT, card.size(), lr(cardX + cardW - LIST_PAD - 60, top + 6, 60, 14),
                    Tone.FAINT));
            for (int cell = 0; cell < cellIcons.length; cell++) {
                float x = textX + cell % LIST_GRID_COLUMNS * cellW;
                float y = top + LIST_GRID_Y + cell / LIST_GRID_COLUMNS * LIST_GRID_ROW;
                // Одиночный значок стоит посередине места под значки, пара — что остаётся и поверх что теряется.
                if (lossIcons[cell] == null) {
                    window.add(icon(cellIcons[cell], lr(x + (LIST_GRID_ICONS_W - LIST_GRID_ICON) / 2f, y, LIST_GRID_ICON,
                            LIST_GRID_ICON)));
                } else {
                    window.add(icon(cellIcons[cell], lr(x, y, LIST_GRID_ICON, LIST_GRID_ICON)));
                    window.add(icon(lossIcons[cell], lr(x + LIST_GRID_ICONS_W - LIST_GRID_ICON, y, LIST_GRID_ICON,
                            LIST_GRID_ICON)));
                }
                window.add(label(TextRole.CITY, TextAlign.LEFT, card.values().get(cell),
                        lr(x + LIST_GRID_ICONS_W + 4, y + 2, cellW - LIST_GRID_ICONS_W - 4, 14),
                        cell == 0 && card.starving() ? Tone.ALERT : Tone.NORMAL));
            }
            // Производство как у советника: значок, справа название и под ним срок.
            float iconTop = top + LIST_GRID_Y + 1;
            float labelX = buildX + LIST_ICON + 4;
            float labelW = LIST_BUILD_W - LIST_ICON - 4;
            if (card.build().isEmpty()) {
                window.add(label(TextRole.CITY, TextAlign.LEFT, "nothing", lr(labelX, iconTop + 10, labelW, 14), Tone.FAINT));
                continue;
            }
            Picture build = !card.buildBuilding().isEmpty() ? Picture.building(card.buildBuilding(), card.owner(), card.era())
                    : Picture.unit(card.buildUnit(), card.owner());
            build.setBounds(lr(buildX, iconTop, LIST_ICON, LIST_ICON));
            window.add(build);
            window.add(label(TextRole.CITY, TextAlign.LEFT, card.build(), lr(labelX, iconTop + 3, labelW, 14), Tone.LINK));
            window.add(label(TextRole.CITY, TextAlign.LEFT, card.buildTurns(), lr(labelX, iconTop + 17, labelW, 14), Tone.LINK));
        }
    }

    // ---- Середина и боковые панели

    private static final int HEAD = 50;
    private static final int HEADS_Y = 432;
    private static final int HEAD_GAP = 14;
    private static final int IMPROVEMENTS_Y = 530;
    private static final int IMPROVEMENT_ROW = 32;
    public static final int IMPROVEMENT_ROWS = 7;
    private int improvementScroll;

    private static float headStep(int population) {
        return Math.min(HEAD - 5, (WIDTH - 2f * HEAD - 3 * HEAD_GAP) / Math.max(1, population));
    }

    private float headX(int citizen) {
        List<Citizen> citizens = view.body().citizens();
        int population = citizens.size();
        float step = headStep(population);
        float width = HEAD + step * (population - 1) + HEAD_GAP * (population == 0 ? 0 : citizens.get(population - 1).gapsBefore());
        return (WIDTH - width) / 2 + citizen * step + HEAD_GAP * citizens.get(citizen).gapsBefore();
    }

    private int citizenAt(int mouseX, int mouseY) {
        float top = screenY(HEADS_Y);
        if (mouseY < top || mouseY >= top + HEAD * scale) {
            return -1;
        }
        // Головы стоят внахлёст, правая поверх левой: ищем справа.
        for (int citizen = view.body().citizens().size() - 1; citizen >= 0; citizen--) {
            float left = (frameX + headX(citizen)) * scale;
            if (mouseX >= left && mouseX < left + HEAD * scale) {
                return citizen;
            }
        }
        return -1;
    }

    /** Колесо мыши над списком построек листает его. */
    public void scrollImprovements(int amount, int mouseX, int mouseY) {
        if (mouseX < (frameX + 160) * scale && mouseY >= screenY(IMPROVEMENTS_Y)) {
            improvementScroll = Math.max(0, Math.min(Math.max(0, view.body().improvements().size() - IMPROVEMENT_ROWS),
                    improvementScroll + amount));
        }
    }

    private Label small(String text, TextAlign align, float x, float y, float width, Tone tone) {
        return label(TextRole.CITY, align, text, r(x, y, width, 14), tone);
    }

    private IconRow row(CityIcon icon, int count, boolean fromRight, float x, float y, float width, float height, float step) {
        IconRow row = new IconRow(icon, count, fromRight, step);
        row.setBounds(r(x, y, width, height));
        return row;
    }

    private void addBody(Window window, int mouseX, int mouseY) {
        Body body = view.body();
        window.add(small("STRATEGIC RESOURCES", TextAlign.LEFT, 17, 9, 270, Tone.NORMAL));
        for (int i = 0; i < body.strategic().size() && i < 9; i++) {
            Strategic resource = body.strategic().get(i);
            float left = 6 + i * 36;
            Picture icon = new Picture(PictureKind.RESOURCE, resource.icon(), "", -1, 0, 0, 0);
            icon.setBounds(r(left, 20, 50, 50));
            window.add(icon);
            window.add(small(String.valueOf(resource.count()), TextAlign.CENTER, left, 66, 50, Tone.NORMAL));
        }
        window.add(small("CULTURE", TextAlign.LEFT, 713, 9, 60, Tone.NORMAL));
        window.add(small(body.cultureGain(), TextAlign.LEFT, 773, 9, 100, Tone.NORMAL));
        if (body.cultureFraction() >= 0) {
            ProgressBar bar = new ProgressBar(body.cultureFraction());
            bar.setBounds(r(719, 37, 107, 16));
            window.add(bar);
        }
        if (!body.cultureExpand().isEmpty()) {
            window.add(small(body.cultureExpand(), TextAlign.CENTER, 719, 39, 107, Tone.NORMAL));
        }
        window.add(small(body.cultureTotal(), TextAlign.LEFT, 720, 61, 110, Tone.NORMAL));
        // Головы жителей внизу окна с картой; над ними — беспорядки или праздник.
        for (int i = 0; i < body.citizens().size(); i++) {
            Citizen citizen = body.citizens().get(i);
            Picture head = Picture.citizen(citizen.nation(), body.era(), i, citizen.mood());
            head.setBounds(r(headX(i), HEADS_Y, HEAD, HEAD));
            window.add(head);
        }
        if (!body.mood().isEmpty()) {
            window.add(small(body.mood(), TextAlign.CENTER, 0, 420, WIDTH, body.mood().startsWith("CIVIL") ? Tone.ALERT : Tone.NORMAL));
        }
        // Низ слева: постройки (колесо листает) и роскошь.
        window.add(small("IMPROVEMENTS", TextAlign.LEFT, 11, 515, 140, Tone.NORMAL));
        int shown = Math.min(IMPROVEMENT_ROWS, Math.max(0, body.improvements().size() - improvementScroll));
        for (int i = 0; i < shown; i++) {
            Improvement building = body.improvements().get(improvementScroll + i);
            float top = IMPROVEMENTS_Y + i * IMPROVEMENT_ROW;
            Picture icon = Picture.building(building.id(), body.owner(), body.era());
            icon.setBounds(r(3, top, IMPROVEMENT_ROW, IMPROVEMENT_ROW));
            window.add(icon);
            window.add(small(building.name(), TextAlign.LEFT, 38, top + 1, 106, Tone.NORMAL));
            window.add(row(CityIcon.UPKEEP, building.upkeep(), false, 38, top + 16, 50, 15, 17));
            window.add(row(CityIcon.NOTE, building.culture(), false, 90, top + 15, 34, 16, 16));
            window.add(row(CityIcon.HAPPY_FACE, building.happy(), false, 90 + (building.culture() > 0 ? 36 : 0), top + 16,
                    54 - (building.culture() > 0 ? 36 : 0), 15, 15));
        }
        if (body.improvements().isEmpty()) {
            window.add(small("none", TextAlign.LEFT, 11, IMPROVEMENTS_Y + 6, 140, Tone.FAINT));
        }
        if (body.improvements().size() > IMPROVEMENT_ROWS) {
            float track = IMPROVEMENT_ROWS * IMPROVEMENT_ROW;
            float thumb = track * IMPROVEMENT_ROWS / body.improvements().size();
            float offset = track * improvementScroll / body.improvements().size();
            ScrollBar bar = new ScrollBar(offset / track, thumb / track, 0);
            bar.setBounds(r(146, IMPROVEMENTS_Y, 6, track));
            window.add(bar);
        }
        window.add(small("LUXURIES", TextAlign.LEFT, 162, 515, 115, Tone.NORMAL));
        float luxuryY = 533;
        int listed = 0;
        for (Luxury kind : body.luxuries()) {
            if (luxuryY > 690) {
                break;
            }
            Picture icon = new Picture(PictureKind.LUXURY_ICON, kind.cell(), kind.name(), -1, 0, 0, 0);
            icon.setBounds(r(178, luxuryY, 20, 20));
            window.add(icon);
            window.add(small("(" + kind.count() + ")", TextAlign.LEFT, 158, luxuryY + 4, 20, Tone.NORMAL));
            window.add(row(CityIcon.HAPPY_FACE, kind.faces(), false, 214, luxuryY + 3, 62, 15, 15));
            luxuryY += 22;
            listed++;
        }
        if (listed == 0) {
            window.add(small("none", TextAlign.LEFT, 166, luxuryY, 110, Tone.FAINT));
        }
        window.add(small("POLLUTION", TextAlign.LEFT, 162, 719, 115, Tone.NORMAL));
        // Производство, еда, торговля.
        window.add(small(body.productionText(), TextAlign.LEFT, 294, 513, 300, Tone.NORMAL));
        window.add(row(CityIcon.SHIELD, body.shields(), true, 290, 527, 542, 18, 28));
        for (int action = 0; action < 2; action++) {
            Button button = new Button(ButtonKind.CITY_ACTION);
            button.setCommand(action);
            button.setBounds(r(action == 0 ? 835 : 860, 520, 28, 28));
            button.setState(button.bounds().right() > 0 && mouseX >= button.bounds().x() && mouseX < button.bounds().right()
                    && mouseY >= button.bounds().y() && mouseY < button.bounds().bottom(), false);
            window.add(button);
        }
        window.add(small(body.foodText(), TextAlign.LEFT, 294, 560, 300, Tone.NORMAL));
        window.add(row(CityIcon.FOOD, body.eaten(), false, 290, 573, 210, 17, 19));
        window.add(row(CityIcon.FOOD, Math.max(0, body.surplus()), true, 510, 573, 258, 17, 30));
        window.add(small(body.growth(), TextAlign.CENTER, 776, 560, 124, body.starving() ? Tone.ALERT : Tone.NORMAL));
        IconBox foodBox = new IconBox(CityIcon.FOOD, CityIcon.EMPTY_FOOD, body.foodStock(), body.foodBox());
        foodBox.setBounds(r(800, 580, 72, 176));
        window.add(foodBox);
        window.add(small(body.commerceText(), TextAlign.LEFT, 294, 615, 300, Tone.NORMAL));
        window.add(row(CityIcon.COMMERCE, body.taxes(), true, 292, 626, 388, 20, 14));
        window.add(row(CityIcon.COMMERCE, body.science(), true, 292, 657, 388, 20, 14));
        window.add(row(CityIcon.COMMERCE, body.luxury(), true, 292, 688, 388, 20, 14));
        window.add(small(body.taxText(), TextAlign.LEFT, 722, 630, 80, Tone.NORMAL));
        window.add(small(body.scienceText(), TextAlign.LEFT, 722, 661, 80, Tone.NORMAL));
        window.add(small(body.luxuryText(), TextAlign.LEFT, 722, 693, 80, Tone.NORMAL));
        window.add(icon(CityIcon.FLASK, r(694, 655, 24, 24)));
        window.add(icon(CityIcon.FACE, r(697, 691, 16, 16)));
        window.add(icon(CityIcon.COMMERCE, r(690, 624, 22, 22)));
        // Гарнизон: юниты одним рядом, у каждого огонёк и полоска здоровья.
        window.add(small("GARRISON", TextAlign.LEFT, 305, 719, 120, Tone.NORMAL));
        for (int i = 0; i < body.garrison().size() && i < 13; i++) {
            Soldier soldier = body.garrison().get(i);
            float left = 295 + i * 38;
            Picture unit = Picture.unit(soldier.type(), body.owner());
            unit.setBounds(r(left + 5, 734, 32, 32));
            window.add(unit);
            float barH = soldier.maxHp() <= 0 ? 0 : soldier.maxHp() * Math.min(5, 20f / soldier.maxHp());
            Picture led = Picture.of(PictureKind.LED, soldier.led(), "", -1, 0, 0);
            led.setBounds(r(left, 734 + 31 - barH - 1 - 12, 12, 12));
            window.add(led);
            if (soldier.maxHp() > 0) {
                Picture health = Picture.of(PictureKind.HEALTH_BAR, soldier.hp(), "", -1, 0, soldier.maxHp());
                health.setBounds(r(left + 1, 734 + 31 - 20, 4, 21));
                window.add(health);
            }
        }
        // Справа: кнопка производства и ящик щитов под ней.
        Product product = body.product();
        Button production = new Button(ButtonKind.CITY_PRODUCTION);
        production.setBounds(r(904, 512, 116, 95));
        production.setHighlighted(productionOpen);
        production.setState(mouseX >= production.bounds().x() && mouseX < production.bounds().right()
                && mouseY >= production.bounds().y() && mouseY < production.bounds().bottom(), false);
        window.add(production);
        if (product.kind() == 1) {
            Picture standing = Picture.of(PictureKind.STANDING_UNIT, 0, product.id(), body.owner(), 0, 0);
            standing.setBounds(r(904 + 8 + (116 - 8 - 32) / 2f, 532, 32, 32));
            window.add(standing);
        } else if (product.kind() == 2) {
            Picture large = Picture.of(PictureKind.BUILDING_LARGE, 0, product.id(), body.owner(), body.era(), 0);
            large.setBounds(r(904 + 8 + (116 - 8 - 50) / 2f, 528, 50, 40));
            window.add(large);
        }
        window.add(small(product.kind() == 0 ? "Nothing" : product.name(), TextAlign.CENTER, 904 + 8, product.kind() == 0 ? 548 : 574,
                116 - 8, product.kind() == 0 ? Tone.FAINT : Tone.NORMAL));
        window.add(small(product.status(), TextAlign.CENTER, 900, 611, 124, product.kind() == 0 ? Tone.FAINT : Tone.NORMAL));
        if (product.kind() != 0) {
            IconBox shieldBox = new IconBox(CityIcon.SHIELD, CityIcon.EMPTY_SHIELD, product.stock(), product.cost());
            shieldBox.setBounds(r(905, 628, 110, 132));
            window.add(shieldBox);
        }
        int hoverCitizen = citizenAt(mouseX, mouseY);
        if (hoverCitizen >= 0 && hoverCitizen < body.citizens().size()) {
            Tooltip hint = new Tooltip(citizenHint.apply(body.citizens().get(hoverCitizen)));
            hint.setBounds(r(headX(hoverCitizen) + HEAD / 2f - 70, HEADS_Y + 2, 140, 14));
            window.add(hint);
        }
    }

    private boolean productionOpen;
    private java.util.function.Function<Citizen, String> citizenHint = citizen -> "";

    /** Подпись над головой жителя («Unhappy citizen (Japan)») собирает контроллер. */
    public void setCitizenHint(java.util.function.Function<Citizen, String> citizenHint) {
        this.citizenHint = citizenHint;
    }

    /** Открыт ли список производства: кнопка производства нажата. */
    public void setProductionOpen(boolean productionOpen) {
        this.productionOpen = productionOpen;
    }

    // ---- Список «что строить»

    private static final int CHOOSER_X = 814;
    private static final int CHOOSER_Y = 129;
    private static final int CHOOSER_W = 203;
    private static final int CHOOSER_H = 360;
    private static final int CHOOSER_FIRST_ROW = 62;
    private static final int CHOOSER_ROW = 41;
    public static final int CHOOSER_MAX_ROWS = 7;
    private static final int LIST_CHOOSER_X = 4;
    private static final int LIST_CHOOSER_ABOVE = 60;
    private int chooserCity = -1;
    private int chooserRow = -1;
    private int chooserScroll;

    /** Открывает список для города: {@code row} — строка плашки, из которой он открыт, или -1 (кнопкой в рамке). */
    public void openChooser(int city, int row) {
        chooserCity = city;
        chooserRow = row;
        chooserScroll = 0;
    }

    public void closeChooser() {
        chooserCity = -1;
        chooserRow = -1;
    }

    public boolean chooserOpen() {
        return chooserCity >= 0;
    }

    public int chooserCity() {
        return chooserCity;
    }

    /** Строка плашки, в которой лежит город (видимая), или -1. */
    public int plaqueRowOf(int city) {
        List<Card> cards = view.plaque().cards();
        for (int i = listScroll; i < cards.size() && i < listScroll + listRows(); i++) {
            if (cards.get(i).city() == city) {
                return i - listScroll;
            }
        }
        return -1;
    }

    /** Левый край и верх списка в точках экрана. */
    private float[] chooserOrigin() {
        if (chooserRow < 0) {
            return new float[] {(frameX + CHOOSER_X) * scale, (CHOOSER_Y + drop) * scale};
        }
        float top = LIST_FIRST_ROW + chooserRow * LIST_ROW - LIST_CHOOSER_ABOVE;
        top = Math.max(WINDOW_TOP + 4, Math.min(top, HEIGHT + drop - CHOOSER_H - 4));
        return new float[] {(frameX + LIST_CHOOSER_X) * scale, top * scale};
    }

    private int chooserEntryAt(int mouseX, int mouseY) {
        float[] at = chooserOrigin();
        float x = (mouseX - at[0]) / scale;
        float y = (mouseY - at[1]) / scale - CHOOSER_FIRST_ROW;
        int row = (int) Math.floor(y / CHOOSER_ROW);
        int index = chooserScroll + row;
        return x >= 0 && x < CHOOSER_W && y >= 0 && row < CHOOSER_MAX_ROWS && index < view.chooser().size() ? index : -1;
    }

    public void scrollChooser(int amount) {
        chooserScroll = Math.max(0, Math.min(Math.max(0, view.chooser().size() - CHOOSER_MAX_ROWS), chooserScroll + amount));
    }

    private void addChooser(Window window, int mouseX, int mouseY) {
        float[] at = chooserOrigin();
        Picture panel = Picture.of(PictureKind.CHOOSER_PANEL);
        panel.setBounds(new Rect(at[0], at[1], CHOOSER_W * scale, CHOOSER_H * scale));
        window.add(panel);
        window.add(label(TextRole.CITY, TextAlign.CENTER, "PRODUCTION", new Rect(at[0], at[1] + 10 * scale, CHOOSER_W * scale,
                14 * scale), Tone.NORMAL));
        window.add(label(TextRole.CITY, TextAlign.CENTER, "choose what to build (wheel scrolls)",
                new Rect(at[0], at[1] + 32 * scale, CHOOSER_W * scale, 14 * scale), Tone.FAINT));
        int hover = chooserEntryAt(mouseX, mouseY);
        int shown = Math.min(CHOOSER_MAX_ROWS, Math.max(0, view.chooser().size() - chooserScroll));
        for (int i = 0; i < shown; i++) {
            ChooserEntry entry = view.chooser().get(chooserScroll + i);
            float top = CHOOSER_FIRST_ROW + i * CHOOSER_ROW;
            Row row = new Row(RowKind.CHOOSER_ROW);
            row.setBounds(new Rect(at[0] + 4 * scale, at[1] + top * scale, (CHOOSER_W - 8) * scale, CHOOSER_ROW * scale));
            row.setSelected(entry.current());
            row.setState(chooserScroll + i == hover, false);
            window.add(row);
            Picture icon = entry.isUnit() ? Picture.unit(entry.unit(), view.owner())
                    : Picture.building(entry.building(), view.owner(), view.era());
            icon.setBounds(new Rect(at[0] + 8 * scale, at[1] + (top + 4) * scale, 32 * scale, 32 * scale));
            window.add(icon);
            if (entry.isUnit()) {
                window.add(label(TextRole.CITY, TextAlign.LEFT, entry.name() + "  " + entry.detail(),
                        new Rect(at[0] + 44 * scale, at[1] + (top + 14) * scale, 100 * scale, 14 * scale), Tone.NORMAL));
                window.add(label(TextRole.CITY, TextAlign.RIGHT, entry.turns(),
                        new Rect(at[0] + 130 * scale, at[1] + (top + 14) * scale, (CHOOSER_W - 140) * scale, 14 * scale),
                        Tone.NORMAL));
            } else {
                window.add(label(TextRole.CITY, TextAlign.LEFT, entry.name(),
                        new Rect(at[0] + 44 * scale, at[1] + (top + 7) * scale, (CHOOSER_W - 50) * scale, 14 * scale),
                        Tone.NORMAL));
                window.add(label(TextRole.CITY, TextAlign.LEFT, entry.turns(),
                        new Rect(at[0] + 44 * scale, at[1] + (top + 23) * scale, (CHOOSER_W - 50) * scale, 14 * scale),
                        Tone.FAINT));
            }
        }
    }

    private static Picture icon(CityIcon icon, Rect bounds) {
        Picture picture = Picture.cityIcon(icon);
        picture.setBounds(bounds);
        return picture;
    }

    // ---- Раскладка

    /** Пересчитывает раскладку под размер окна; вызывать перед остальными методами кадра. */
    public void layout(int screenWidth, int screenHeight) {
        scale = screenHeight >= DOUBLE_HEIGHT ? 2
                : Math.min(1f, Math.min(screenWidth / (float) WIDTH, screenHeight / (float) HEIGHT));
        screenH = screenHeight;
        frameX = Math.max(0, screenWidth / scale - WIDTH) / 2;
        drop = Math.max(0, screenHeight / scale - HEIGHT);
    }

    /** Левый край рамки в точках экрана. */
    public float frameLeft() {
        return frameX * scale;
    }

    public float scale() {
        return scale;
    }

    /** Точка рамки, заданная от её верха, — в точке экрана (Y вниз): то, что ниже якоря, прибито к низу окна. */
    private float screenY(float yFromTop) {
        return (yFromTop >= ANCHOR_Y ? yFromTop + drop : yFromTop) * scale;
    }

    /** Прямоугольник рамки — в точках экрана. */
    public Rect r(float x, float yFromTop, float width, float height) {
        return new Rect((frameX + x) * scale, screenY(yFromTop), width * scale, height * scale);
    }

    /** Середина окна с картой на экране: сюда камера ставит город. */
    public float windowCenterX() {
        return (frameX + WIDTH / 2f) * scale;
    }

    /** Середина окна с картой по вертикали, Y вниз. */
    public float windowCenterY() {
        return (WINDOW_TOP + WINDOW_BOTTOM + drop) / 2f * scale;
    }

    /** Попадает ли точка экрана (Y вниз) в окно с картой. */
    public boolean insideWindow(int x, int y) {
        return x >= frameX * scale && x < (frameX + WIDTH) * scale && y >= WINDOW_TOP * scale
                && y < (WINDOW_BOTTOM + drop) * scale;
    }

    private static boolean inside(Rect r, int x, int y) {
        return x >= r.x() && x < r.right() && y >= r.y() && y < r.bottom();
    }

    // ---- Ввод

    /** Esc и крестик закрывают, стрелки у имени листают города. */
    public List<UiAction> update(FrameInput input, int screenWidth, int screenHeight) {
        List<UiAction> actions = new ArrayList<>();
        if (!open) {
            return actions;
        }
        layout(screenWidth, screenHeight);
        if (chooserOpen()) {
            // Пока открыт список, щелчок либо выбирает строку, либо закрывает его; Esc закрывает только список.
            if (input.escape()) {
                closeChooser();
            } else if (input.leftJustDown()) {
                int entry = chooserEntryAt(input.mouseX(), input.mouseY());
                if (entry >= 0) {
                    actions.add(new UiAction.CityBuild(chooserCity, view.chooser().get(entry).item()));
                }
                closeChooser();
            }
            return actions;
        }
        if (input.escape()) {
            actions.add(new UiAction.CityClose());
            return actions;
        }
        Rect close = r(CLOSE_X, CLOSE_Y, CLOSE_W, CLOSE_H);
        boolean overClose = inside(close, input.mouseX(), input.mouseY());
        if (input.leftJustDown()) {
            closePressed = overClose;
        }
        if (input.leftReleased()) {
            boolean closed = closePressed && overClose;
            closePressed = false;
            if (closed) {
                actions.add(new UiAction.CityClose());
                return actions;
            }
        }
        if (input.leftJustDown() && cardAt(input.mouseX(), input.mouseY()) >= 0) {
            Card card = view.plaque().cards().get(cardAt(input.mouseX(), input.mouseY()));
            if (overBuild(input.mouseX())) {
                actions.add(new UiAction.CityProduction(card.city()));
            } else if (card.city() != view.plaque().current()) {
                actions.add(new UiAction.CityPick(card.city()));
            }
            return actions;
        }
        if (input.leftJustDown()) {
            Rect production = r(904, 512, 116, 95);
            if (inside(production, input.mouseX(), input.mouseY())) {
                actions.add(new UiAction.CityChooser());
                return actions;
            }
            for (int action = 0; action < 2; action++) {
                if (inside(r(action == 0 ? 835 : 860, 520, 28, 28), input.mouseX(), input.mouseY())) {
                    actions.add(new UiAction.CityActionPressed(action));
                    return actions;
                }
            }
            int citizen = citizenAt(input.mouseX(), input.mouseY());
            if (citizen >= 0) {
                actions.add(new UiAction.CityCitizen(citizen));
                return actions;
            }
        }
        if (input.leftJustDown() && view.siblings()) {
            for (int arrow = 0; arrow < ARROW_X.length; arrow++) {
                if (inside(r(ARROW_X[arrow], ARROW_Y, ARROW_W, ARROW_H), input.mouseX(), input.mouseY())) {
                    actions.add(new UiAction.CityStep(arrow == 0 ? -1 : 1));
                }
            }
        }
        return actions;
    }

    // ---- Рисование

    private Label label(TextRole role, TextAlign align, String text, Rect bounds, Tone tone) {
        Label label = new Label(role, align, text);
        label.setBounds(bounds);
        label.setTone(tone);
        return label;
    }

    public void paint(Render render, int screenWidth, int screenHeight, int mouseX, int mouseYDown) {
        if (!open) {
            return;
        }
        layout(screenWidth, screenHeight);
        Window window = new Window(WindowKind.CITY);
        window.setBounds(new Rect(frameX * scale, 0, WIDTH * scale, screenHeight));
        Button close = new Button(ButtonKind.CITY_CLOSE);
        close.setBounds(r(CLOSE_X, CLOSE_Y, CLOSE_W, CLOSE_H));
        close.setState(inside(close.bounds(), mouseX, mouseYDown), closePressed);
        window.add(close);
        if (view.siblings()) {
            for (int arrow = 0; arrow < ARROW_X.length; arrow++) {
                Button step = new Button(ButtonKind.CITY_STEP);
                step.setCommand(arrow == 0 ? -1 : 1);
                step.setBounds(r(ARROW_X[arrow], ARROW_Y, ARROW_W, ARROW_H));
                step.setState(inside(step.bounds(), mouseX, mouseYDown), closePressed);
                window.add(step);
            }
        }
        addPlaque(window, chooserOpen() ? -1 : mouseX, mouseYDown);
        addBody(window, chooserOpen() ? -1 : mouseX, mouseYDown);
        if (chooserOpen()) {
            addChooser(window, mouseX, mouseYDown);
        }
        window.add(label(TextRole.CITY_TITLE, TextAlign.CENTER, view.name(), r(303, 6, 407, 24), Tone.NORMAL));
        window.add(label(TextRole.CITY, TextAlign.CENTER, view.founded(), r(410, 33, 200, 14), Tone.FAINT));
        window.add(label(TextRole.CITY, TextAlign.LEFT, view.gold(), r(425, 48, 95, 14), Tone.NORMAL));
        window.add(label(TextRole.CITY, TextAlign.LEFT, view.population(), r(425, 64, 95, 14), Tone.NORMAL));
        window.add(label(TextRole.CITY, TextAlign.LEFT, view.government(), r(524, 48, 90, 14), Tone.NORMAL));
        window.add(label(TextRole.CITY, TextAlign.LEFT, view.turn(), r(524, 64, 90, 14), Tone.NORMAL));
        window.paintTree(render);
    }

    /** Население по правилу оригинала: единица на сумму 1..размер. */
    public static int population(int size) {
        return POPULATION_UNIT * size * (size + 1) / 2;
    }
}
