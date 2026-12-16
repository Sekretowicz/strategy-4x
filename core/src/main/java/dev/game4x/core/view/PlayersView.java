package dev.game4x.core.view;

import dev.game4x.core.data.GovernmentDef;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.mechanics.CityProduction;
import dev.game4x.core.mechanics.ResearchRules;
import dev.game4x.core.util.Bits;
import dev.game4x.core.world.World;

import java.util.List;

/**
 * Игроки в снимке: имя, казна, наука и технологии, правительство, колонии, содержание построек, какие юниты игроку
 * доступны. Копия на момент снимка ({@link MapSnapshot#players()}); у снимка одной карты пустая.
 */
public final class PlayersView {
    private static final int NONE = World.NONE;
    private final int playerCount;
    private final List<UnitDef> unitTypes;
    private final List<TechDef> techs;
    private final String[] playerName;
    private final String[] playerLeader;
    /** По шесть чисел на игрока: казна, доход, наука за ход, доля науки, изучаемая технология, ходов до неё. */
    private final int[] playerState;
    /** По два бита на пару (игрок, технология): известна; можно изучать. */
    private final long[] playerTechs;
    /** Ходов до технологии, начни игрок изучать её сейчас: по числу на пару (игрок, технология). */
    private final short[] techTurns;
    /** Место технологии в очереди исследований игрока, с единицы; 0 — не в очереди. */
    private final short[] techQueue;
    private final int[] techCosts;
    private final int[] playerBeakers;
    private final byte[] playerEra;
    /** По два числа на игрока: доля развлечений и сколько торговли на них уходит за ход. */
    private final int[] playerLuxury;
    private final List<GovernmentDef> governments;
    /** По два числа на игрока: форма правления (номер в {@link #governments()} или {@link #NONE}) и ходы анархии. */
    private final byte[] playerGovernment;
    /** По два числа на колонию: клетка и владелец. */
    private final int[] colonies;
    private final long[] playerUnitTypes;
    private final int[] playerMaintenance;

    private PlayersView(World world, int playerCount, List<UnitDef> unitTypes) {
        this.playerCount = playerCount;
        this.unitTypes = unitTypes;
        this.techs = world == null ? List.of() : world.techs();
        this.playerName = new String[playerCount];
        this.playerLeader = new String[playerCount];
        this.playerState = new int[playerCount * 6];
        this.playerTechs = Bits.create(Math.max(1, playerCount * techs.size() * 2));
        this.techTurns = new short[playerCount * techs.size()];
        this.techQueue = new short[playerCount * techs.size()];
        this.techCosts = new int[techs.size()];
        this.playerBeakers = new int[playerCount];
        this.playerEra = new byte[playerCount];
        this.playerLuxury = new int[playerCount * 2];
        for (int tech = 0; tech < techs.size(); tech++) {
            techCosts[tech] = ResearchRules.cost(world, tech);
        }
        for (int player = 0; player < playerCount; player++) {
            playerName[player] = world.players().playerCiv(player) == null ? "Player " + (player + 1)
                    : world.players().playerCiv(player).name();
            playerLeader[player] = world.players().playerCiv(player) == null ? "" : world.players().playerCiv(player).leader();
            int research = world.players().playerResearch(player);
            playerBeakers[player] = world.players().playerBeakers(player);
            playerEra[player] = (byte) ResearchRules.era(world, player);
            playerLuxury[player * 2] = world.players().playerLuxuryRate(player);
            playerState[player * 6] = world.players().playerGold(player);
            playerState[player * 6 + 1] = ResearchRules.income(world, player);
            playerState[player * 6 + 2] = ResearchRules.science(world, player);
            playerState[player * 6 + 3] = world.players().playerScienceRate(player);
            playerState[player * 6 + 4] = research;
            playerState[player * 6 + 5] = research == NONE ? 0 : ResearchRules.turnsLeft(world, player, research);
            for (int i = 0, place = 0; i < world.players().researchQueueLength(player); i++) {
                int tech = world.players().researchQueued(player, i);
                if (!world.players().knows(player, tech)) {
                    techQueue[player * techs.size() + tech] = (short) ++place;
                }
            }
            for (int tech = 0; tech < techs.size(); tech++) {
                int at = (player * techs.size() + tech) * 2;
                if (world.players().knows(player, tech)) {
                    Bits.set(playerTechs, at);
                } else if (ResearchRules.canResearch(world, player, tech)) {
                    Bits.set(playerTechs, at + 1);
                    techTurns[player * techs.size() + tech] = (short) ResearchRules.turnsLeft(world, player, tech);
                }
            }
        }
        this.playerUnitTypes = Bits.create(Math.max(1, playerCount * unitTypes.size()));
        for (int player = 0; player < playerCount; player++) {
            for (int type = 0; type < unitTypes.size(); type++) {
                if (CityProduction.availableTo(world, player, type)) {
                    Bits.set(playerUnitTypes, player * unitTypes.size() + type);
                }
            }
        }
        this.governments = world == null ? List.of() : world.rules().governments();
        this.playerGovernment = new byte[playerCount * 2];
        for (int player = 0; player < playerCount; player++) {
            playerGovernment[player * 2] = (byte) world.players().playerGovernment(player);
            playerGovernment[player * 2 + 1] = (byte) world.players().playerAnarchy(player);
        }
        this.colonies = new int[world == null ? 0 : world.colonies().count() * 2];
        for (int colony = 0; colony * 2 < colonies.length; colony++) {
            colonies[colony * 2] = world.colonies().tile(colony);
            colonies[colony * 2 + 1] = world.colonies().owner(colony);
        }
        this.playerMaintenance = new int[playerCount];
    }

    static PlayersView of(World world, int playerCount, List<UnitDef> unitTypes) {
        return new PlayersView(world, playerCount, unitTypes);
    }

    /** Роскошь городов игрока складывается в его развлечения за ход. */
    void addLuxury(int player, int trade) {
        playerLuxury[player * 2 + 1] += trade;
    }

    /** Содержание построек города ложится на игрока. */
    void addMaintenance(int player, int gold) {
        playerMaintenance[player] += gold;
    }

    public List<TechDef> techs() {
        return techs;
    }


    /** Название цивилизации игрока; у безымянного — «Player N». */
    public String playerName(int player) {
        return playerName[player];
    }


    /** Эпоха игрока, с нуля: по ней выглядят его города и жители. */
    public int playerEra(int player) {
        return playerEra[player];
    }


    /** Имя правителя цивилизации игрока; пустая строка у безымянного игрока. */
    public String playerLeader(int player) {
        return playerLeader[player];
    }


    /** Сколько колб стоит технология. */
    public int techCost(int tech) {
        return techCosts[tech];
    }


    /** Колбы, накопленные игроком на изучаемую технологию. */
    public int playerBeakers(int player) {
        return playerBeakers[player];
    }


    public int playerGold(int player) {
        return playerState[player * 6];
    }


    /** Золото в казну за ход: налоги всех городов игрока за вычетом содержания построек. */
    public int playerIncome(int player) {
        return playerState[player * 6 + 1];
    }


    /** Колбы за ход со всех городов игрока. */
    public int playerScience(int player) {
        return playerState[player * 6 + 2];
    }


    /** Доля торговли игрока, идущая в науку, в процентах. */
    public int playerScienceRate(int player) {
        return playerState[player * 6 + 3];
    }


    /** Технология, которую игрок изучает: номер в {@link #techs()} или {@link World#NONE}. */
    public int playerResearch(int player) {
        return playerState[player * 6 + 4];
    }


    /** Через сколько ходов игрок доучит то, что изучает; 0 — ничего не изучает. */
    public int playerResearchTurns(int player) {
        return playerState[player * 6 + 5];
    }


    public boolean playerKnows(int player, int tech) {
        return Bits.get(playerTechs, (player * techs.size() + tech) * 2);
    }


    /** Может ли игрок сейчас изучать технологию. */
    public boolean playerCanResearch(int player, int tech) {
        return Bits.get(playerTechs, (player * techs.size() + tech) * 2 + 1);
    }


    /**
     * Место технологии в очереди исследований игрока: 1 — следующая после изучаемой; 0 — не в очереди.
     */
    public int techQueuePlace(int player, int tech) {
        return techQueue[player * techs.size() + tech];
    }


    /** Через сколько ходов игрок изучил бы технологию, которую может изучать. */
    public int techTurns(int player, int tech) {
        return techTurns[player * techs.size() + tech];
    }


    /** Доля торговли игрока, идущая на развлечения, в процентах. */
    public int playerLuxuryRate(int player) {
        return playerLuxury[player * 2];
    }


    /** Сколько торговли игрока уходит на развлечения за ход. */
    public int playerLuxury(int player) {
        return playerLuxury[player * 2 + 1];
    }


    /** Формы правления партии. */
    public List<GovernmentDef> governments() {
        return governments;
    }


    /** Форма правления игрока: номер в {@link #governments()} или {@link World#NONE}. */
    public int playerGovernment(int player) {
        return playerGovernment[player * 2];
    }


    /** Сколько ходов анархии осталось игроку. */
    public int playerAnarchy(int player) {
        return playerGovernment[player * 2 + 1];
    }


    public int colonyCount() {
        return colonies.length / 2;
    }


    public int colonyTile(int colony) {
        return colonies[colony * 2];
    }


    public int colonyOwner(int colony) {
        return colonies[colony * 2 + 1];
    }


    /** Сколько золота за ход игрок платит за содержание построек; из {@link #playerIncome} оно уже вычтено. */
    public int playerMaintenance(int player) {
        return playerMaintenance[player];
    }


    /** Положен ли тип юнита игроку: строится в городах и доступен его цивилизации; технология не учтена. */
    public boolean playerUnitAvailable(int player, int unitType) {
        return Bits.get(playerUnitTypes, player * unitTypes.size() + unitType);
    }
}
