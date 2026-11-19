package dev.game4x.corruption;

/**
 * Числа одного уровня коррупции («Rampant», «Nuisance»…): из них считается доля потерь города. Все доли — в
 * десятитысячных (basis points, 10000 = 100 %), поправки — в тысячных; целые числа, как в оригинале (форум C3X:
 * коррупция считается в целых), без плавающей точки — результат одинаков на любой машине.
 *
 * @param name              имя уровня (id в {@code data/corruption/presets.json})
 * @param baseBp            постоянная часть, одинаковая для всех городов (у «коммунальных» вместо расстояния)
 * @param distanceBp        потеря у города на максимальном расстоянии до дворца
 * @param sizeBp            предел платы за размер державы: плата растёт плавно и стремится к нему
 * @param armyBp            предел платы за армию (действует всегда, при любой форме правления; ноль только у набора none)
 * @param capBp             потолок потерь города, до вычета построек (в оригинале 90 %)
 * @param offNetworkPercent во сколько процентов растёт расстояние у города вне торговой сети (в оригинале 125)
 * @param noptGrPm          прибавка к оптимальному числу городов от этого уровня, в тысячных (Gr оригинала)
 * @param noptGpPm          прибавка к оптимальному числу городов за каждый дворец-чудо державы, в тысячных (Gp)
 * @param armyPerOptCity    сколько юнитов сверх бесплатных приходится на один оптимальный город, чтобы плата за армию
 *                         достигла половины предела (щиты и цена юнитов не в счёте — считается их число)
 * @param armyFreePerCity   сколько юнитов на каждый город державы не крадёт (гарнизон)
 * @param celebrationDistancePercent  до какого процента падает плата за расстояние у празднующего города — только для waste
 *                         (потерянных щитов), не для коррупции (в Civ3 — 50)
 * @param celebrationNoptPm прибавка к оптимальному числу городов у празднующего города, в тысячных от OCN — тоже только
 *                         для waste (в Civ3 — OCN/4, то есть 250)
 */
public record Weights(String name, int baseBp, int distanceBp, int sizeBp, int armyBp, int capBp,
                      int offNetworkPercent, int noptGrPm, int noptGpPm, int armyPerOptCity,
                      int armyFreePerCity, int celebrationDistancePercent, int celebrationNoptPm) {

    /** Коррупции нет. */
    public static final Weights NONE = new Weights("none", 0, 0, 0, 0, 0, 100, 0, 0, 1, 0, 100, 0);

    public Weights {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Corruption weights need a name");
        }
        if (baseBp < 0 || distanceBp < 0 || sizeBp < 0 || armyBp < 0 || capBp < 0 || capBp > 10000
                || offNetworkPercent < 100 || noptGrPm < 0 || noptGpPm < 0 || armyPerOptCity <= 0 || armyFreePerCity < 0
                || celebrationDistancePercent < 0 || celebrationDistancePercent > 100 || celebrationNoptPm < 0) {
            throw new IllegalArgumentException("Bad corruption weights '" + name + "'");
        }
    }
}
