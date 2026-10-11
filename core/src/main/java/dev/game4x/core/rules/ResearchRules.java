package dev.game4x.core.rules;

import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.world.World;

/**
 * Наука по правилам Civ3: часть торговли городов идёт в колбы, колбы копятся на выбранную
 * технологию; остальная торговля — в казну. Технология открыта для изучения, когда известны все,
 * что она требует, и все обязательные технологии прошлых эпох.
 *
 * <p>Как в оригинале: технология изучается не быстрее {@code minResearchTurns} и не дольше
 * {@code maxResearchTurns} ходов; лишние колбы пропадают; смена технологии обнуляет накопленное.
 * Скидки за то, что технологию уже знают соседи, пока нет.
 */
public final class ResearchRules {

    private ResearchRules() {
    }

    /** Может ли игрок сейчас изучать технологию. */
    public static boolean canResearch(World world, int player, int tech) {
        if (tech < 0 || tech >= world.techs().size() || world.knows(player, tech)) {
            return false;
        }
        TechDef def = world.techs().get(tech);
        for (String required : def.requires()) {
            int index = world.techIndex(required);
            if (index != World.NONE && !world.knows(player, index)) {
                return false;
            }
        }
        for (int other = 0; other < world.techs().size(); other++) {
            TechDef earlier = world.techs().get(other);
            if (earlier.era() < def.era() && !earlier.optional() && !world.knows(player, other)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Эпоха игрока: первая, в которой ему ещё осталось изучить что-то обязательное. Когда изучено
     * всё, — последняя из эпох. По эпохе игрока выглядят его города и жители.
     */
    public static int era(World world, int player) {
        int last = 0;
        int era = Integer.MAX_VALUE;
        for (int tech = 0; tech < world.techs().size(); tech++) {
            TechDef def = world.techs().get(tech);
            last = Math.max(last, def.era());
            if (!def.optional() && !world.knows(player, tech)) {
                era = Math.min(era, def.era());
            }
        }
        return Math.min(era, last);
    }

    /** Сколько колб стоит технология. */
    public static int cost(World world, int tech) {
        return Math.max(1, world.techs().get(tech).cost() * world.rules().techRate() / 10);
    }

    /** Сколько колб за ход дают города игрока. */
    public static int science(World world, int player) {
        int sum = 0;
        for (int city = 0; city < world.cityCount(); city++) {
            sum += world.cityOwner(city) == player ? CityRules.cityScience(world, city) : 0;
        }
        return sum;
    }

    /** Сколько золота за ход казна игрока получает: налоги его городов за вычетом содержания построек. */
    public static int income(World world, int player) {
        int sum = 0;
        for (int city = 0; city < world.cityCount(); city++) {
            sum += world.cityOwner(city) == player ? CityRules.cityTaxes(world, city) : 0;
        }
        return sum - maintenance(world, player);
    }

    /** Сколько золота за ход игрок платит за содержание построек во всех своих городах. */
    public static int maintenance(World world, int player) {
        int sum = 0;
        for (int city = 0; city < world.cityCount(); city++) {
            sum += world.cityOwner(city) == player ? BuildingRules.maintenance(world, city) : 0;
        }
        return sum;
    }

    /**
     * Через сколько ходов игрок изучил бы технологию при нынешней науке: если это та, что он уже
     * изучает, — с учётом накопленного, иначе с нуля.
     */
    public static int turnsLeft(World world, int player, int tech) {
        GameRules rules = world.rules();
        boolean current = world.playerResearch(player) == tech;
        int beakers = current ? world.playerBeakers(player) : 0;
        int spent = current ? world.playerResearchTurns(player) : 0;
        int science = science(world, player);
        int byScience = science <= 0 ? Integer.MAX_VALUE : (Math.max(0, cost(world, tech) - beakers) + science - 1) / science;
        int turns = Math.min(Math.max(byScience, rules.minResearchTurns() - spent), rules.maxResearchTurns() - spent);
        return Math.max(1, turns);
    }

    /**
     * Игрок берётся за технологию. Если он бросает другую, начатую, накопленные колбы пропадают.
     *
     * @return {@code false}, если изучать её сейчас нельзя; тогда ничего не меняется
     */
    public static boolean setResearch(World world, int player, int tech) {
        if (!canResearch(world, player, tech)) {
            return false;
        }
        if (world.playerResearch(player) != tech) {
            world.setPlayerResearch(player, tech);
            world.setPlayerBeakers(player, 0);
            world.setPlayerResearchTurns(player, 0);
        }
        return true;
    }

    /** Шаг долей торговли в процентах: наука и развлечения выставляются кратно ему. */
    public static final int RATE_STEP = 5;

    /** Доля, уложенная в 0..100 и округлённая до {@link #RATE_STEP}. */
    private static int rate(int percent) {
        return Math.max(0, Math.min(100, (percent + RATE_STEP / 2) / RATE_STEP * RATE_STEP));
    }

    /**
     * Игрок меняет долю торговли, идущую в науку. Наука и развлечения вместе не больше всей
     * торговли: если новая доля не помещается, уступают развлечения.
     */
    public static void setScienceRate(World world, int player, int percent) {
        int science = rate(percent);
        world.setPlayerScienceRate(player, science);
        world.setPlayerLuxuryRate(player, Math.min(world.playerLuxuryRate(player), 100 - science));
    }

    /** Игрок меняет долю торговли, идущую на развлечения; если новая доля не помещается, уступает наука. */
    public static void setLuxuryRate(World world, int player, int percent) {
        int luxury = rate(percent);
        world.setPlayerLuxuryRate(player, luxury);
        world.setPlayerScienceRate(player, Math.min(world.playerScienceRate(player), 100 - luxury));
    }

    /**
     * Что изучать, пока игрок не выбрал сам: самую дешёвую из открытых.
     *
     * @return номер технологии или {@link World#NONE}, если изучать нечего
     */
    public static int defaultResearch(World world, int player) {
        int best = World.NONE;
        for (int tech = 0; tech < world.techs().size(); tech++) {
            if (canResearch(world, player, tech)
                    && (best == World.NONE || world.techs().get(tech).cost() < world.techs().get(best).cost())) {
                best = tech;
            }
        }
        return best;
    }

    /**
     * Конец хода игрока: налоги за вычетом содержания построек идут в казну, колбы — на технологию; готовая технология становится
     * известной. Кто ничего не выбрал, начинает изучать {@link #defaultResearch}.
     *
     * @return номер технологии, изученной в этот ход, или {@link World#NONE}
     */
    public static int endTurn(World world, int player) {
        // В долг казна не уходит: продажи построек за неуплату, как в Civ3, пока нет.
        world.setPlayerGold(player, Math.max(0, world.playerGold(player) + income(world, player)));
        if (world.playerResearch(player) == World.NONE) {
            world.setPlayerResearch(player, defaultResearch(world, player));
            world.setPlayerBeakers(player, 0);
            world.setPlayerResearchTurns(player, 0);
        }
        int tech = world.playerResearch(player);
        if (tech == World.NONE) {
            return World.NONE;
        }
        GameRules rules = world.rules();
        int beakers = world.playerBeakers(player) + science(world, player);
        int turns = world.playerResearchTurns(player) + 1;
        if (beakers >= cost(world, tech) && turns >= rules.minResearchTurns() || turns >= rules.maxResearchTurns()) {
            world.learn(player, tech);
            VictoryRules.techLearned(world, player, tech);
            world.setPlayerResearch(player, World.NONE);
            world.setPlayerBeakers(player, 0);
            world.setPlayerResearchTurns(player, 0);
            return tech;
        }
        world.setPlayerBeakers(player, beakers);
        world.setPlayerResearchTurns(player, turns);
        return World.NONE;
    }
}
