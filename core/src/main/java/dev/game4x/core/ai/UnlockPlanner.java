package dev.game4x.core.ai;

import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.GovernmentDef;
import dev.game4x.core.data.JobDef;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.mechanics.CityProduction;
import dev.game4x.core.mechanics.ResearchRules;
import dev.game4x.core.mechanics.UnitRules;
import dev.game4x.core.world.World;

import java.util.Arrays;

/**
 * Приоритеты науки по тому, что технология откроет игроку. Ценность технологии — сумма слагаемых
 * ({@link Term}): юниты, положенные его цивилизации (новая для него роль {@link UnitRole} или прирост
 * силы роли против лучшего, что у него уже есть), постройки (культура, довольные лица, эффекты, ещё не
 * построенное великое чудо), работы рабочих, формы правления, умения по меткам {@link TechDef#tags}, а
 * ещё технологии, которые она откроет следующими, и шаг к следующей эпохе. Сумма делится на срок
 * изучения с запасом терпения, как у производства ({@link ProductionPlanner}):
 * {@code приоритет = ценность / (ходы + терпение)}. Числа — {@link Weights}.
 *
 * <p>Глубже одного шага по дереву оценка не заглядывает: технология, которая сама ничего не даёт, ценна
 * только числом тех, что она откроет. Авиацию, разведчиков и орудия ИИ не использует — у них нет роли
 * в оценке, они идут только слагаемым {@link Term#UNIT}.
 */
public final class UnlockPlanner implements ResearchPlanner {

    /** За что технология получает очки. */
    public enum Term {
        /** Каждый новый для игрока тип юнита. */
        UNIT,
        /** Первый юнит роли, которой у игрока ещё нет. */
        NEW_ROLE,
        /** Прирост силы роли против лучшего доступного юнита. */
        BETTER,
        BUILDING,
        /** Великое чудо, которого ещё никто не построил. */
        WONDER,
        CULTURE,
        /** Довольные лица построек. */
        CALM,
        /** Эффекты построек: проценты, прибавки, «богатство». */
        EFFECT,
        /** Работы рабочих. */
        JOB,
        GOVERNMENT,
        /** Умения по меткам технологии. */
        ABILITY,
        /** Технологии, которые она откроет следующими. */
        OPENS,
        /** Обязательная: шаг к следующей эпохе. */
        ERA,
        /** Всякой открытой — чтобы выбор не был пустым. */
        BASE;

        static final int COUNT = values().length;
    }

    /**
     * Числа оценки науки. Очки слагаемых — в одной шкале.
     *
     * @param patience   терпение в ходах: ценность делится на {@code ходы + терпение}. Меньше — ИИ берёт
     *                   то, что быстрее, больше — то, что ценнее
     * @param unit       очки за каждый тип юнита, который технология даст игроку
     * @param newRole    очки за роль, которой у игрока ещё нет ни у одного юнита (первый корабль, транспорт)
     * @param better     очки за каждые сто процентов прироста силы роли (атаки нападающих, защиты защитников,
     *                   атаки боевых кораблей, вместимости транспортов) против лучшего доступного юнита
     * @param building   очки за каждую постройку
     * @param wonder     очки за великое чудо, которого ещё никто не построил
     * @param culture    очки за единицу культуры постройки в ход
     * @param calm       очки за каждое довольное лицо постройки
     * @param effect     очки за каждый эффект постройки ({@code BuildingDef.modifiers})
     * @param job        очки за каждую работу рабочих
     * @param government очки за каждую форму правления; ноль — пока ИИ форму правления не меняет
     * @param ability    очки за каждую метку технологии
     * @param opens      очки за каждую технологию, которая требует эту
     * @param era        очки обязательной технологии: без неё не перейти в следующую эпоху
     * @param base       очки всякой открытой технологии
     */
    public record Weights(int patience, int unit, int newRole, int better, int building, int wonder, int culture,
                          int calm, int effect, int job, int government, int ability, int opens, int era,
                          int base) {

        public static final Weights DEFAULT = new Weights(4, 20, 300, 200, 60, 120, 20, 60, 40, 150, 0, 80, 40,
                30, 10);
    }

    /** Кому планировщик показывает каждую оценённую технологию: для трассы решений. */
    public interface Trace {

        /**
         * @param terms слагаемые по номеру {@link Term}; массив общий, не хранить
         * @param score итог: сумма слагаемых, делённая на срок
         */
        void option(int tech, int turns, long[] terms, long score);
    }

    /** Во столько раз приоритет крупнее частного: чтобы деление на срок не съедало разницу. */
    private static final int SCORE_SCALE = 1000;

    /** Оценка с числами {@link Weights#DEFAULT}. */
    public static final UnlockPlanner DEFAULT = new UnlockPlanner(Weights.DEFAULT);

    /** Роли, которые ИИ использует, — у них есть мера силы ({@link #strength}). */
    private static final UnitRole[] ROLES = {UnitRole.OFFENSE, UnitRole.DEFENSE, UnitRole.NAVAL_POWER,
            UnitRole.NAVAL_TRANSPORT, UnitRole.SETTLE, UnitRole.TERRAFORM};

    private final Weights weights;

    public UnlockPlanner(Weights weights) {
        this.weights = weights;
    }

    @Override
    public long[] priorities(World world, int player) {
        return priorities(world, player, null);
    }

    /** @param trace кому показать каждую открытую технологию; {@code null} — никому */
    public long[] priorities(World world, int player, Trace trace) {
        int techs = world.techs().size();
        long[] result = new long[techs];
        int[] best = bestStrength(world, player);
        long[] terms = new long[Term.COUNT];
        for (int tech = 0; tech < techs; tech++) {
            if (!ResearchRules.canResearch(world, player, tech)) {
                continue;
            }
            Arrays.fill(terms, 0);
            value(world, player, tech, best, terms);
            long sum = 0;
            for (long term : terms) {
                sum += term;
            }
            int turns = ResearchRules.turnsLeft(world, player, tech);
            result[tech] = Math.max(0, sum) * SCORE_SCALE / (turns + weights.patience());
            if (trace != null) {
                trace.option(tech, turns, terms, result[tech]);
            }
        }
        return result;
    }

    /** Слагаемые ценности технологии. */
    private void value(World world, int player, int tech, int[] best, long[] terms) {
        TechDef def = world.techs().get(tech);
        for (int type = 0; type < world.unitTypes().size(); type++) {
            if (world.unitTypeTech(type) != tech || !CityProduction.availableTo(world, player, type)) {
                continue;
            }
            UnitDef unit = world.unitTypes().get(type);
            terms[Term.UNIT.ordinal()] += weights.unit();
            for (int role = 0; role < ROLES.length; role++) {
                int strength = strength(ROLES[role], unit);
                if (strength <= 0) {
                    continue;
                }
                if (best[role] <= 0) {
                    terms[Term.NEW_ROLE.ordinal()] += weights.newRole();
                } else if (strength > best[role]) {
                    terms[Term.BETTER.ordinal()] += (long) weights.better() * (strength - best[role]) / best[role];
                }
            }
        }
        for (int building = 0; building < world.buildings().size(); building++) {
            BuildingDef b = world.buildings().get(building);
            int obsolete = world.buildingObsoleteTech(building);
            if (world.buildingTech(building) != tech || !b.tags().contains(BuildingDef.TAG_BUILDABLE)
                    || obsolete != World.NONE && world.players().knows(player, obsolete)) {
                continue;
            }
            if (b.kind() == BuildingDef.Kind.WONDER) {
                if (world.wonderBuilder(building) != World.NONE) {
                    continue;
                }
                terms[Term.WONDER.ordinal()] += weights.wonder();
            }
            terms[Term.BUILDING.ordinal()] += weights.building();
            terms[Term.CULTURE.ordinal()] += (long) weights.culture() * b.culture();
            terms[Term.CALM.ordinal()] += (long) weights.calm() * b.happy();
            terms[Term.EFFECT.ordinal()] += (long) weights.effect() * b.modifiers().size();
        }
        for (JobDef job : world.rules().jobs()) {
            terms[Term.JOB.ordinal()] += def.id().equals(job.requiresTech()) ? weights.job() : 0;
        }
        for (GovernmentDef government : world.rules().governments()) {
            terms[Term.GOVERNMENT.ordinal()] += def.id().equals(government.requiresTech()) ? weights.government() : 0;
        }
        terms[Term.ABILITY.ordinal()] += (long) weights.ability() * def.tags().size();
        for (TechDef next : world.techs()) {
            terms[Term.OPENS.ordinal()] += next.requires().contains(def.id()) ? weights.opens() : 0;
        }
        terms[Term.ERA.ordinal()] += def.optional() ? 0 : weights.era();
        terms[Term.BASE.ordinal()] += weights.base();
    }

    /**
     * Сила лучшего юнита каждой роли из {@link #ROLES} среди известных игроку типов, которым не нужен ресурс
     * {@code without} ({@link World#NONE} — среди всех). Остальных ресурсов не спрашивает: юнит на двух ресурсах ценит
     * каждый из них, иначе покупать их по одному было бы незачем.
     */
    static int[] bestStrengthWithout(World world, int player, int without) {
        int[] best = new int[ROLES.length];
        for (int type = 0; type < world.unitTypes().size(); type++) {
            int tech = world.unitTypeTech(type);
            if (!CityProduction.availableTo(world, player, type) || tech != World.NONE && !world.players().knows(player, tech)) {
                continue;
            }
            boolean supplied = true;
            for (int resource : world.unitTypeResources(type)) {
                supplied &= resource != without;
            }
            for (int role = 0; supplied && role < ROLES.length; role++) {
                best[role] = Math.max(best[role], strength(ROLES[role], world.unitTypes().get(type)));
            }
        }
        return best;
    }

    /** Сила лучшего юнита каждой роли из {@link #ROLES}, который игрок может строить уже сейчас. */
    private static int[] bestStrength(World world, int player) {
        int[] best = new int[ROLES.length];
        for (int type = 0; type < world.unitTypes().size(); type++) {
            int tech = world.unitTypeTech(type);
            if (!CityProduction.availableTo(world, player, type) || tech != World.NONE && !world.players().knows(player, tech)) {
                continue;
            }
            for (int role = 0; role < ROLES.length; role++) {
                best[role] = Math.max(best[role], strength(ROLES[role], world.unitTypes().get(type)));
            }
        }
        return best;
    }

    /**
     * Сила юнита в роли: атака нападающего или боевого корабля, защита защитника, вместимость транспорта;
     * поселенцу и рабочему — единица. Ноль — роль не его или ИИ таких не использует (авиация).
     */
    private static int strength(UnitRole role, UnitDef def) {
        if (def.tags().contains(UnitDef.TAG_AIR) || !role.of(def)) {
            return 0;
        }
        boolean sea = def.tags().contains(UnitRules.TAG_SEA);
        return switch (role) {
            case OFFENSE -> sea ? 0 : def.attack();
            case DEFENSE -> sea ? 0 : def.defense();
            case NAVAL_POWER -> def.attack();
            case NAVAL_TRANSPORT -> def.capacity();
            case SETTLE, TERRAFORM -> 1;
            case EXPLORE, ARTILLERY -> 0;
        };
    }
}
