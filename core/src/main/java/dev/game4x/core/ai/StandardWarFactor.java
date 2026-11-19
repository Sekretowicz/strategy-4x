package dev.game4x.core.ai;

import dev.game4x.core.diplomacy.AttitudeRules;
import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.diplomacy.WarRules;
import dev.game4x.core.world.World;

import java.util.List;

/**
 * Стандартные множители шанса новой войны ({@link WarFactor}) и два набора из них: нападение ({@link #ATTACK}) и
 * вступление в чужую войну союзом ({@link #ALLIANCE}). Порядок в наборе — порядок счёта: дешёвые ворота первыми, чтобы
 * при запрете дорогое (теснота, армии) не считалось. Числа — {@link WarDecision.Weights}; решения —
 * {@code docs/design/military-ai.md}, «Когда ИИ начинает войну».
 * <p>
 * Формулы гладкие: кроме ворот ({@link #AT_WAR}, {@link #CITIES}) каждый множитель плавно растёт или убывает со своей
 * величиной, без ступеней. Сделки и пакты войну не запрещают, а делают очень дорогой ({@link #BOUND},
 * {@link #PACTS}): ИИ обычно их не рвёт, но сильная вражда может перевесить (решение пользователя от 2026-11-03).
 * Сравнение с ИИ оригинала — {@code docs/REFERENCE_C3X_THREAD.md}, §3.2: там по ходу бросается цепочка «1 из N»;
 * здесь те же причины — множителями одного шанса.
 * <p>
 * Вражда к цели складывается из трёх множителей разной памяти: {@link #GRUDGE} — обида в отношении, тает после мира
 * за десятки ходов; {@link #HISTORY} — как воевалось (бил или был бит), остывает за {@code memoryTurns};
 * {@link #DAMAGE} и {@link #REVANCHE} — ущерб и удержанные города, не тают вовсе.
 */
public enum StandardWarFactor implements WarFactor {

    /** Уже воюющий новой войны не начинает и в чужую не вступает: вторую войну разом ИИ не ведёт. Ворота. */
    AT_WAR {
        @Override
        public double readiness(Situation s) {
            return DiplomacyRules.atWar(s.world(), s.player()) ? 0 : 1;
        }
    },

    /**
     * Мала держава — не нападает. Без городов — ни на кого. Городов не больше
     * {@link WarDecision.Weights#minCitiesPercent} оптимального числа (OCN, {@code GameRules.optimalCities}) — тоже:
     * молодой державе сначала расселяться (решение пользователя от 2026-11-03). Ворота не действуют, когда OCN не задан
     * (ноль) и когда игроку основывать города нечем (сценарии без поселенцев, «Napoleonic Europe»): там держава мала с
     * первого хода и больше не станет. Только в наборе нападения: вступить в чужую войну малой державе можно.
     */
    CITIES {
        @Override
        public double readiness(Situation s) {
            if (s.cities() == 0) {
                return 0;
            }
            int optimal = s.world().rules().optimalCities();
            boolean small = optimal > 0
                    && (long) s.cities() * 100 <= (long) optimal * s.weights().minCitiesPercent();
            return small && s.founds() ? 0 : 1;
        }
    },

    /**
     * Нрав: агрессивность цивилизации ({@code CivDef.aggression}, {@link AttitudeRules#aggression}). В оригинале ИИ
     * задумывает войну, только если выпало 1 из (12 − 2 × агрессивность) ({@code docs/REFERENCE_C3X_THREAD.md}, §3.2);
     * здесь — тот же шанс против средней цивилизации: {@code temperOdds / (temperOdds − temperStep × агрессивность)}.
     * Средняя — единица, самая агрессивная — полтора, самая миролюбивая — три четверти. Только в наборе нападения:
     * в оригинале это проверка замысла своей войны. Отношение к цели агрессивность портит отдельно — через
     * {@link #GRUDGE}.
     */
    TEMPER {
        @Override
        public double readiness(Situation s) {
            int odds = s.weights().temperOdds();
            return (double) odds / (odds - s.weights().temperStep() * AttitudeRules.aggression(s.world(), s.player()));
        }
    },

    /**
     * Свободная земля снижает шанс, но не запрещает войну: {@code 1 / (1 + landPercent/100 × места / города)}.
     * Места — по мерке поселенцев ({@link WarDecision#freeSites}). Мест нет — единица; мест столько же, сколько
     * городов, при {@code landPercent} 300 — четверть. Раньше при любом месте войны не было вовсе (решение от
     * 2026-10-25); бросок вместо запрета — решение пользователя от 2026-11-03. В союзе — так же: вместо прежнего
     * отказа при свободной земле вступающий просит больше платы.
     */
    LAND {
        @Override
        public double readiness(Situation s) {
            int sites = s.freeSites();
            return 1 / (1 + s.weights().landPercent() / 100.0 * sites / Math.max(1, s.cities()));
        }
    },

    /**
     * Теснота: городам нечего строить, кроме юнитов, и расти некуда ({@link WarDecision#hunger}), в степени
     * {@link WarDecision.Weights#hungerPower}. Тесноты нет — войны нет. Только в наборе нападения: это причина начать
     * войну самому, а не помочь союзнику.
     */
    HUNGER {
        @Override
        public double readiness(Situation s) {
            return StrictMath.pow(s.hunger() / 1000.0, s.weights().hungerPower());
        }
    },

    /**
     * Сделки с целью: каждая, не отслужившая срок ({@link DealRules#boundDeals}), умножает привлекательность на
     * {@link WarDecision.Weights#boundPercent}. Война их сорвёт, и сорвавшим будет игрок (обида цели и, в будущем,
     * других). Не запрет: при сильной вражде ИИ может мир и нарушить.
     */
    BOUND {
        @Override
        public double appeal(Situation s, int target) {
            int deals = DealRules.boundDeals(s.world(), s.player(), target);
            return deals == 0 ? 1 : StrictMath.pow(s.weights().boundPercent() / 100.0, deals);
        }
    },

    /**
     * Нападение на «друга друга». Объявив войну цели, игрок получит войну и с её партнёрами по пакту о взаимной защите
     * ({@link DiplomacyRules#defends}). Если кто-то из них — партнёр самого игрока по пакту или связан с ним сделкой в
     * её сроке, война рвёт свою же сделку и делает врагом своего защитника. За каждого такого — как за сорванные
     * сделки ({@link WarDecision.Weights#boundPercent} за каждую, не меньше одной). Пакты партнёров дальше по цепочке
     * войну не тянут (правило {@code declareWar} — на один шаг), поэтому и здесь смотрим на один шаг.
     */
    PACTS {
        @Override
        public double appeal(Situation s, int target) {
            World world = s.world();
            int player = s.player();
            double factor = 1;
            for (int partner = 0; partner < world.playerCount(); partner++) {
                if (!DiplomacyRules.defends(world, partner, player, target)) {
                    continue;
                }
                int deals = DealRules.boundDeals(world, player, partner);
                if (deals > 0 || DealRules.find(world, player, partner, DealRules.Kind.MPP, DealRules.NO_ARG)
                        != World.NONE) {
                    factor *= StrictMath.pow(s.weights().boundPercent() / 100.0, Math.max(1, deals));
                }
            }
            return factor;
        }
    },

    /**
     * Силы: своя армия против армии цели вместе с теми, кто вступится за неё по пакту ({@link WarDecision#odds}), в
     * степени {@link WarDecision.Weights#oddsPower}. На сильного ИИ не бросается, на слабого — охотнее.
     */
    ODDS {
        @Override
        public double appeal(Situation s, int target) {
            return StrictMath.pow(WarDecision.odds(s, target, false) / 100.0, s.weights().oddsPower());
        }
    },

    /**
     * Силы для союза: то же, что {@link #ODDS}, но к своей сухопутной силе прибавлены все, кто уже воюет с целью, —
     * вступающий поведёт войну не один. Степень своя, {@link WarDecision.Weights#allianceOddsPower}, ниже, чем у
     * нападения: иначе перевес коалиции над слабой целью перевешивал баланс сил ({@link #DOMINANCE}), и к войне со
     * слабым сбегались все (плейтест {@code rivals4}, 10 seed: трое на одного в шести войнах из восьми).
     */
    ALLIED_ODDS {
        @Override
        public double appeal(Situation s, int target) {
            return StrictMath.pow(WarDecision.odds(s, target, true) / 100.0, s.weights().allianceOddsPower());
        }
    },

    /**
     * Обида в отношении: каждое очко плохого отношения к цели прибавляет {@link WarDecision.Weights#grudgePercent} к
     * шансу. Тает вместе с обидой ({@code AttitudeRules}): свежая война злит сильнее старой.
     */
    GRUDGE {
        @Override
        public double appeal(Situation s, int target) {
            int grudge = Math.max(0, -AttitudeRules.attitude(s.world(), s.player(), target));
            return 1 + grudge * s.weights().grudgePercent() / 100.0;
        }
    },

    /** Цель, у которой нет города на материке игрока, — долей {@link WarDecision.Weights#overseasPercent}. */
    OVERSEAS {
        @Override
        public double appeal(Situation s, int target) {
            return WarDecision.neighbours(s.world(), s.player(), target) ? 1 : s.weights().overseasPercent() / 100.0;
        }
    },

    /**
     * Реванш: цель держит города, отнятые у игрока силой (за любую войну, {@link WarRules#citiesTakenHeld}).
     * {@code 1 + revanchePercent/100 × отнятые / свои города}. Пока город у цели, реванш не остывает.
     */
    REVANCHE {
        @Override
        public double appeal(Situation s, int target) {
            int held = WarRules.citiesTakenHeld(s.world(), target, s.player());
            return 1 + s.weights().revanchePercent() / 100.0 * held / Math.max(1, s.cities());
        }
    },

    /**
     * Память прошлых войн: кого бил — тот лёгкая добыча, от кого терпел — того опасаются. Опыт
     * {@code (взял − потерял) / (взял + потерял + 1)} — от −1 до +1 по городам, взятым друг у друга за все войны
     * ({@link WarRules#capturesEver}); множитель {@code 1 + опыт × preyPercent/100 × e^(−ходы с мира / memoryTurns)}.
     * Войн не было или городов никто не брал — единица. Отношение сил ({@link #ODDS}) это не заменяет: оно о нынешних
     * армиях, а это — о том, как воевалось. Страх остывает, а вражда за ущерб ({@link #DAMAGE}) — нет: со временем
     * битый всё охотнее мстит.
     */
    HISTORY {
        @Override
        public double appeal(Situation s, int target) {
            World world = s.world();
            int taken = WarRules.capturesEver(world, s.player(), target);
            int lost = WarRules.capturesEver(world, target, s.player());
            if (taken + lost == 0) {
                return 1;
            }
            double experience = (double) (taken - lost) / (taken + lost + 1);
            int since = Math.max(0, world.turn() - WarRules.peaceTurn(world, s.player(), target));
            double memory = StrictMath.exp(-(double) since / Math.max(1, s.weights().memoryTurns()));
            return Math.max(0, 1 + experience * s.weights().preyPercent() / 100.0 * memory);
        }
    },

    /**
     * Постоянная вражда за ущерб: что цель причинила игроку за все войны — отнятые города, разрушенные (весом
     * {@link WarDecision.Weights#razedPercent}) и убитые сухопутные юниты ({@link WarDecision.Weights#unitsPerCity}
     * за город). Ущерб — в городах, относительно нынешних своих: {@code 1 + damagePercent/100 × ущерб / свои города}.
     * Не тает и на отношение не влияет (решение пользователя от 2026-11-03: обида, проходящая за 20 ходов, — не тот
     * механизм). Так жертвы сильного копят вражду и охотно объединяются против него.
     */
    DAMAGE {
        @Override
        public double appeal(Situation s, int target) {
            World world = s.world();
            int player = s.player();
            WarDecision.Weights weights = s.weights();
            double damage = WarRules.capturesEver(world, target, player)
                    + WarRules.razedEver(world, target, player) * weights.razedPercent() / 100.0
                    + (double) WarRules.killsEver(world, target, player) / Math.max(1, weights.unitsPerCity());
            return 1 + weights.damagePercent() / 100.0 * damage / Math.max(1, s.cities());
        }
    },

    /**
     * Союз против того, с кем ни разу не воевал ({@link WarRules#warsEver} — ноль), — долей
     * {@link WarDecision.Weights#strangerPercent}: чужая ссора, и вступать в неё дороже. Только в наборе союза: для
     * нападения на соседа «не воевали» — не довод.
     */
    STRANGER {
        @Override
        public double appeal(Situation s, int target) {
            return WarRules.warsEver(s.world(), s.player(), target) > 0 ? 1 : s.weights().strangerPercent() / 100.0;
        }
    },

    /**
     * Соратники: пара когда-то подписывала союз против кого-то ({@link WarRules#alliancesEver}) — войну друг с другом
     * начинает и союзом против друг друга вступает неохотнее: {@code 1 / (1 + comradePercent/100 × союзы)}. Не тает
     * (решение пользователя от 2026-11-03: бывшие союзники помнят это). В обоих наборах.
     */
    COMRADES {
        @Override
        public double appeal(Situation s, int target) {
            int alliances = WarRules.alliancesEver(s.world(), s.player(), target);
            return 1 / (1 + s.weights().comradePercent() / 100.0 * alliances);
        }
    },

    /**
     * Мирные договоры: пара подписывала мир ({@link WarRules#peacesEver}) — новую войну друг с другом начинает
     * неохотнее: {@code 1 / (1 + peacePercent/100 × договоры)}. Пока договор в сроке, войну сдерживает {@link #BOUND};
     * этот множитель — память после срока, не тает (решение пользователя от 2026-11-03: раньше война возобновлялась
     * ровно через 20 ходов после мира, плейтест {@code rivals4}). Реванш и ущерб ({@link #REVANCHE}, {@link #DAMAGE})
     * его перевешивают. В обоих наборах.
     */
    TREATIES {
        @Override
        public double appeal(Situation s, int target) {
            int peaces = WarRules.peacesEver(s.world(), s.player(), target);
            return 1 / (1 + s.weights().peacePercent() / 100.0 * peaces);
        }
    },

    /**
     * Торговые партнёры: пара подписывала обмены ({@link WarRules#tradesEver}) — воевать друг с другом неохотнее:
     * {@code 1 / (1 + tradePercent/100 × log₂(1 + обмены))}. Первый обмен весит больше следующих: торговля сближает, но
     * десятый обмен — не вдесятеро. Не тает (решение пользователя от 2026-11-03). В обоих наборах.
     */
    PARTNERS {
        @Override
        public double appeal(Situation s, int target) {
            int trades = WarRules.tradesEver(s.world(), s.player(), target);
            return 1 / (1 + s.weights().tradePercent() / 100.0 * StrictMath.log(1 + trades) / StrictMath.log(2));
        }
    },

    /**
     * Баланс сил: доля цели в общей сухопутной силе живых держав против равной доли ({@code 1 / держав}), в степени
     * {@link WarDecision.Weights#dominancePercent}/100. При степени два цель вдвое сильнее средней — вчетверо охотнее,
     * вдвое слабее — вчетверо неохотнее: чем могущественнее держава, тем охотнее против неё объединяются, а к войне со
     * слабым не сбегаются (решение пользователя от 2026-11-03). Армий нет ни у кого — единица. Только в наборе союза:
     * нападать в одиночку на сильного этот множитель не зовёт.
     */
    DOMINANCE {
        @Override
        public double appeal(Situation s, int target) {
            World world = s.world();
            MilitaryPower power = s.power();
            long total = 0;
            int powers = 0;
            for (int player = 0; player < world.playerCount(); player++) {
                if (world.playerAlive(player)) {
                    total += power.strength(player);
                    powers++;
                }
            }
            if (total <= 0 || powers == 0) {
                return 1;
            }
            double share = (double) power.strength(target) * powers / total;
            return StrictMath.pow(share, s.weights().dominancePercent() / 100.0);
        }
    };

    /** Набор нападения ({@link WarDecision#rival}) в порядке счёта. */
    public static final List<WarFactor> ATTACK = List.of(AT_WAR, CITIES, TEMPER, LAND, HUNGER, BOUND, PACTS, ODDS, GRUDGE,
            OVERSEAS, REVANCHE, HISTORY, DAMAGE, COMRADES, TREATIES, PARTNERS);

    /**
     * Набор вступления в чужую войну союзом ({@link WarDecision#willingness}): без ворот по числу городов и без тесноты —
     * это причины начать войну самому; силы — вместе с теми, кто уже воюет с целью; сверх нападения — чужая ссора
     * ({@link #STRANGER}) и баланс сил ({@link #DOMINANCE}).
     */
    public static final List<WarFactor> ALLIANCE = List.of(AT_WAR, LAND, BOUND, PACTS, ALLIED_ODDS, GRUDGE, OVERSEAS,
            REVANCHE, HISTORY, DAMAGE, COMRADES, TREATIES, PARTNERS, STRANGER, DOMINANCE);
}
