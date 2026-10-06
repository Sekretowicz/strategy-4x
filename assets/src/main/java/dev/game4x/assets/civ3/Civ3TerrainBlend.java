package dev.game4x.assets.civ3;

import java.util.EnumSet;
import java.util.Set;

import static dev.game4x.assets.civ3.Civ3BaseTerrain.COAST;
import static dev.game4x.assets.civ3.Civ3BaseTerrain.DESERT;
import static dev.game4x.assets.civ3.Civ3BaseTerrain.GRASSLAND;
import static dev.game4x.assets.civ3.Civ3BaseTerrain.OCEAN;
import static dev.game4x.assets.civ3.Civ3BaseTerrain.PLAINS;
import static dev.game4x.assets.civ3.Civ3BaseTerrain.SEA;
import static dev.game4x.assets.civ3.Civ3BaseTerrain.TUNDRA;

/**
 * Выбор спрайта для вершины, в которой сходятся четыре клетки.
 *
 * <p>Номер спрайта в листе — число в троичной системе: у каждого угла цифра 0–2 (номер его типа
 * рельефа в листе), веса углов: север 1, запад 3, восток 9, юг 27. Стороны света — экранные:
 * север вверху. Спрайт рисуется так, чтобы его центр попал в вершину, то есть в верхний угол
 * южной клетки.
 *
 * <p>Правила выбора листа повторяют {@code C7Engine/TerrainTextureFiles.cs} из OpenCiv3 (MIT).
 *
 * @param sheet лист
 * @param index номер спрайта в листе, 0–80, построчно
 */
public record Civ3TerrainBlend(Civ3TerrainSheet sheet, int index) {

    private static final int[] CORNER_WEIGHTS = {1, 3, 9, 27};

    public int column() {
        return index % Civ3TerrainSheet.COLUMNS;
    }

    public int row() {
        return index / Civ3TerrainSheet.COLUMNS;
    }

    /**
     * @param variant любое число; выбирает один из равноценных вариантов там, где они есть
     *                (сплошное море, сплошной океан). Чтобы картинка не мерцала, передавать
     *                значение, зависящее только от позиции вершины.
     */
    public static Civ3TerrainBlend select(Civ3BaseTerrain north, Civ3BaseTerrain west,
                                          Civ3BaseTerrain east, Civ3BaseTerrain south, int variant) {
        Civ3BaseTerrain[] corners = {north, west, east, south};
        Set<Civ3BaseTerrain> present = EnumSet.of(north, west, east, south);

        if (present.equals(EnumSet.of(OCEAN))) {
            return new Civ3TerrainBlend(Civ3TerrainSheet.WOOO, Math.floorMod(variant, Civ3TerrainSheet.SPRITE_COUNT));
        }
        if (present.equals(EnumSet.of(SEA))) {
            return new Civ3TerrainBlend(Civ3TerrainSheet.WSSS, Math.floorMod(variant, Civ3TerrainSheet.SPRITE_COUNT));
        }
        boolean allWater = present.stream().allMatch(Civ3BaseTerrain::isWater);
        Civ3TerrainSheet sheet = allWater ? Civ3TerrainSheet.WCSO : landSheet(present);

        int index = 0;
        for (int i = 0; i < corners.length; i++) {
            index += CORNER_WEIGHTS[i] * slot(sheet, corners[i]);
        }
        return new Civ3TerrainBlend(sheet, index);
    }

    private static Civ3TerrainSheet landSheet(Set<Civ3BaseTerrain> present) {
        boolean desert = present.contains(DESERT);
        boolean plains = present.contains(PLAINS);
        boolean grass = present.contains(GRASSLAND);
        // Суша в листах граничит только с побережьем; море и океан рядом с сушей рисуются как побережье.
        boolean water = present.contains(COAST) || present.contains(SEA) || present.contains(OCEAN);

        if (present.contains(TUNDRA)) {
            // В Civ3 тундра граничит только с лугами и побережьем, другого листа для неё нет.
            return Civ3TerrainSheet.XTGC;
        }
        int landTypes = (desert ? 1 : 0) + (plains ? 1 : 0) + (grass ? 1 : 0);
        if (landTypes == 3) {
            // Четыре разных типа в одной вершине лист не покрывает; равнина будет нарисована лугом.
            return water ? Civ3TerrainSheet.XDGC : Civ3TerrainSheet.XDGP;
        }
        if (landTypes == 2) {
            if (!desert) return Civ3TerrainSheet.XPGC;
            return grass ? Civ3TerrainSheet.XDGC : Civ3TerrainSheet.XDPC;
        }
        if (water) {
            return desert ? Civ3TerrainSheet.XDPC : Civ3TerrainSheet.XPGC;
        }
        if (grass) return Civ3TerrainSheet.XDGC;
        return plains ? Civ3TerrainSheet.XPGC : Civ3TerrainSheet.XDGP;
    }

    /** Цифра угла; тип, которого в листе нет, заменяется ближайшим по смыслу. */
    private static int slot(Civ3TerrainSheet sheet, Civ3BaseTerrain terrain) {
        int slot = sheet.slotOf(terrain);
        if (slot >= 0) {
            return slot;
        }
        if (terrain.isWater() && sheet.covers(COAST)) {
            return sheet.slotOf(COAST);
        }
        return sheet.covers(GRASSLAND) ? sheet.slotOf(GRASSLAND) : 1;
    }
}
