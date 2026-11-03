package dev.game4x.core.ai;

import dev.game4x.core.world.World;

/**
 * Один множитель шанса новой войны ({@link WarDecision}). Шанс за ход начать войну с целью:
 * <pre>
 *   chancePerMillion × Π готовность(игрок) × Π привлекательность(игрок, цель)
 * </pre>
 * — произведение по всем множителям набора. Готовность — воевать ли игроку вообще (земля, теснота, ворота по числу
 * городов); привлекательность — чем хороша эта цель (силы, обида, история войн, пакты). Ноль — запрет: нулевая
 * готовность снимает войну со всеми, нулевая привлекательность — с этой целью.
 * <p>
 * Множитель знает только свою причину; числа берёт из {@link WarDecision.Weights} через {@link Situation}. Набор —
 * обычный список ({@link StandardWarFactor#ATTACK}): новую причину войны добавляют новым множителем, а не правкой
 * формулы, старую выключают, убрав из списка. Наборов два: нападение ({@link StandardWarFactor#ATTACK}) и вступление
 * в чужую войну союзом ({@link StandardWarFactor#ALLIANCE}); множитель, общий для обоих, пишется один раз. Всё, что множителю нужно и дорого считать (армии, теснота, места под
 * город), лежит в {@link Situation} и считается один раз на ход игрока, по первому вопросу.
 * <p>
 * Множитель — чистая функция мира: без своего состояния и без случайности (кубик бросает {@link WarDecision}).
 */
public interface WarFactor {

    /** Имя для трассы ({@link WarDecision#explain}). */
    String name();

    /** Множитель готовности игрока воевать, не меньше нуля; ноль — войны нет ни с кем. По умолчанию — нейтрален. */
    default double readiness(Situation situation) {
        return 1;
    }

    /** Множитель привлекательности цели, не меньше нуля; ноль — на неё не нападают. По умолчанию — нейтрален. */
    default double appeal(Situation situation, int target) {
        return 1;
    }

    /**
     * Всё, что множители знают об игроке в этот ход: мир, игрок, числа и выведенные величины. Дорогие величины
     * считаются при первом вопросе и запоминаются: если ворота закрыли войну раньше, теснота и армии не считаются
     * вовсе. Живёт один вызов {@link WarDecision}; мир за это время не меняется.
     */
    final class Situation {

        private final World world;
        private final int player;
        private final WarDecision.Weights weights;
        private final int cities;
        private MilitaryPower power;
        private int hunger = -1;
        private int founds = -1;
        private int freeSites = -1;

        public Situation(World world, int player, WarDecision.Weights weights) {
            this(world, player, weights, null);
        }

        /** @param power уже посчитанные армии всех игроков без поправок; {@code null} — посчитать при первом вопросе */
        public Situation(World world, int player, WarDecision.Weights weights, MilitaryPower power) {
            this.world = world;
            this.player = player;
            this.weights = weights;
            this.cities = world.cityCountOf(player);
            this.power = power;
        }

        public World world() {
            return world;
        }

        public int player() {
            return player;
        }

        public WarDecision.Weights weights() {
            return weights;
        }

        /** Городов у игрока. */
        public int cities() {
            return cities;
        }

        /** Армии всех игроков без поправок на расстояние и войну: сравниваются голые силы. */
        public MilitaryPower power() {
            if (power == null) {
                power = new MilitaryPower(world, 100, 100);
            }
            return power;
        }

        /** Теснота игрока в тысячных ({@link WarDecision#hunger}). */
        public int hunger() {
            if (hunger < 0) {
                hunger = WarDecision.hunger(world, player);
            }
            return hunger;
        }

        /** Может ли игрок основывать города ({@link WarDecision#founds}). */
        public boolean founds() {
            if (founds < 0) {
                founds = WarDecision.founds(world, player) ? 1 : 0;
            }
            return founds == 1;
        }

        /**
         * Сколько мест под город у игрока ещё есть ({@link WarDecision#freeSites}), но не больше
         * {@link WarDecision.Weights#landSitesPerCity} на город: дальше множитель земли почти не меняется, а
         * счёт дорог. Кому основывать нечем — ноль.
         */
        public int freeSites() {
            if (freeSites < 0) {
                int limit = (int) Math.min(Integer.MAX_VALUE,
                        (long) Math.max(1, cities) * Math.max(1, weights.landSitesPerCity()));
                freeSites = founds() ? WarDecision.freeSites(world, player, limit) : 0;
            }
            return freeSites;
        }
    }
}
