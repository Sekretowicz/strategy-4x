package dev.game4x.core.ai;

import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.mechanics.ResearchRules;
import dev.game4x.core.mechanics.UnitRules;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ResearchPlannerTest {

    static final int POTTERY = 0;
    static final int BRONZE = 1;
    static final int ARCHERY = 2;
    static final int IRON = 3;
    /** Гончарное дело ничего не даёт; бронза — копейщика и железо следом; стрельба из лука — лучника. */
    static final List<TechDef> TECHS = List.of(
            new TechDef("pottery", "Pottery", 2, 0, List.of(), false),
            new TechDef("bronze", "Bronze Working", 2, 0, List.of(), false),
            new TechDef("archery", "Archery", 2, 0, List.of(), false),
            new TechDef("iron", "Iron Working", 3, 0, List.of("bronze"), false));

    private static final String BUILDABLE = UnitRules.TAG_BUILDABLE;
    /** Юниты фикстуры в том же порядке; копейщику нужна бронза, лучнику — стрельба из лука. */
    static final List<UnitDef> UNITS = List.of(
            AiFixture.UNITS.get(AiFixture.SETTLER),
            AiFixture.UNITS.get(AiFixture.WORKER),
            AiFixture.UNITS.get(AiFixture.WARRIOR),
            new UnitDef("spearman", 20, 1, 2, 1, 3, Set.of(BUILDABLE), List.of(), List.of(), 0, "bronze", null),
            new UnitDef("archer", 20, 2, 1, 1, 3, Set.of(BUILDABLE), List.of(), List.of(), 0, "archery", null));

    final AiFixture fixture = new AiFixture();

    ResearchPlannerTest() {
        fixture.techs = TECHS;
        fixture.units = UNITS;
    }

    World world() {
        World world = fixture.world();
        int[] starts = {fixture.at(12, 30), fixture.at(40, 30)};
        for (int player = 0; player < starts.length; player++) {
            world.addUnit(AiFixture.SETTLER, player, starts[player]);
            world.addUnit(AiFixture.WORKER, player, starts[player]);
            world.addUnit(AiFixture.WARRIOR, player, starts[player]);
        }
        return world;
    }

    private void playTurn(World world, int player, ResearchPlanner research) {
        Pathfinder pathfinder = new Pathfinder(fixture.grid);
        AiPlayer.playTurn(world, player, pathfinder, pathfinder.newScratch(), new Reach(fixture.grid), null,
                MilitaryTrace.NONE, research);
    }

    @Test
    void choosesResearchWhenThereIsNone() {
        World world = world();
        assertThat(world.players().playerResearch(0)).isEqualTo(World.NONE);

        Pathfinder pathfinder = new Pathfinder(fixture.grid);
        AiPlayer.playTurn(world, 0, pathfinder, pathfinder.newScratch(), new Reach(fixture.grid));

        // Первый нападающий (новая роль) важнее, чем копейщик чуть сильнее воина; пустышка — последняя.
        assertThat(world.players().playerResearch(0)).isEqualTo(ARCHERY);
        long[] priorities = UnlockPlanner.DEFAULT.priorities(world, 0);
        assertThat(priorities[ARCHERY]).isGreaterThan(priorities[BRONZE]);
        assertThat(priorities[BRONZE]).isGreaterThan(priorities[POTTERY]);
        // Железо ещё не открыто.
        assertThat(priorities[IRON]).isZero();
    }

    @Test
    void keepsWhatIsAlreadyResearched() {
        World world = world();
        ResearchRules.setResearch(world, 0, POTTERY);
        world.players().setPlayerBeakers(0, 7);

        playTurn(world, 0, UnlockPlanner.DEFAULT);

        assertThat(world.players().playerResearch(0)).isEqualTo(POTTERY);
        assertThat(world.players().playerBeakers(0)).isEqualTo(7);
    }

    @Test
    void leavesTheHumanAlone() {
        World world = world();
        world.players().setPlayerHuman(0, true);

        playTurn(world, 0, UnlockPlanner.DEFAULT);

        assertThat(world.players().playerResearch(0)).isEqualTo(World.NONE);
    }

    @Test
    void theSameWorldGivesTheSameChoice() {
        World first = world();
        World second = world();

        assertThat(UnlockPlanner.DEFAULT.priorities(first, 1)).containsExactly(
                UnlockPlanner.DEFAULT.priorities(second, 1));
        assertThat(UnlockPlanner.DEFAULT.choose(first, 1)).isEqualTo(UnlockPlanner.DEFAULT.choose(second, 1));
        // Оценка мир не меняет.
        assertThat(UnlockPlanner.DEFAULT.priorities(first, 1)).containsExactly(
                UnlockPlanner.DEFAULT.priorities(first, 1));
        assertThat(first.players().playerResearch(1)).isEqualTo(World.NONE);
    }

    @Test
    void anotherPlannerIsUsed() {
        World world = world();
        int[] calls = new int[1];
        // Подменная оценка любит то, что стандартная ставит последним.
        ResearchPlanner potteryFirst = (w, player) -> {
            calls[0]++;
            long[] priorities = new long[w.techs().size()];
            priorities[POTTERY] = 1;
            return priorities;
        };

        playTurn(world, 0, potteryFirst);

        assertThat(calls[0]).isEqualTo(1);
        assertThat(world.players().playerResearch(0)).isEqualTo(POTTERY);
    }

    @Test
    void choiceSkipsWhatCannotBeResearched() {
        World world = world();
        // Оценка ставит выше всех закрытое железо: выбор его не берёт.
        ResearchPlanner wantsIron = (w, player) -> {
            long[] priorities = new long[w.techs().size()];
            priorities[IRON] = 100;
            priorities[BRONZE] = 1;
            return priorities;
        };

        assertThat(wantsIron.choose(world, 0)).isEqualTo(BRONZE);
        for (int tech = 0; tech < TECHS.size(); tech++) {
            world.players().learn(0, tech);
        }
        assertThat(wantsIron.choose(world, 0)).isEqualTo(World.NONE);
    }

    @Test
    void traceShowsTheTermsOfEveryOpenTech() {
        World world = world();
        List<Integer> shown = new ArrayList<>();
        long[] priorities = UnlockPlanner.DEFAULT.priorities(world, 0, (tech, turns, terms, score) -> {
            shown.add(tech);
            long sum = 0;
            for (long term : terms) {
                sum += term;
            }
            assertThat(score).isEqualTo(sum * 1000 / (turns + UnlockPlanner.Weights.DEFAULT.patience()));
            if (tech == BRONZE) {
                assertThat(terms[UnlockPlanner.Term.BETTER.ordinal()]).isPositive();
                assertThat(terms[UnlockPlanner.Term.OPENS.ordinal()]).isPositive();
            }
            if (tech == ARCHERY) {
                assertThat(terms[UnlockPlanner.Term.NEW_ROLE.ordinal()]).isPositive();
            }
        });

        assertThat(shown).containsExactly(POTTERY, BRONZE, ARCHERY);
        assertThat(priorities[POTTERY]).isPositive();
    }

    /** В автоигре компьютерные игроки со временем изучают технологии — и только выбранные планировщиком. */
    @Test
    void aiLearnsTechnologiesInAutoplay() {
        World world = world();
        fixture.play(world, 120);

        for (int player = 0; player < world.playerCount(); player++) {
            int known = 0;
            for (int tech = 0; tech < TECHS.size(); tech++) {
                known += world.players().knows(player, tech) ? 1 : 0;
            }
            assertThat(known).as("player %d", player).isGreaterThanOrEqualTo(2);
            assertThat(world.players().knows(player, ARCHERY)).isTrue();
        }
    }
}
