package dev.game4x.assets.civ3;

import java.util.Optional;

/**
 * Надстройка рельефа поверх базового слоя: холмы, горы, вулканы, лес, джунгли, болото.
 * В отличие от базового слоя, это спрайт самой клетки. Он выше клетки (72 или 88 пикселей против 64)
 * и рисуется так, чтобы низ совпал с нижним углом клетки, а лишнее торчало вверх.
 *
 * <p>Правила выбора — по {@code C7/MapView.cs} из OpenCiv3 (MIT). Не поддержано: ландшафтные
 * достопримечательности.
 *
 * @param file путь внутри установки, например {@code Art/Terrain/xhills.pcx}
 * @param x    левый верхний угол спрайта в листе
 */
public record Civ3TerrainOverlay(String file, int x, int y, int width, int height) {

    private static final String DIR = "Art/Terrain/";
    private static final int WIDTH = 128;
    private static final int HILLS_HEIGHT = 72;
    private static final int TALL_HEIGHT = 88;

    /**
     * Все аргументы-рельефы — id из игровых данных ("hills", "forest", "coast"); соседи — по экранным
     * диагоналям, то есть через стороны ромба, {@code null} за краем карты.
     *
     * @param terrain рельеф клетки
     * @param base    что лежит под ним (от этого зависит цвет подлеска)
     * @param snowCapped гора или вулкан в снегу
     * @param pine    лес хвойный
     * @param tileX   координаты клетки: выбирают один из равноценных вариантов картинки
     */
    public static Optional<Civ3TerrainOverlay> select(String terrain, String base, boolean snowCapped, boolean pine,
                                                      String northWest, String northEast,
                                                      String southWest, String southEast, int tileX, int tileY) {
        return select(terrain, null, base, snowCapped, pine, northWest, northEast, southWest, southEast,
                tileX, tileY);
    }

    /**
     * То же для клетки, у которой высота и покров независимы.
     *
     * @param terrain  высота клетки ("hills", "mountains", "volcano"), а у ровной клетки — её покров
     * @param ownCover покров клетки с высотой ("forest", "jungle") или {@code null}: заросшие холмы
     *                 и горы рисуются своим листом
     */
    public static Optional<Civ3TerrainOverlay> select(String terrain, String ownCover, String base,
                                                      boolean snowCapped, boolean pine,
                                                      String northWest, String northEast,
                                                      String southWest, String southEast, int tileX, int tileY) {
        String[] neighbors = {northWest, northEast, southWest, southEast};
        if (snowCapped && terrain.equals("mountains")) {
            return Optional.of(hilly(neighbors, null, tileX, TALL_HEIGHT,
                    "Mountains-snow.pcx", "Mountains-snow.pcx", "Mountains-snow.pcx"));
        }
        if (snowCapped && terrain.equals("volcano")) {
            return Optional.of(hilly(neighbors, null, tileX, TALL_HEIGHT,
                    "Volcanos-snow.pcx", "Volcanos-snow.pcx", "Volcanos-snow.pcx"));
        }
        if (pine && terrain.equals("forest")) {
            // Хвойный лес — третий блок листа, шесть вариантов в строке; «малых» спрайтов у него нет.
            int variant = variant(tileX, tileY, 12);
            return Optional.of(new Civ3TerrainOverlay(DIR + forestFile(base),
                    variant % 6 * WIDTH, 704 + variant / 6 * TALL_HEIGHT, WIDTH, TALL_HEIGHT));
        }
        return switch (terrain) {
            case "hills" -> Optional.of(hilly(neighbors, ownCover, tileX, HILLS_HEIGHT,
                    "xhills.pcx", "hill forests.pcx", "hill jungle.pcx"));
            case "mountains" -> Optional.of(hilly(neighbors, ownCover, tileX, TALL_HEIGHT,
                    "Mountains.pcx", "mountain forests.pcx", "mountain jungles.pcx"));
            case "volcano" -> Optional.of(hilly(neighbors, ownCover, tileX, TALL_HEIGHT,
                    "Volcanos.pcx", "Volcanos forests.pcx", "Volcanos jungles.pcx"));
            // В листах лесов блоки идут сверху вниз: большие и малые джунгли, большой и малый лес, хвойный лес.
            case "jungle" -> Optional.of(vegetation("grassland forests.pcx", 0, 4, 6, neighbors, tileX, tileY));
            case "forest" -> Optional.of(vegetation(forestFile(base), 352, 4, 5, neighbors, tileX, tileY));
            case "marsh" -> Optional.of(vegetation("marsh.pcx", 0, 4, 5, neighbors, tileX, tileY));
            default -> Optional.empty();
        };
    }

    /**
     * Река в точке, где сходятся четыре клетки. Спрайт размером с клетку рисуется центром в эту точку.
     * В листе 4×4 номер спрайта — маска «по каким из четырёх сторон, сходящихся в точке, течёт река».
     * Правила — по {@code RiverLayer} из OpenCiv3.
     *
     * @param upLeft      река на стороне, уходящей от точки вверх-влево; остальные — аналогично
     * @param touchesWater есть ли среди четырёх клеток вокруг точки вода: тогда конец реки — устье
     * @return пусто, если реки в этой точке нет
     */
    public static Optional<Civ3TerrainOverlay> river(boolean upLeft, boolean upRight, boolean downLeft,
                                                     boolean downRight, boolean touchesWater) {
        int index = (upLeft ? 1 : 0) + (upRight ? 2 : 0) + (downLeft ? 4 : 0) + (downRight ? 8 : 0);
        if (index == 0) {
            return Optional.empty();
        }
        // Конец реки на суше — исток; у воды — дельта. Середина русла лежит в том же листе, что и дельты.
        boolean isEnd = Integer.bitCount(index) == 1;
        String file = isEnd && !touchesWater ? "mtnRivers.pcx" : "deltaRivers.pcx";
        return Optional.of(new Civ3TerrainOverlay(DIR + file, index % 4 * WIDTH, index / 4 * 64, WIDTH, 64));
    }

    /**
     * Зелень поймы вдоль реки. Лист устроен так же, как листы рек: спрайт лежит в точке, где сходятся
     * четыре клетки, а его номер — маска сторон с поймой.
     *
     * @param upLeft на стороне, уходящей от точки вверх-влево, течёт река, и хотя бы один её берег —
     *               пойма; остальные — аналогично
     */
    public static Optional<Civ3TerrainOverlay> floodPlain(boolean upLeft, boolean upRight, boolean downLeft,
                                                          boolean downRight) {
        int index = (upLeft ? 1 : 0) + (upRight ? 2 : 0) + (downLeft ? 4 : 0) + (downRight ? 8 : 0);
        if (index == 0) {
            return Optional.empty();
        }
        return Optional.of(new Civ3TerrainOverlay(DIR + "floodplains.pcx", index % 4 * WIDTH, index / 4 * 64, WIDTH, 64));
    }

    /**
     * Морской лёд: лист 8×4 спрайтов размером с клетку. Строки листа: сплошной лёд; лёд с открытой
     * водой снизу (южная кромка северной шапки); сплошной лёд; лёд с открытой водой сверху
     * (северная кромка южной шапки).
     *
     * @param iceNorth есть ли лёд на клетках выше по экрану (хотя бы на одной из двух)
     * @param iceSouth есть ли лёд на клетках ниже по экрану
     */
    public static Civ3TerrainOverlay seaIce(boolean iceNorth, boolean iceSouth, int tileX, int tileY) {
        int row = !iceSouth ? 1 : !iceNorth ? 3 : Math.floorMod(tileX / 2 + tileY, 2) * 2;
        int column = Math.floorMod(tileX / 2 * 3 + tileY * 5, 8);
        return new Civ3TerrainOverlay(DIR + "polarICEcaps-final.pcx", column * WIDTH, row * 64, WIDTH, 64);
    }

    /**
     * Холмы и горы: лист 4×4, номер спрайта — битовая маска «с какой стороны тоже возвышенность»,
     * чтобы соседние горы сливались в хребет. Заросший вариант берётся, если лес или джунгли растут
     * на самой клетке, а без этого — в окружении леса или джунглей.
     */
    private static Civ3TerrainOverlay hilly(String[] neighbors, String ownCover, int tileX, int height,
                                            String bare, String forested, String jungled) {
        int index = 0;
        int hills = 0;
        int forests = 0;
        int jungles = 0;
        for (int i = 0; i < neighbors.length; i++) {
            if (isHilly(neighbors[i])) {
                index |= 1 << i;
                hills++;
            } else if ("forest".equals(neighbors[i])) {
                forests++;
            } else if ("jungle".equals(neighbors[i])) {
                jungles++;
            }
        }
        String file = bare;
        if ("forest".equals(ownCover)) {
            file = forested;
        } else if ("jungle".equals(ownCover)) {
            file = jungled;
        } else if (hills + forests + jungles == neighbors.length && forests + jungles > 0) {
            boolean forest = forests != jungles ? forests > jungles : Math.floorMod(tileX, 2) == 0;
            file = forest ? forested : jungled;
        }
        return new Civ3TerrainOverlay(DIR + file, index % 4 * WIDTH, index / 4 * height, WIDTH, height);
    }

    /**
     * Лес, джунгли, болото: блок «больших» спрайтов и сразу под ним блок «малых», в каждом по две
     * строки вариантов. Малые — для клеток у воды, чтобы деревья не залезали на берег.
     */
    private static Civ3TerrainOverlay vegetation(String file, int largeBlockY, int largeColumns, int smallColumns,
                                                 String[] neighbors, int tileX, int tileY) {
        boolean nearWater = false;
        for (String neighbor : neighbors) {
            nearWater |= isWater(neighbor);
        }
        int blockY = nearWater ? largeBlockY + 2 * TALL_HEIGHT : largeBlockY;
        int columns = nearWater ? smallColumns : largeColumns;
        int variant = variant(tileX, tileY, 2 * columns);
        return new Civ3TerrainOverlay(DIR + file, variant % columns * WIDTH,
                blockY + variant / columns * TALL_HEIGHT, WIDTH, TALL_HEIGHT);
    }

    /**
     * Один из {@code count} равноценных вариантов картинки для клетки. Зависит только от позиции,
     * поэтому картинка не мерцает, но выглядит случайным: если брать вариант по остатку от координат,
     * как в OpenCiv3, одинаковые деревья выстраиваются в ряды.
     */
    static int variant(int tileX, int tileY, int count) {
        int h = tileX * 0x9E3779B1 + tileY * 0x85EBCA6B;
        h ^= h >>> 15;
        h *= 0x2C1B3C6D;
        h ^= h >>> 12;
        return Math.floorMod(h, count);
    }

    private static String forestFile(String base) {
        return switch (base) {
            case "grassland" -> "grassland forests.pcx";
            case "plains" -> "plains forests.pcx";
            default -> "tundra forests.pcx";
        };
    }

    private static boolean isHilly(String terrain) {
        return "hills".equals(terrain) || "mountains".equals(terrain) || "volcano".equals(terrain);
    }

    private static boolean isWater(String terrain) {
        return terrain != null && Civ3BaseTerrain.fromId(terrain).map(Civ3BaseTerrain::isWater).orElse(false);
    }
}
