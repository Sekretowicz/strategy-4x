package dev.game4x.core.mapgen;

/**
 * Что должно получиться на карте. Размер и заворот задаёт сетка, а не эти параметры.
 * Одинаковые параметры и сетка дают одну и ту же карту на любой машине и при любом числе потоков.
 *
 * @param landPercent       доля суши от всех клеток, включая острова
 * @param continents        число крупных массивов суши — ровно столько и будет
 * @param minStraitTiles    сколько клеток воды самое меньшее разделяет разные массивы суши
 * @param islandsPercent    сколько островов относительно обычного для такой карты: 100 — обычно,
 *                          0 — нет. Обычное число растёт с размером карты и числом континентов;
 *                          в число континентов острова не входят
 * @param islandMaxTiles    наибольший размер острова; большинство островов намного меньше
 * @param waterBodiesPercent сколько на суше воды относительно обычного: 100 — обычно, 0 — ни озёр,
 *                          ни рек, ни внутренних морей. Число озёр и рек растёт пропорционально
 *                          (и с площадью суши), шанс внутреннего моря — быстрее, как квадрат.
 *                          Озеро — от 1 до {@link #LAKE_MAX_TILES} клеток, чаще маленькое; море
 *                          крупнее, его размер зависит от размера континента
 * @param hillsPercent      доля холмов от суши
 * @param mountainsPercent  доля гор от суши
 * @param wetness           от -100 (сухо) до 100 (влажно): сдвигает доли пустыни, равнины и луга,
 *                          а также леса, джунглей и болот. На число водоёмов не влияет
 * @param temperature       от -100 (холодно) до 100 (жарко): сдвигает доли тундры и джунглей
 * @param bonusResourcesPercent сколько бонусных ресурсов относительно обычного: 100 — обычно,
 *                          0 — нет. Число стратегических и роскоши от этого не зависит: оно
 *                          считается от числа игроков
 * @param players           сколько стартовых позиций выбрать; 0 — не выбирать (редкие ресурсы
 *                          тогда рассчитываются на число игроков по площади суши)
 * @param tundraOnlyBordersGrassland ограничение набора спрайтов Civ3: у тундры нет переходов
 *                          к пустыне и равнине. Пока рисуем его графикой — включено
 */
public record MapGenParams(
        long seed,
        int landPercent,
        int continents,
        int minStraitTiles,
        int islandsPercent,
        int islandMaxTiles,
        int waterBodiesPercent,
        int hillsPercent,
        int mountainsPercent,
        int wetness,
        int temperature,
        int bonusResourcesPercent,
        int players,
        boolean tundraOnlyBordersGrassland
) {
    public static final int LAKE_MAX_TILES = 12;

    public MapGenParams {
        requireRange("landPercent", landPercent, 5, 80);
        requireRange("continents", continents, 1, 64);
        requireRange("minStraitTiles", minStraitTiles, 2, 12);
        requireRange("islandMaxTiles", islandMaxTiles, 1, 60);
        requireRange("islandsPercent", islandsPercent, 0, 1000);
        requireRange("waterBodiesPercent", waterBodiesPercent, 0, 500);
        requireRange("hillsPercent", hillsPercent, 0, 60);
        requireRange("mountainsPercent", mountainsPercent, 0, 40);
        requireRange("wetness", wetness, -100, 100);
        requireRange("temperature", temperature, -100, 100);
        requireRange("bonusResourcesPercent", bonusResourcesPercent, 0, 500);
        requireRange("players", players, 0, 64);
    }

    private static void requireRange(String name, int value, int min, int max) {
        if (value < min || value > max) {
            throw new IllegalArgumentException(name + " must be in " + min + ".." + max + ", got " + value);
        }
    }

    public static Builder builder(long seed) {
        return new Builder(seed);
    }

    /** Умолчания — «обычная» карта: треть суши, три континента, несколько островов и озёр. */
    public static final class Builder {
        private final long seed;
        private int landPercent = 30;
        private int continents = 3;
        private int minStraitTiles = 2;
        private int islandsPercent = 100;
        private int islandMaxTiles = 24;
        private int waterBodiesPercent = 100;
        private int hillsPercent = 14;
        private int mountainsPercent = 6;
        private int wetness = 0;
        private int temperature = 0;
        private int bonusResourcesPercent = 100;
        private int players = 0;
        private boolean tundraOnlyBordersGrassland = true;

        private Builder(long seed) {
            this.seed = seed;
        }

        public Builder landPercent(int value) {
            landPercent = value;
            return this;
        }

        public Builder continents(int value) {
            continents = value;
            return this;
        }

        public Builder minStraitTiles(int value) {
            minStraitTiles = value;
            return this;
        }

        public Builder islandsPercent(int value) {
            islandsPercent = value;
            return this;
        }

        public Builder islandMaxTiles(int value) {
            islandMaxTiles = value;
            return this;
        }

        public Builder waterBodiesPercent(int value) {
            waterBodiesPercent = value;
            return this;
        }

        public Builder hillsPercent(int value) {
            hillsPercent = value;
            return this;
        }

        public Builder mountainsPercent(int value) {
            mountainsPercent = value;
            return this;
        }

        public Builder wetness(int value) {
            wetness = value;
            return this;
        }

        public Builder temperature(int value) {
            temperature = value;
            return this;
        }

        public Builder bonusResourcesPercent(int value) {
            bonusResourcesPercent = value;
            return this;
        }

        public Builder players(int value) {
            players = value;
            return this;
        }

        public Builder tundraOnlyBordersGrassland(boolean value) {
            tundraOnlyBordersGrassland = value;
            return this;
        }

        public MapGenParams build() {
            return new MapGenParams(seed, landPercent, continents, minStraitTiles, islandsPercent, islandMaxTiles,
                    waterBodiesPercent, hillsPercent, mountainsPercent, wetness, temperature,
                    bonusResourcesPercent, players, tundraOnlyBordersGrassland);
        }
    }
}
