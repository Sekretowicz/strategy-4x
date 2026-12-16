package dev.game4x.core.mechanics;

import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.diplomacy.WarRules;
import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.VictoryParams;
import dev.game4x.core.data.VictoryParams.Mode;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

/**
 * Победа и выбывание по правилам Civ3 Conquests. Что включено — {@code GameRules.victory}
 * ({@link VictoryParams}); без режимов и предела ходов здесь ничего не происходит.
 *
 * <p>Победить можно господством (доля суши и населения мира), завоеванием (соперников не осталось),
 * культурой (одного города или всей державы), очками победы (набран предел), космическим кораблём (собраны все
 * части; полёта нет — как в Civ3, победа в конце хода, когда достроена последняя) и по времени (ходы
 * кончились: побеждает лучший по очкам победы, а без них — по счёту). Выбывает держава, у которой не
 * осталось ни города, ни поселенца после потери города, а в «коротких» режимах — потерявшая короля
 * (цареубийство), всех королей (массовое) или заданное число городов (выбывание). Выбывшая держава, как
 * в оригинале, стирается с карты: юниты и колонии пропадают, города сносятся.
 *
 * <p>Очки победы дают: ход, который свой юнит с защитой простоял на точке победы; побеждённый чужой
 * юнит; взятый город; изученная технология; построенное великое чудо. При коалиционной победе
 * ({@link VictoryParams#coalition}) показатели держав, навсегда связанных миром
 * ({@link DiplomacyRules#lock}), складываются, и победу получают все разом.
 *
 * <p>События, за которые положены очки, правила сообщают сюда сами ({@link #unitDefeated},
 * {@link #cityTaken}, {@link #techLearned}, {@link #wonderBuilt}) — последним действием, потому что
 * выбывание стирает юниты и города, и номера городов после него уже другие. Победителя ищет
 * {@link #endTurn}; найденный остаётся в мире ({@link World#winner}), и дальше партию никто не судит.
 */
public final class VictoryRules {

    /** Чем выиграна партия; в мире хранится номером ({@link World#winKind}). */
    public enum Win {
        NONE,
        DOMINATION,
        CONQUEST,
        CULTURE,
        POINTS,
        /** Вышло время: лучший по очкам победы или по счёту. */
        TIME,
        /** Космическая гонка: собран космический корабль ({@link BuildingRules#spaceshipDone}). */
        SPACE;

        private static final Win[] VALUES = values();
    }

    private VictoryRules() {
    }

    // ---- Чтение

    /** Победитель партии или {@link World#NONE}. При коалиционной победе с ним выиграли и его союзники. */
    public static int winner(World world) {
        return world.victory().winner();
    }

    /** Чем выиграна партия; {@link Win#NONE} — она ещё идёт. */
    public static Win win(World world) {
        return world.victory().winner() == World.NONE ? Win.NONE : Win.VALUES[world.victory().winKind()];
    }

    /** Выиграл ли игрок: он победитель или в одной коалиции с победителем. */
    public static boolean won(World world, int player) {
        return world.victory().winner() != World.NONE && allied(world, player, world.victory().winner());
    }

    /**
     * Делят ли игроки победу: это один игрок, либо победа коалиционная, а они союзники сценария
     * ({@link DiplomacyRules#scenarioAllies}).
     */
    public static boolean allied(World world, int player, int other) {
        return player == other || world.rules().victory().coalition()
                && DiplomacyRules.scenarioAllies(world, player, other);
    }

    /** Очки победы игрока вместе с союзниками по коалиции. */
    public static int points(World world, int player) {
        int points = 0;
        for (int other = 0; other < world.playerCount(); other++) {
            points += allied(world, player, other) ? world.victory().playerPoints(other) : 0;
        }
        return points;
    }

    /**
     * Счёт игрока вместе с союзниками по коалиции: среднее по прошедшим ходам от «клетки в границах
     * плюс два за счастливого жителя плюс один за довольного и за развлекателя». Множителя сложности
     * оригинала нет: сложности в игре пока нет.
     */
    public static int score(World world, int player) {
        long sum = 0;
        for (int other = 0; other < world.playerCount(); other++) {
            sum += allied(world, player, other) ? world.victory().playerScore(other) : 0;
        }
        return (int) (sum / Math.max(1, world.turn() - 1));
    }

    /** Сколько ходов осталось до предела; -1 — предела нет. */
    public static int turnsLeft(World world) {
        int limit = world.rules().victory().turnLimit();
        return limit <= 0 ? -1 : Math.max(0, limit - world.turn() + 1);
    }

    /** В партии ли ещё игрок: был в ней и не выбыл. */
    public static boolean inGame(World world, int player) {
        return world.victory().playerSeen(player) && !world.victory().playerDefeated(player);
    }

    // ---- События

    /**
     * Юнит погиб в бою или взят с беззащитной стопкой (в счёт войны — {@link WarRules#unitKilled}). Звать после того,
     * как юнит убран из мира.
     *
     * @param victor игрок, чей юнит победил
     * @param loser  владелец погибшего
     * @param type   тип погибшего: номер в {@link World#unitTypes()}
     */
    static void unitDefeated(World world, int victor, int loser, int type) {
        // Счёт войны ведётся и без победы по очкам: по нему ИИ судит о мире.
        WarRules.unitKilled(world, victor, loser, type);
        VictoryParams params = world.rules().victory();
        if (!params.enabled()) {
            return;
        }
        int barbarians = world.barbarianPlayer();
        if (params.has(Mode.VICTORY_POINTS) && victor != barbarians && loser != barbarians
                && !allied(world, victor, loser)) {
            UnitDef def = world.unitTypes().get(type);
            world.victory().addPlayerPoints(victor, params.unitPoints() * Math.max(0, def.cost()) / 10);
        }
        settle(world, loser);
    }

    /**
     * Город взят. Звать последним действием захвата: проигравший может выбыть, и тогда его города
     * сносятся, а номера остальных меняются.
     *
     * @param population сколько жителей было в городе, когда его взяли
     */
    static void cityTaken(World world, int from, int to, int population) {
        // Потерю считать и без победы: по ней держава без городов выбывает (destroyed).
        world.victory().countCityLost(from);
        VictoryParams params = world.rules().victory();
        if (!params.enabled()) {
            return;
        }
        if (params.has(Mode.VICTORY_POINTS) && !allied(world, from, to)) {
            world.victory().addPlayerPoints(to, params.cityPoints() * population);
        }
        settle(world, from);
    }

    /** Игрок сам изучил технологию. */
    static void techLearned(World world, int player, int tech) {
        VictoryParams params = world.rules().victory();
        if (params.has(Mode.VICTORY_POINTS)) {
            world.victory().addPlayerPoints(player, params.techPoints() * world.techs().get(tech).cost());
        }
    }

    /** Город достроил постройку: за великое чудо положены очки. */
    static void wonderBuilt(World world, int player, int building) {
        VictoryParams params = world.rules().victory();
        BuildingDef def = world.buildings().get(building);
        if (params.has(Mode.VICTORY_POINTS) && def.kind() == BuildingDef.Kind.WONDER) {
            world.victory().addPlayerPoints(player, params.wonderPoints() * def.cost() / 100);
        }
    }

    // ---- Выбывание

    /**
     * Проверяет, не выбыл ли игрок по режимам партии: потерял короля, всех королей или предельное
     * число городов. Выбывшего стирает с карты.
     *
     * @return выбыл ли игрок сейчас
     */
    static boolean settle(World world, int player) {
        VictoryParams params = world.rules().victory();
        if (player >= world.playerCount() || world.victory().playerDefeated(player)) {
            return false;
        }
        boolean out = params.has(Mode.REGICIDE) && world.victory().playerKingsLost(player) > 0
                || params.has(Mode.MASS_REGICIDE) && world.victory().playerKingsLost(player) > 0 && world.victory().playerKings(player) == 0
                || params.has(Mode.ELIMINATION) && params.citiesLost() > 0
                && world.victory().playerCitiesLost(player) >= params.citiesLost();
        if (out) {
            defeat(world, player);
        }
        return out;
    }

    /**
     * Игрок выбывает из партии: его юниты и колонии пропадают, города сносятся, войны с ним кончаются. Сделки с ним
     * оборвутся сами, когда за них станет нечем платить.
     */
    public static void defeat(World world, int player) {
        if (world.victory().playerDefeated(player)) {
            return;
        }
        world.victory().setPlayerDefeated(player);
        for (int unit = 0; unit < world.units().slots(); unit++) {
            // Груз корабля пропадает вместе с ним, поэтому каждый номер проверяется заново.
            if (world.units().exists(unit) && world.units().owner(unit) == player) {
                world.removeUnit(unit);
            }
        }
        for (int colony = world.colonies().count() - 1; colony >= 0; colony--) {
            if (world.colonies().owner(colony) == player) {
                WorkRules.dropColony(world, world.colonies().tile(colony));
            }
        }
        // С конца: место снесённого города занимает последний, уже просмотренный.
        for (int city = world.cities().count() - 1; city >= 0; city--) {
            if (world.cities().owner(city) == player) {
                CityTransfer.raze(world, city);
            }
        }
        // Война с выбывшим кончается: иначе его враги до конца партии числились бы воюющими
        // (DiplomacyRules.atWar), и ИИ не начинал бы новых войн и не вступал в союзы — добивший соседа терял
        // войну навсегда (standard3 v4: 232 державы из 800, медиана — 193 хода до конца партии).
        for (int other = 0; other < world.playerCount(); other++) {
            if (other != player && world.diplomacy().atWar(player, other)) {
                world.diplomacy().setWar(player, other, false);
            }
        }
    }

    // ---- Конец хода

    /**
     * Конец хода: очки за точки победы, выбывание, счёт за ход и поиск победителя. Звать после
     * {@link UnitRules#endTurn}: номер хода уже следующий. Уничтоженная держава ({@link #destroyed})
     * выбывает и в партии без победы ({@link VictoryParams#NONE}): это правило мира, а не режим.
     *
     * @return чем выиграна партия в этот ход; {@link Win#NONE} — никем, либо она выиграна раньше
     */
    public static Win endTurn(World world) {
        VictoryParams params = world.rules().victory();
        if (world.victory().winner() != World.NONE) {
            return Win.NONE;
        }
        int players = world.playerCount();
        if (params.has(Mode.VICTORY_POINTS)) {
            holdLocations(world, params);
        }
        for (int player = 0; player < players; player++) {
            if (inGame(world, player) && !settle(world, player) && destroyed(world, player)) {
                defeat(world, player);
            }
        }
        if (!params.enabled()) {
            return Win.NONE;
        }
        // Клетки и жители по игрокам: и на счёт, и на господство.
        WorldMap map = world.map();
        int tiles = map.grid().tileCount();
        int[] land = new int[players + 1];
        int[] territory = new int[players + 1];
        int worldLand = 0;
        for (int tile = 0; tile < tiles; tile++) {
            int owner = world.tileOwner(tile);
            boolean water = map.isWater(tile);
            worldLand += water ? 0 : 1;
            if (owner != World.NONE) {
                land[owner] += water ? 0 : 1;
                territory[owner] += map.terrainAt(tile).tags().contains(TerrainDef.TAG_OCEAN) ? 0 : 1;
            }
        }
        int[] population = new int[players + 1];
        int[] culture = new int[players + 1];
        int[] bestCity = new int[players + 1];
        int[] faces = new int[players + 1];
        int worldPopulation = 0;
        for (int city = 0; city < world.cities().count(); city++) {
            int owner = world.cities().owner(city);
            long mood = MoodRules.mood(world, city);
            population[owner] += world.cities().population(city);
            worldPopulation += world.cities().population(city);
            culture[owner] += world.cities().culture(city);
            bestCity[owner] = Math.max(bestCity[owner], world.cities().culture(city));
            faces[owner] += 2 * MoodRules.happy(mood) + MoodRules.content(mood) + MoodRules.entertainers(mood);
        }
        for (int player = 0; player < players; player++) {
            world.victory().addPlayerScore(player, territory[player] + faces[player]);
        }
        Win win = Win.NONE;
        int winner = World.NONE;
        if (params.has(Mode.CONQUEST)) {
            winner = lastStanding(world);
            win = winner == World.NONE ? Win.NONE : Win.CONQUEST;
        }
        for (int player = 0; win == Win.NONE && player < players; player++) {
            if (!inGame(world, player)) {
                continue;
            }
            if (params.has(Mode.SPACE_RACE) && BuildingRules.spaceshipDone(world, player)) {
                win = Win.SPACE;
            } else if (params.has(Mode.DOMINATION) && worldLand > 0 && worldPopulation > 0
                    && 100L * team(world, player, land) >= (long) params.dominationLandPercent() * worldLand
                    && 100L * team(world, player, population)
                    >= (long) params.dominationPopulationPercent() * worldPopulation) {
                win = Win.DOMINATION;
            } else if (params.has(Mode.CULTURE) && cultureWin(world, params, player, culture, bestCity)) {
                win = Win.CULTURE;
            } else if (params.has(Mode.VICTORY_POINTS) && params.pointLimit() > 0
                    && points(world, player) >= params.pointLimit()) {
                win = Win.POINTS;
            }
            winner = win == Win.NONE ? World.NONE : player;
        }
        if (win == Win.NONE && params.turnLimit() > 0 && world.turn() > params.turnLimit()) {
            // Время вышло: лучший по очкам победы, без них — по счёту; при равенстве — младший номер.
            long best = -1;
            for (int player = 0; player < players; player++) {
                long value = !inGame(world, player) ? -1
                        : params.has(Mode.VICTORY_POINTS) ? points(world, player) : score(world, player);
                if (value > best) {
                    best = value;
                    winner = player;
                }
            }
            win = winner == World.NONE ? Win.NONE : Win.TIME;
        }
        if (win != Win.NONE) {
            world.victory().setWinner(winner, win.ordinal());
        }
        return win;
    }

    /** Очки за точки победы: на клетке стоит юнит игрока с защитой. Варварам и выбывшим очков нет. */
    private static void holdLocations(World world, VictoryParams params) {
        for (int tile : world.victory().locations()) {
            int holder = holder(world, tile);
            if (holder != World.NONE) {
                world.victory().addPlayerPoints(holder, params.locationPoints());
            }
        }
    }

    /** Кто держит точку победы: владелец стоящего на клетке юнита с защитой; {@link World#NONE} — никто. */
    public static int holder(World world, int tile) {
        for (int unit = world.units().firstAt(tile); unit != World.NONE; unit = world.units().next(unit)) {
            int owner = world.units().owner(unit);
            if (world.units().def(unit).defense() > 0 && owner < world.playerCount()) {
                return owner;
            }
        }
        return World.NONE;
    }

    /**
     * Уничтожена ли держава: города у неё отбирали, и не осталось ни города, ни того, кто основал бы
     * новый. Игрок, который городов не терял (только начал или играет одними юнитами), жив, пока у
     * него есть хоть что-то.
     */
    private static boolean destroyed(World world, int player) {
        if (world.cityCountOf(player) > 0) {
            return false;
        }
        boolean units = false;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().owner(unit) == player) {
                if (world.units().def(unit).tags().contains(UnitRules.TAG_FOUNDS_CITY)) {
                    return false;
                }
                units = true;
            }
        }
        return !units || world.victory().playerCitiesLost(player) > 0;
    }

    /**
     * Победитель завоеванием: кто-то из бывших в партии выбыл, а все оставшиеся — одна коалиция.
     *
     * @return оставшийся игрок с младшим номером или {@link World#NONE}
     */
    private static int lastStanding(World world) {
        int first = World.NONE;
        boolean anyOut = false;
        for (int player = 0; player < world.playerCount(); player++) {
            if (!world.victory().playerSeen(player)) {
                continue;
            }
            if (world.victory().playerDefeated(player)) {
                anyOut = true;
            } else if (first == World.NONE) {
                first = player;
            } else if (!allied(world, first, player)) {
                return World.NONE;
            }
        }
        return anyOut ? first : World.NONE;
    }

    /**
     * Культурная победа: город игрока набрал предел одного города, либо культура коалиции набрала предел
     * державы и вдвое больше, чем у любого соперника.
     */
    private static boolean cultureWin(World world, VictoryParams params, int player, int[] culture, int[] bestCity) {
        if (params.cityCulture() > 0 && bestCity[player] >= params.cityCulture()) {
            return true;
        }
        int mine = team(world, player, culture);
        if (params.civCulture() <= 0 || mine < params.civCulture()) {
            return false;
        }
        for (int other = 0; other < world.playerCount(); other++) {
            if (!allied(world, player, other) && inGame(world, other) && 2L * team(world, other, culture) > mine) {
                return false;
            }
        }
        return true;
    }

    /** Сумма показателя по игроку и его союзникам по коалиции. */
    private static int team(World world, int player, int[] values) {
        int sum = 0;
        for (int other = 0; other < world.playerCount(); other++) {
            sum += allied(world, player, other) ? values[other] : 0;
        }
        return sum;
    }
}
