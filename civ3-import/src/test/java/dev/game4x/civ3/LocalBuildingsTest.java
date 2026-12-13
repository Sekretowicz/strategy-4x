package dev.game4x.civ3;

import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.GovernmentDef;
import dev.game4x.core.data.MoodParams;
import dev.game4x.core.data.OccupationParams;
import dev.game4x.core.effect.Modifier;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.effect.TagQuery;
import dev.game4x.core.mechanics.BuildingRules;
import dev.game4x.core.mechanics.UnitRules;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Постройки из настоящих файлов игры. Без local.properties пропускаются. */
class LocalBuildingsTest {

    @Test
    void importsBuildingsOfStandardRules() {
        BiqFile rules = BiqFile.read(conquests().resolve("conquests.biq"));
        List<BuildingDef> buildings = Civ3Buildings.defs(rules);

        BuildingDef palace = find(buildings, "palace");
        assertThat(palace.cost()).isEqualTo(100);
        assertThat(palace.culture()).isEqualTo(1);
        assertThat(palace.requiresTech()).isEqualTo("masonry");
        assertThat(palace.requiresBuilding()).isNull();
        assertThat(palace.tags()).contains(BuildingDef.TAG_CAPITAL, BuildingDef.TAG_BUILDABLE);

        BuildingDef temple = find(buildings, "temple");
        assertThat(temple.kind()).isEqualTo(BuildingDef.Kind.IMPROVEMENT);
        assertThat(temple.cost()).isEqualTo(60);
        assertThat(temple.maintenance()).isEqualTo(1);
        assertThat(temple.culture()).isEqualTo(2);
        assertThat(temple.happy()).isEqualTo(1);
        assertThat(temple.requiresTech()).isEqualTo("ceremonial_burial");
        assertThat(temple.requiresBuilding()).isNull();

        BuildingDef barracks = find(buildings, "barracks");
        assertThat(barracks.requiresTech()).isNull();
        assertThat(barracks.tags()).contains(BuildingDef.TAG_VETERAN_LAND);

        BuildingDef university = find(buildings, "university");
        assertThat(university.requiresBuilding()).isEqualTo("library");
        assertThat(university.requiredCount()).isEqualTo(1);
        assertThat(percent(university, Stat.SCIENCE)).isEqualTo(50);

        assertThat(percent(find(buildings, "factory"), Stat.SHIELDS)).isEqualTo(50);
        assertThat(percent(find(buildings, "nuclear_plant"), Stat.SHIELDS)).isEqualTo(100);
        assertThat(find(buildings, "nuclear_plant").tags()).contains(BuildingDef.TAG_EXCLUSIVE,
                BuildingDef.TAG_NEAR_WATER);
        assertThat(percent(find(buildings, "marketplace"), Stat.TAXES)).isEqualTo(50);
        assertThat(percent(find(buildings, "granary"), Stat.FOOD_KEPT)).isEqualTo(50);
        assertThat(percent(find(buildings, "walls"), Stat.DEFENSE)).isEqualTo(50);
        assertThat(find(buildings, "aqueduct").tags()).contains(BuildingDef.TAG_SIZE_CITY);
        assertThat(find(buildings, "hospital").tags()).contains(BuildingDef.TAG_SIZE_METROPOLIS);
        assertThat(find(buildings, "hydro_plant").tags()).contains(BuildingDef.TAG_RIVER);

        BuildingDef harbor = find(buildings, "harbor");
        assertThat(harbor.tags()).contains(BuildingDef.TAG_COASTAL, BuildingDef.TAG_VETERAN_SEA);
        assertThat(harbor.modifiers()).anyMatch(m -> m.stat() == Stat.TILE_FOOD && m.flat() == 1);

        BuildingDef pyramids = find(buildings, "the_pyramids");
        assertThat(pyramids.kind()).isEqualTo(BuildingDef.Kind.WONDER);
        assertThat(pyramids.cost()).isEqualTo(400);
        assertThat(find(buildings, "the_great_library").obsoleteTech()).isEqualTo("education");

        BuildingDef wallStreet = find(buildings, "wall_street");
        assertThat(wallStreet.kind()).isEqualTo(BuildingDef.Kind.SMALL_WONDER);
        assertThat(wallStreet.requiresBuilding()).isEqualTo("stock_exchange");
        assertThat(wallStreet.requiredCount()).isEqualTo(5);

        BuildingDef ironWorks = find(buildings, "iron_works");
        assertThat(ironWorks.requiresResources()).containsExactly("iron", "coal");
        assertThat(ironWorks.tags()).contains(BuildingDef.TAG_LOCAL_RESOURCES);

        // Чего в ядре нет, то в городах не строится: строй, армии. «Богатство» строится, хоть цены у него нет; части
        // корабля — тоже (с космической гонкой).
        assertThat(buildings).filteredOn(b -> !b.tags().contains(BuildingDef.TAG_BUILDABLE))
                .extracting(BuildingDef::id)
                .containsExactlyInAnyOrder("heroic_epic", "military_academy", "the_pentagon", "secret_police_hq");
        assertThat(Civ3Buildings.pediaKeys(rules)).containsEntry("granary", "BLDG_Granary");
    }

    @Test
    void importsMoodNumbersAndWhatBuildingsDoForMood() {
        BiqFile rules = BiqFile.read(conquests().resolve("conquests.biq"));
        List<BuildingDef> buildings = Civ3Buildings.defs(rules);

        // Двое довольных на среднем уровне сложности, двое полицейских при деспотии, лицо с развлекателя.
        // Захваченные города: шесть ступеней отношения к чужой культуре из секции CULT, юнит усмиряет одного.
        OccupationParams occupation = new OccupationParams(new int[] {300, 200, 100, 75, 50, 33},
                new int[] {40, 50, 60, 70, 80, 90}, new int[] {30, 40, 50, 60, 70, 80}, 1, true, 2000, 4);
        assertThat(Civ3Rules.gameRules(rules).mood())
                .isEqualTo(new MoodParams(2, 2, 1, 6, 20, 20, 2).withOccupation(occupation));
        assertThat(find(buildings, "harbor").tags()).contains(BuildingDef.TAG_WATER_TRADE);
        assertThat(find(buildings, "airport").tags()).contains(BuildingDef.TAG_AIR_TRADE);
        // Формы правления: с деспотии начинают, анархию пережидают, республика платит золотом.
        List<GovernmentDef> governments = Civ3Rules.gameRules(rules).governments();
        assertThat(governments).extracting(GovernmentDef::id).contains("anarchy", "despotism", "monarchy",
                "republic", "democracy");
        GovernmentDef despotism = governments.stream().filter(GovernmentDef::start).findFirst().orElseThrow();
        assertThat(despotism.id()).isEqualTo("despotism");
        assertThat(despotism.hurry()).isEqualTo(GovernmentDef.Hurry.LABOR);
        assertThat(despotism.militaryPolice()).isEqualTo(2);
        GovernmentDef anarchy = governments.stream().filter(GovernmentDef::transition).findFirst().orElseThrow();
        assertThat(anarchy.id()).isEqualTo("anarchy");
        assertThat(anarchy.hurry()).isEqualTo(GovernmentDef.Hurry.NONE);
        GovernmentDef republic = governments.stream().filter(g -> g.id().equals("republic")).findFirst().orElseThrow();
        assertThat(republic.hurry()).isEqualTo(GovernmentDef.Hurry.GOLD);
        assertThat(republic.requiresTech()).isEqualTo("the_republic");
        assertThat(republic.militaryPolice()).isZero();

        assertThat(find(buildings, "colosseum").happy()).isEqualTo(2);
        assertThat(find(buildings, "cathedral").happy()).isEqualTo(3);
        assertThat(find(buildings, "marketplace").tags()).contains(BuildingDef.TAG_LUXURY_TRADE);
        // Оракул удваивает храмы, Сикстинская капелла — соборы.
        assertThat(find(buildings, "the_oracle").modifiers())
                .contains(new Modifier(Stat.CONTENT_OF, TagQuery.any("temple"), 100));
        assertThat(find(buildings, "sistine_chapel").modifiers())
                .contains(new Modifier(Stat.CONTENT_OF, TagQuery.any("cathedral"), 100));
        // Висячие сады: три лица своему городу, по одному остальным; Бах — по два, но на своём материке.
        BuildingDef gardens = find(buildings, "the_hanging_gardens");
        assertThat(gardens.happy()).isEqualTo(3);
        assertThat(gardens.modifiers()).contains(new Modifier(Stat.CONTENT_EMPIRE, null, 0, 1));
        assertThat(gardens.tags()).doesNotContain(BuildingDef.TAG_CONTINENTAL);
        BuildingDef bach = find(buildings, "js_bach_s_cathedral");
        assertThat(bach.modifiers()).contains(new Modifier(Stat.CONTENT_EMPIRE, null, 0, 2));
        assertThat(bach.tags()).contains(BuildingDef.TAG_CONTINENTAL);
    }

    @Test
    void scenarioCitiesComeWithTheirBuildingsAndKeepRunning() {
        World world = Civ3Scenario.load(conquests().resolve("Scenarios/9 MP WWII in the Pacific.biq")).world();

        assertThat(world.buildings()).isNotEmpty();
        int withBuildings = 0;
        int cultured = 0;
        for (int city = 0; city < world.cities().count(); city++) {
            int count = 0;
            for (int building = 0; building < world.buildings().size(); building++) {
                count += world.cities().hasBuilding(city, building) ? 1 : 0;
            }
            withBuildings += count > 0 ? 1 : 0;
            cultured += BuildingRules.cultureGain(world, city) > 0 ? 1 : 0;
            // Столица и дворец — одно и то же.
            assertThat(BuildingRules.hasTag(world, city, BuildingDef.TAG_CAPITAL))
                    .as(world.cities().name(city)).isEqualTo(world.cities().isCapital(city));
        }
        assertThat(withBuildings).isGreaterThan(10);
        assertThat(cultured).isGreaterThan(0);

        for (int turn = 0; turn < 5; turn++) {
            UnitRules.endTurn(world);
        }
    }

    private static BuildingDef find(List<BuildingDef> buildings, String id) {
        return buildings.stream().filter(b -> b.id().equals(id)).findFirst().orElseThrow();
    }

    private static int percent(BuildingDef def, Stat stat) {
        return def.modifiers().stream().filter(m -> m.stat() == stat).mapToInt(m -> m.percent()).sum();
    }

    private static Path conquests() {
        Path root = LocalCiv3.root().orElse(null);
        assumeTrue(root != null, "Civ3 is not installed locally");
        return root.resolve("Conquests");
    }
}
