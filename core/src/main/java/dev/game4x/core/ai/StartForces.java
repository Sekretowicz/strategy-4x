package dev.game4x.core.ai;

import dev.game4x.core.data.DifficultyDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.rules.TransportRules;
import dev.game4x.core.world.World;

import java.util.List;

/**
 * Лишние стартовые юниты ИИ за уровень сложности (запись DIFF: защитники, нападающие и добавки к «Start Unit 1/2»).
 * Защитник и нападающий — лучший из сухопутных типов своей роли, который игрок может строить с технологиями на
 * старте и без стратегических ресурсов; самый сильный по защите (атаке), при равенстве — дешевле, потом первый.
 */
public final class StartForces {

    private StartForces() {
    }

    /**
     * Добавляет игроку лишние юниты текущего уровня сложности на клетку {@code tile}. Ничего не делает, если уровней
     * нет или за игрока ходит человек.
     *
     * @param start1 тип «Start Unit 1» правил или {@link World#NONE}
     * @param start2 тип «Start Unit 2» правил или {@link World#NONE}
     * @return сколько юнитов добавлено
     */
    public static int add(World world, int player, int tile, int start1, int start2) {
        DifficultyDef level = world.difficultyDef();
        if (level == null || world.playerHuman(player)) {
            return 0;
        }
        int added = 0;
        added += copies(world, player, tile, best(world, player, true), level.aiDefenders());
        added += copies(world, player, tile, best(world, player, false), level.aiAttackers());
        added += copies(world, player, tile, start1, level.aiExtraStart1());
        added += copies(world, player, tile, start2, level.aiExtraStart2());
        return added;
    }

    private static int copies(World world, int player, int tile, int type, int count) {
        if (type == World.NONE || type < 0) {
            return 0;
        }
        for (int i = 0; i < count; i++) {
            world.addUnit(type, player, tile);
        }
        return count;
    }

    /** Лучший защитник ({@code defense}) или нападающий игрока; {@link World#NONE}, если такого типа нет. */
    static int best(World world, int player, boolean defense) {
        List<UnitDef> types = world.unitTypes();
        int best = World.NONE;
        for (int type = 0; type < types.size(); type++) {
            UnitDef def = types.get(type);
            if (!TransportRules.isLand(def) || !(defense ? UnitRole.DEFENSE : UnitRole.OFFENSE).of(def)
                    || (defense ? def.defense() : def.attack()) <= 0 || !CityRules.availableTo(world, player, type)
                    || world.unitTypeResources(type).length > 0) {
                continue;
            }
            int tech = world.unitTypeTech(type);
            if (tech != World.NONE && !world.knows(player, tech)) {
                continue;
            }
            if (best == World.NONE || better(def, types.get(best), defense)) {
                best = type;
            }
        }
        return best;
    }

    private static boolean better(UnitDef def, UnitDef than, boolean defense) {
        int a = defense ? def.defense() : def.attack();
        int b = defense ? than.defense() : than.attack();
        return a > b || a == b && def.cost() < than.cost();
    }
}
