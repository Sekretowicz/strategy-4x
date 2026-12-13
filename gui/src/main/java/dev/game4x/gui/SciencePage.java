package dev.game4x.gui;

import java.util.List;

/**
 * Научный советник: дерево технологий эпохи — рамки на местах из правил, названия, значки технологии и того, что она откроет;
 * внизу кнопки соседних эпох. Щелчок по ещё не известной технологии — выбрать её для изучения или поставить целью.
 */
public final class SciencePage extends AdvisorPage {
    public static final int ERAS = 4;
    private static final String[] ERA_NAMES = {"Ancient Times", "Middle Ages", "Industrial Ages", "Modern Times"};
    /** Рамки по эпохе и размеру: {x столбца «известна», y, ширина, высота}. */
    private static final int[][][] BOXES = {
            {{3, 9, 98, 64}, {1, 88, 159, 70}, {1, 170, 161, 101}, {1, 278, 188, 70}},
            {{3, 365, 98, 64}, {1, 445, 159, 70}, {1, 529, 160, 100}, {1, 636, 188, 70}},
            {{3, 719, 104, 67}, {3, 798, 158, 75}, {2, 883, 159, 101}, {1, 989, 188, 72}},
            {{1, 1075, 106, 69}, {1, 1156, 163, 75}, {1, 1238, 163, 103}, {1, 1346, 188, 72}}};
    public static final int BOX_STEP = 189;
    private static final int[] UNLOCKS = {1, 3, 6, 4};
    private static final int TALL = 2;
    private static final int TALL_ROW = 3;
    private static final int TECH_ICON_X = 9;
    private static final int TECH_ICON_Y = 27;
    private static final int TECH_ICON_SIZE = 32;
    private static final int UNLOCK_X = 47;
    private static final int UNLOCK_STEP = 33;
    private static final int NAME_X = 13;
    private static final int NAME_Y = 8;
    private static final int NAV_W = 128;
    private static final int NAV_H = 33;
    private static final int NAV_Y = 728;
    private static final int NAV_PREVIOUS_X = 229;
    private static final int NAV_NEXT_X = 671;
    private static final int NAV_ARROW_W = 44;

    /** Что откроет технология: юнит или постройка; {@code pedia} — ключ записи цивилопедии, {@code unit} — id типа юнита. */
    public record Unlock(String pedia, String unit) {
    }

    /**
     * Технология дерева.
     *
     * @param name      название с местом в очереди и сроком, как в оригинале
     * @param state     0 известна, 1 изучается или в очереди, 2 можно изучать, 3 закрыта
     * @param unlocks   что откроет игроку, не больше шести
     */
    public record Tech(int tech, String id, int era, int x, int y, String name, int state, boolean optional,
                       List<Unlock> unlocks) {
        public Tech {
            unlocks = List.copyOf(unlocks);
        }
    }

    public record View(List<Tech> techs, int owner, int playerEra) {
        public View {
            techs = List.copyOf(techs);
        }
    }

    private View view = new View(List.of(), 0, 0);
    private int era;
    private int hoverTech = -1;

    public void setView(View view) {
        this.view = view;
    }

    public void setEra(int era) {
        this.era = Math.max(0, Math.min(ERAS - 1, era));
    }

    public void shiftEra(int step) {
        setEra(era + step);
    }

    public int era() {
        return era;
    }

    /** Технология под курсором в последнем кадре или -1. */
    public int hoverTech() {
        return hoverTech;
    }

    @Override
    public int backgroundVariant() {
        return era;
    }

    private static int size(int count) {
        return count <= UNLOCKS[0] ? 0 : count <= UNLOCKS[1] ? 1 : count <= UNLOCKS[3] ? 3 : TALL;
    }

    private Tech techAt(float x, float y) {
        for (Tech tech : view.techs()) {
            if (tech.era() != era) {
                continue;
            }
            int[] box = BOXES[era][size(tech.unlocks().size())];
            if (AdvisorScreen.inside(x, y, tech.x(), tech.y(), box[2], box[3])) {
                return tech;
            }
        }
        return null;
    }

    @Override
    public void update(FrameInput input, AdvisorScreen.Frame frame, float x, float y, List<UiAction> actions) {
        if (!input.leftJustDown()) {
            return;
        }
        if (era > 0 && AdvisorScreen.inside(x, y, NAV_PREVIOUS_X - NAV_ARROW_W, NAV_Y, NAV_W + NAV_ARROW_W, NAV_H)) {
            shiftEra(-1);
        } else if (era < ERAS - 1 && AdvisorScreen.inside(x, y, NAV_NEXT_X, NAV_Y, NAV_W + NAV_ARROW_W, NAV_H)) {
            shiftEra(1);
        } else {
            Tech tech = techAt(x, y);
            if (tech != null && tech.state() != 0) {
                actions.add(new UiAction.AdvisorTech(tech.tech()));
            }
        }
    }

    @Override
    public void build(Window window, AdvisorScreen.Frame frame, float x, float y) {
        Tech under = techAt(x, y);
        hoverTech = under == null ? -1 : under.tech();
        for (Tech tech : view.techs()) {
            if (tech.era() != era) {
                continue;
            }
            int count = tech.unlocks().size();
            int size = size(count);
            int[] box = BOXES[era][size];
            TechBox frameBox = new TechBox(era, size, tech.state());
            frameBox.setBounds(frame.r(tech.x(), tech.y(), box[2], box[3]));
            window.add(frameBox);
            Tone tone = tech.tech() == hoverTech && tech.state() != 0 ? Tone.BAD : tech.state() == 1 ? Tone.QUEUE : Tone.TECH;
            small(window, frame, tech.name(), tech.x() + NAME_X, tech.y() + NAME_Y, box[2] - NAME_X - 7, TextAlign.LEFT, tone);
            Picture icon = Picture.tech(tech.id());
            icon.setBounds(frame.r(tech.x() + TECH_ICON_X, tech.y() + TECH_ICON_Y, TECH_ICON_SIZE, TECH_ICON_SIZE));
            window.add(icon);
            int perRow = size == TALL ? TALL_ROW : UNLOCKS[size];
            for (int i = 0; i < count; i++) {
                Unlock unlock = tech.unlocks().get(i);
                Picture unlockIcon = Picture.pedia(unlock.pedia(), unlock.unit(), view.owner(), view.playerEra());
                unlockIcon.setBounds(frame.r(tech.x() + UNLOCK_X + i % perRow * UNLOCK_STEP,
                        tech.y() + TECH_ICON_Y + i / perRow * UNLOCK_STEP, TECH_ICON_SIZE, TECH_ICON_SIZE));
                window.add(unlockIcon);
            }
            if (tech.optional()) {
                Picture sign = Picture.of(PictureKind.OPTIONAL_SIGN);
                sign.setBounds(frame.r(tech.x() + box[2] - 14, tech.y() - 6, 21, 21));
                window.add(sign);
            }
        }
        for (int side = 0; side < 2; side++) {
            if (side == 0 ? era == 0 : era == ERAS - 1) {
                continue;
            }
            int left = side == 0 ? NAV_PREVIOUS_X : NAV_NEXT_X;
            int arrowX = side == 0 ? left - NAV_ARROW_W + 2 : left + NAV_W - 2;
            Button nav = new Button(ButtonKind.ERA_STEP);
            nav.setCommand(side);
            nav.setText("To " + ERA_NAMES[era + (side == 0 ? -1 : 1)]);
            nav.setBounds(frame.r(left, NAV_Y, NAV_W, NAV_H));
            nav.setState(AdvisorScreen.inside(x, y, Math.min(left, arrowX), NAV_Y, NAV_W + NAV_ARROW_W, NAV_H), false);
            window.add(nav);
        }
        text(window, frame, TextRole.ADVISOR_ERA, TextAlign.CENTER, ERA_NAMES[era], NAV_PREVIOUS_X + NAV_W, NAV_Y + 3,
                NAV_NEXT_X - NAV_PREVIOUS_X - NAV_W, Tone.BLACK);
    }
}
