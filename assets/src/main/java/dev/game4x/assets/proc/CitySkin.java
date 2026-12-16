package dev.game4x.assets.proc;

import java.awt.Color;

/**
 * «Скин» культуры для городов собственной графики. Структура графики одна на всех: типовые дома, фирменные здания,
 * центральная постройка, небоскрёб-визитка и заводы с трубами рисуют модули ({@link HouseKit}, {@link LandmarkKit},
 * {@link TowerKit}, {@link IndustryKit}) по типам из этого класса. Скин лишь говорит, какие типы у культуры в какую эпоху
 * и в какой палитре: так облик культуры меняется данными, а не ветвлением в коде рисования.
 *
 * <p>Номера стилей совпадают с {@code ProcArt.CITY_*}.
 */
final class CitySkin {

    /** Типовые дома: рисуются по участку (x, y, w, d) и высоте h в палитре скина. */
    enum House {
        ROUND_HUT, CABIN, DUGOUT, PAGODA_HUT, MUD_BOX, TILED_HUT,
        PLASTER_GABLE, PAGODA_HOUSE, DOME_BOX, LOW_GABLE, SPIKE_MUD,
        ROW_HOUSE, PAGODA_ROW, FLAT_HOUSE, PASTEL_GABLE, BROWNSTONE, SPIKE_OCHRE,
        /** Европа, средневековье: фахверк с нависающим верхним этажом, под черепицей или соломой; каменный дом со сланцем. */
        HALF_TIMBER, HALF_TIMBER_THATCH, STONE_HOUSE,
        /** Средиземноморье: побелённый дом с плоской крышей-террасой, дом с аркадой, вилла с низкой вальмовой кровлей. */
        TERRACE, ARCADE, HIP_VILLA,
        /** Восточная Азия: серая черепица с обычным скатом, соломенная пирамидальная кровля, двор за низкой стеной, плоская крыша. */
        GRAY_GABLE, THATCH_HIP, COURTYARD, FLAT_BOX,
        /** Америка до и после европейцев: соломенная палапа, глинобитные дома с балками, фальшфасад, коммерческое здание XIX века. */
        PALAPA, ADOBE, STEPPED_ADOBE, FALSE_FRONT, CAST_IRON,
        /** Невысокий дом современного города; крыша — {@link #lowRoof}. */
        LOWRISE,
        /** Цилиндрическая стеклянная башня (Средиземноморье, современность). */
        CYL_TOWER,
        /** Башня современного города: фасад из {@link #facades}, венец — {@link #crown}. */
        TOWER
    }

    /** Фирменные здания культуры на месте обычного дома. */
    enum Icon {
        HALL, CHURCH, PAVILION, PAGODA, ZIGGURAT, MOSQUE, PYRAMID, CHURCH_WHITE, CONE_TOWER, MUD_MOSQUE, TEMPLE, AQUEDUCT,
        COLONNADE, CLASSIC_DOME,
        /** Небоскрёб-визитка культуры ({@link #signature}). */
        SIGNATURE
    }

    /** Центральная постройка: в древности своя, потом памятник культуры, в поздних эпохах у некоторых — небоскрёб. */
    enum Centre {
        HALL_STELE, PAVILION, ZIGGURAT, PYRAMID4, HALL_CONE, TEMPLE,
        /** Европа: церковь с одной башней, крестообразная церковь, готический собор. */
        CHURCH, MINSTER, GOTHIC,
        /** Средиземноморье: базилика с кампанилой, церковь с куполом, Флорентийский Дуомо. */
        BASILICA, DOME_CHURCH, DUOMO,
        /** Азия: пагода, число ярусов растёт с размером города (3, 5, 7). */
        PAGODA,
        MOSQUE, PYRAMID5, MUD_MOSQUE,
        PLAIN_TOWER_STONE, PLAIN_TOWER_SAND, COPPER_TOWER, DECO_TOWER, DOME_TOWER, CLOCK_TOWER
    }

    /** Небоскрёбы-визитки (малые, для кварталов современного города). */
    enum Tower {
        GOTHIC, PAGODA, MINARET, DECO_SMALL, SPIKE, CAMPANILE, CYLINDER
    }

    /** Венец башни современного города. */
    enum Crown {
        SPIRE, PAGODA, GOLD_DOME, TURQUOISE_PYRAMID, SPIKES, GREEN_DOME
    }

    /** Крыша невысокого дома современного города. */
    enum LowRoof {
        GABLE, PAGODA, CORNICE, STEPPED, SPIKES, HIP
    }

    enum Tree {
        BROADLEAF, DRY_BROADLEAF, ACACIA, CYPRESS
    }

    /** Заводские здания с дымящими трубами. */
    enum Industry {
        FACTORY, TWIN_STACK, TANK_WORKS
    }

    /** Палитра: цвета стен, крыш, камня, кровли, дерева, мощения и акцента культуры. */
    static final class Pal {
        final Color wall;
        final Color wall2;
        final Color roof;
        final Color roof2;
        final Color stone;
        final Color thatch;
        final Color mud;
        final Color brick;
        final Color slate;
        final Color wood;
        final Color paving;
        final Color accent;

        Pal(int... v) {
            Color[] c = new Color[12];
            for (int i = 0; i < 12; i++) {
                c[i] = new Color(v[i * 3], v[i * 3 + 1], v[i * 3 + 2]);
            }
            wall = c[0];
            wall2 = c[1];
            roof = c[2];
            roof2 = c[3];
            stone = c[4];
            thatch = c[5];
            mud = c[6];
            brick = c[7];
            slate = c[8];
            wood = c[9];
            paving = c[10];
            accent = c[11];
        }

        private Pal(Pal b, double wallK, double roofK) {
            wall = tone(b.wall, wallK);
            wall2 = tone(b.wall2, wallK);
            stone = tone(b.stone, wallK);
            mud = tone(b.mud, wallK);
            brick = tone(b.brick, wallK);
            roof = tone(b.roof, roofK);
            roof2 = tone(b.roof2, roofK);
            thatch = tone(b.thatch, roofK);
            slate = tone(b.slate, roofK);
            wood = b.wood;
            paving = b.paving;
            accent = b.accent;
        }

        /** Та же палитра с оттенком стен и кровли чуть другим: соседние дома одного типа не выглядят близнецами. */
        Pal tinted(double wallK, double roofK) {
            return new Pal(this, wallK, roofK);
        }

        private static Color tone(Color c, double f) {
            return new Color(Math.max(0, Math.min(255, (int) (c.getRed() * f))), Math.max(0, Math.min(255, (int) (c.getGreen() * f))),
                    Math.max(0, Math.min(255, (int) (c.getBlue() * f))));
        }
    }

    final int style;
    final Pal pal;
    /** Фасады башен современного города: стекло вперемешку с материалами своей культуры. */
    final Color[] facades;
    /** Тона невысоких домов современного города и домов-«пастелей»: у культуры свой узкий набор. */
    final Color[] lowTones;
    /** Цвет окон башен. */
    final Color pane;
    final Tree tree;
    final Crown crown;
    final LowRoof lowRoof;
    final Tower signature;

    private final House[][] houses;
    private final Icon[][] icons;
    private final Centre[][] centres;
    private final Industry[][] industry;

    private CitySkin(int style, Pal pal, Color[] facades, Color[] lowTones, Color pane, Tree tree, Crown crown, LowRoof lowRoof,
                     Tower signature, House[][] houses, Icon[][] icons, Centre[][] centres, Industry[][] industry) {
        this.style = style;
        this.pal = pal;
        this.facades = facades;
        this.lowTones = lowTones;
        this.pane = pane;
        this.tree = tree;
        this.crown = crown;
        this.lowRoof = lowRoof;
        this.signature = signature;
        this.houses = houses;
        this.icons = icons;
        this.centres = centres;
        this.industry = industry;
    }

    /** Типы домов эры: выбор случайный, число повторов в списке — вес. */
    House[] houses(int era) {
        return houses[era];
    }

    Icon[] icons(int era) {
        return icons[era];
    }

    Centre centre(int era, int level) {
        return centres[era][level];
    }

    /** Заводы эры; пусто до индустриальной. */
    Industry[] industry(int era) {
        return industry[era];
    }

    private static Color c(int r, int g, int b) {
        return new Color(r, g, b);
    }

    private static final Industry[] NO_INDUSTRY = {};
    private static final Industry[] WORKS = {Industry.FACTORY, Industry.FACTORY, Industry.TWIN_STACK, Industry.TANK_WORKS};

    private static House[] h(House... types) {
        return types;
    }

    private static Icon[] ic(Icon... types) {
        return types;
    }

    private static Centre[] cs(Centre small, Centre city, Centre metropolis) {
        return new Centre[] {small, city, metropolis};
    }

    /** Скин стиля {@code style}: 0 европейский, 1 восточноазиатский, 2 ближневосточный, 3 мезо/американский, 4 африканский, 5 средиземноморский. */
    static CitySkin of(int style) {
        Color glass = c(118, 160, 192);
        Color paneBlue = c(206, 228, 244);
        House[] modern = h(House.LOWRISE, House.LOWRISE, House.TOWER, House.TOWER, House.TOWER);
        return switch (style) {
            case 0 -> new CitySkin(0,
                    new Pal(234, 222, 196, 214, 196, 160, 178, 78, 54, 120, 70, 55, 160, 158, 150, 196, 168, 90,
                            176, 140, 100, 150, 74, 56, 84, 90, 104, 110, 78, 50, 168, 156, 132, 190, 40, 40),
                    new Color[] {c(140, 164, 184), c(168, 184, 196), c(214, 206, 190), c(160, 110, 95)},
                    new Color[] {c(238, 226, 200), c(224, 206, 172), c(232, 214, 190), c(214, 190, 160), c(236, 236, 232)}, paneBlue,
                    Tree.BROADLEAF, Crown.SPIRE, LowRoof.GABLE, Tower.GOTHIC,
                    new House[][] {h(House.CABIN, House.CABIN, House.CABIN, House.DUGOUT, House.DUGOUT),
                            h(House.HALF_TIMBER, House.HALF_TIMBER, House.HALF_TIMBER, House.HALF_TIMBER, House.HALF_TIMBER_THATCH,
                                    House.HALF_TIMBER_THATCH, House.STONE_HOUSE, House.STONE_HOUSE),
                            h(House.ROW_HOUSE, House.ROW_HOUSE, House.PLASTER_GABLE, House.FLAT_BOX, House.FLAT_BOX, House.FLAT_BOX,
                                    House.FLAT_HOUSE, House.FLAT_HOUSE), modern},
                    new Icon[][] {ic(Icon.HALL), ic(Icon.CHURCH), ic(Icon.CHURCH), ic(Icon.CHURCH, Icon.SIGNATURE)},
                    new Centre[][] {cs(Centre.HALL_STELE, Centre.HALL_STELE, Centre.HALL_STELE),
                            cs(Centre.CHURCH, Centre.MINSTER, Centre.GOTHIC),
                            cs(Centre.CHURCH, Centre.MINSTER, Centre.GOTHIC),
                            cs(Centre.CHURCH, Centre.MINSTER, Centre.GOTHIC)},
                    new Industry[][] {NO_INDUSTRY, NO_INDUSTRY, WORKS, WORKS});
            case 1 -> new CitySkin(1,
                    new Pal(240, 236, 224, 226, 214, 190, 70, 96, 98, 52, 70, 74, 170, 170, 165, 190, 164, 96,
                            190, 160, 120, 120, 118, 118, 60, 66, 76, 150, 40, 36, 188, 180, 160, 196, 150, 40),
                    new Color[] {glass, c(228, 224, 214), c(180, 90, 80), c(150, 176, 196)},
                    new Color[] {c(236, 190, 160), c(240, 214, 150), c(190, 214, 196), c(226, 170, 170), c(220, 224, 200), c(236, 236, 236)}, paneBlue,
                    Tree.BROADLEAF, Crown.PAGODA, LowRoof.PAGODA, Tower.PAGODA,
                    new House[][] {h(House.PAGODA_HUT, House.PAGODA_HUT, House.THATCH_HIP, House.THATCH_HIP, House.THATCH_HIP, House.COURTYARD),
                            h(House.GRAY_GABLE, House.GRAY_GABLE, House.GRAY_GABLE, House.PAGODA_HOUSE, House.PAGODA_HOUSE,
                                    House.COURTYARD, House.COURTYARD),
                            h(House.FLAT_BOX, House.FLAT_BOX, House.FLAT_BOX, House.FLAT_BOX, House.PAGODA_ROW),
                            h(House.FLAT_BOX, House.FLAT_BOX, House.LOWRISE, House.TOWER, House.TOWER, House.TOWER)},
                    new Icon[][] {ic(Icon.PAVILION), ic(Icon.PAGODA), ic(Icon.PAGODA), ic(Icon.PAGODA, Icon.SIGNATURE)},
                    new Centre[][] {cs(Centre.PAVILION, Centre.PAVILION, Centre.PAVILION),
                            cs(Centre.PAGODA, Centre.PAGODA, Centre.PAGODA), cs(Centre.PAGODA, Centre.PAGODA, Centre.PAGODA),
                            cs(Centre.PAGODA, Centre.PAGODA, Centre.PAGODA)},
                    new Industry[][] {NO_INDUSTRY, NO_INDUSTRY, WORKS, WORKS});
            case 2 -> new CitySkin(2,
                    new Pal(226, 200, 152, 210, 178, 128, 60, 150, 160, 220, 180, 70, 214, 196, 160, 196, 170, 110,
                            204, 168, 120, 210, 184, 140, 200, 190, 170, 120, 80, 50, 222, 204, 160, 36, 120, 150),
                    new Color[] {c(222, 200, 152), c(210, 184, 140), c(150, 196, 200), c(232, 214, 172)},
                    new Color[] {c(226, 200, 152), c(214, 188, 140), c(232, 212, 170), c(204, 178, 130), c(236, 226, 200)}, paneBlue,
                    Tree.DRY_BROADLEAF, Crown.GOLD_DOME, LowRoof.CORNICE, Tower.MINARET,
                    new House[][] {h(House.MUD_BOX, House.MUD_BOX, House.MUD_BOX, House.DOME_BOX),
                            h(House.DOME_BOX, House.DOME_BOX, House.FLAT_HOUSE), h(House.FLAT_HOUSE, House.FLAT_HOUSE, House.DOME_BOX),
                            modern},
                    new Icon[][] {ic(Icon.ZIGGURAT), ic(Icon.MOSQUE), ic(Icon.MOSQUE), ic(Icon.MOSQUE, Icon.SIGNATURE)},
                    new Centre[][] {cs(Centre.ZIGGURAT, Centre.ZIGGURAT, Centre.ZIGGURAT),
                            cs(Centre.MOSQUE, Centre.MOSQUE, Centre.MOSQUE),
                            cs(Centre.PLAIN_TOWER_SAND, Centre.DOME_TOWER, Centre.CLOCK_TOWER),
                            cs(Centre.PLAIN_TOWER_SAND, Centre.DOME_TOWER, Centre.CLOCK_TOWER)},
                    new Industry[][] {NO_INDUSTRY, NO_INDUSTRY, WORKS, WORKS});
            case 3 -> new CitySkin(3,
                    new Pal(200, 194, 172, 176, 170, 150, 170, 90, 60, 190, 160, 70, 184, 180, 160, 190, 160, 80,
                            190, 150, 100, 200, 120, 90, 150, 90, 70, 100, 70, 40, 172, 166, 140, 40, 150, 120),
                    new Color[] {c(222, 214, 196), c(206, 198, 180), c(110, 184, 170), c(140, 190, 186)},
                    new Color[] {c(232, 228, 214), c(220, 218, 206), c(206, 214, 214), c(236, 236, 232), c(214, 206, 190)}, c(176, 236, 224),
                    Tree.BROADLEAF, Crown.TURQUOISE_PYRAMID, LowRoof.STEPPED, Tower.DECO_SMALL,
                    new House[][] {h(House.PALAPA, House.PALAPA, House.PALAPA, House.ADOBE, House.ADOBE),
                            h(House.ADOBE, House.ADOBE, House.STEPPED_ADOBE, House.STEPPED_ADOBE, House.PALAPA),
                            h(House.FALSE_FRONT, House.FALSE_FRONT, House.FALSE_FRONT, House.FALSE_FRONT, House.CAST_IRON,
                                    House.CAST_IRON, House.CAST_IRON, House.BROWNSTONE), modern},
                    new Icon[][] {ic(Icon.PYRAMID), ic(Icon.PYRAMID), ic(Icon.CHURCH_WHITE), ic(Icon.SIGNATURE)},
                    new Centre[][] {cs(Centre.PYRAMID4, Centre.PYRAMID4, Centre.PYRAMID4),
                            cs(Centre.PYRAMID5, Centre.PYRAMID5, Centre.PYRAMID5),
                            cs(Centre.PLAIN_TOWER_STONE, Centre.COPPER_TOWER, Centre.DECO_TOWER),
                            cs(Centre.PLAIN_TOWER_STONE, Centre.COPPER_TOWER, Centre.DECO_TOWER)},
                    new Industry[][] {NO_INDUSTRY, NO_INDUSTRY, WORKS, WORKS});
            case 4 -> new CitySkin(4,
                    new Pal(200, 144, 98, 176, 122, 82, 150, 100, 70, 120, 132, 144, 188, 136, 96, 208, 178, 100,
                            192, 136, 92, 180, 112, 78, 128, 138, 150, 98, 68, 44, 208, 178, 130, 238, 228, 204),
                    new Color[] {c(214, 150, 104), c(200, 144, 98), c(228, 204, 156), c(150, 176, 196)},
                    new Color[] {c(236, 190, 160), c(240, 214, 150), c(190, 214, 196), c(226, 170, 170), c(220, 224, 200), c(236, 236, 236)}, paneBlue,
                    Tree.ACACIA, Crown.SPIKES, LowRoof.SPIKES, Tower.SPIKE,
                    new House[][] {h(House.ROUND_HUT, House.ROUND_HUT, House.ROUND_HUT, House.SPIKE_MUD), h(House.SPIKE_MUD, House.SPIKE_MUD, House.SPIKE_MUD, House.SPIKE_MUD,
                            House.SPIKE_MUD, House.SPIKE_MUD, House.SPIKE_MUD, House.ROUND_HUT, House.ROUND_HUT, House.ROUND_HUT),
                            h(House.SPIKE_OCHRE, House.SPIKE_OCHRE, House.SPIKE_OCHRE, House.SPIKE_MUD), modern},
                    new Icon[][] {ic(Icon.CONE_TOWER), ic(Icon.MUD_MOSQUE), ic(Icon.MUD_MOSQUE), ic(Icon.MUD_MOSQUE, Icon.SIGNATURE)},
                    new Centre[][] {cs(Centre.HALL_CONE, Centre.HALL_CONE, Centre.HALL_CONE),
                            cs(Centre.MUD_MOSQUE, Centre.MUD_MOSQUE, Centre.MUD_MOSQUE),
                            cs(Centre.MUD_MOSQUE, Centre.MUD_MOSQUE, Centre.MUD_MOSQUE),
                            cs(Centre.MUD_MOSQUE, Centre.MUD_MOSQUE, Centre.MUD_MOSQUE)},
                    new Industry[][] {NO_INDUSTRY, NO_INDUSTRY, WORKS, WORKS});
            default -> new CitySkin(5,
                    new Pal(238, 234, 224, 214, 200, 176, 196, 98, 62, 170, 80, 52, 206, 200, 188, 196, 170, 100,
                            205, 178, 130, 190, 110, 80, 160, 150, 140, 120, 84, 52, 200, 190, 170, 40, 110, 170),
                    new Color[] {c(238, 234, 224), c(214, 200, 176), c(200, 120, 90), c(168, 190, 200)},
                    new Color[] {c(240, 232, 214), c(236, 214, 170), c(226, 176, 140), c(238, 226, 200), c(228, 206, 170)}, paneBlue,
                    Tree.CYPRESS, Crown.GREEN_DOME, LowRoof.HIP, Tower.CAMPANILE,
                    new House[][] {h(House.TILED_HUT, House.TILED_HUT, House.TILED_HUT, House.TERRACE, House.TERRACE),
                            h(House.LOW_GABLE, House.PASTEL_GABLE, House.TERRACE, House.TERRACE, House.ARCADE, House.HIP_VILLA),
                            h(House.PASTEL_GABLE, House.HIP_VILLA, House.HIP_VILLA, House.ARCADE, House.ARCADE, House.TERRACE,
                                    House.TERRACE), h(House.LOWRISE, House.LOWRISE, House.LOWRISE, House.CYL_TOWER, House.TOWER, House.TOWER, House.TOWER, House.TOWER, House.TOWER, House.TOWER)},
                    new Icon[][] {ic(Icon.TEMPLE), ic(Icon.AQUEDUCT), ic(Icon.COLONNADE), ic(Icon.CLASSIC_DOME, Icon.SIGNATURE)},
                    new Centre[][] {cs(Centre.TEMPLE, Centre.TEMPLE, Centre.TEMPLE), cs(Centre.BASILICA, Centre.DOME_CHURCH, Centre.DUOMO),
                            cs(Centre.BASILICA, Centre.DOME_CHURCH, Centre.DUOMO), cs(Centre.BASILICA, Centre.DOME_CHURCH, Centre.DUOMO)},
                    new Industry[][] {NO_INDUSTRY, NO_INDUSTRY, WORKS, WORKS});
        };
    }
}
