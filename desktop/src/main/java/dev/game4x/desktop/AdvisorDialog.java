package dev.game4x.desktop;

import dev.game4x.civ3render.CitizenHeads;
import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.view.MapSnapshot;
import dev.game4x.gui.AdvisorScreen;
import dev.game4x.gui.CulturePage;
import dev.game4x.gui.DomesticPage;
import dev.game4x.civ3render.LeaderArt;
import dev.game4x.gui.ForeignPage;
import dev.game4x.gui.MilitaryPage;
import dev.game4x.gui.SciencePage;
import dev.game4x.gui.TradePage;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.gui.FrameInput;
import dev.game4x.gui.Render;
import dev.game4x.gui.UiAction;
import dev.game4x.rendercommon.UnitNames;

import java.util.ArrayList;
import java.util.List;

/**
 * Что говорят и показывают советники: числа, подписи и реплики из снимка мира для страниц {@code gui.AdvisorScreen}.
 * Раскладку и ввод ведёт общий слой {@code gui}; решения игрока (город, революция, ползунки) исполняет оболочка по
 * действиям, которые возвращает {@link #update}.
 */
final class AdvisorDialog {
    private static final int HAPPY = 0;
    private static final int SAD = 2;
    private static final int SURPRISED = 3;
    private static final int ERAS = 4;

    private final AdvisorScreen screen = new AdvisorScreen();
    private final DomesticPage domestic = new DomesticPage();
    private final CulturePage culture = new CulturePage();
    private final TradePage trade = new TradePage();
    private final SciencePage science = new SciencePage();
    private final MilitaryPage military = new MilitaryPage();
    private final ForeignPage foreign = new ForeignPage();
    private final LeaderArt leaders;
    /** С чьей армией сравниваем: номер игрока или {@link MapSnapshot#NONE}. */
    private int rival = MapSnapshot.NONE;
    private java.util.Map<String, int[]> techPositions = java.util.Map.of();
    private java.util.Map<String, String> unitPediaKeys = java.util.Map.of();
    private java.util.Map<String, List<String>> techBuildings = java.util.Map.of();
    private java.util.Map<String, Integer> resourceIcons = java.util.Map.of();
    private java.util.function.IntFunction<int[]> tradeDesk = other -> null;
    private int[][] tradeGoods = new int[0][];

    AdvisorDialog(LeaderArt leaders) {
        this.leaders = leaders;
        screen.setPage(AdvisorScreen.DOMESTIC, domestic);
        screen.setPage(AdvisorScreen.CULTURE, culture);
        screen.setPage(AdvisorScreen.TRADE, trade);
        screen.setPage(AdvisorScreen.SCIENCE, science);
        screen.setPage(AdvisorScreen.MILITARY, military);
        screen.setPage(AdvisorScreen.FOREIGN, foreign);
    }

    boolean isOpen() {
        return screen.isOpen();
    }

    int kind() {
        return screen.kind();
    }

    void setResourceIcons(java.util.Map<String, Integer> icons) {
        resourceIcons = icons;
    }

    /** Что другой игрок может продать нашему: номера ресурсов или {@code null}, если торгового пути нет. */
    void setTradeDesk(java.util.function.IntFunction<int[]> desk) {
        tradeDesk = desk;
    }

    /** @param positions левый верхний угол рамки технологии на научном экране по её id */
    void setTechPositions(java.util.Map<String, int[]> positions) {
        techPositions = positions;
    }

    /** @param unitKeys ключ записи цивилопедии по id типа юнита; @param buildings ключи построек, что открывает технология */
    void setTechIcons(java.util.Map<String, String> unitKeys, java.util.Map<String, List<String>> buildings) {
        unitPediaKeys = unitKeys;
        techBuildings = buildings;
    }

    /** Военный советник: показать обе армии по типам юнитов ({@code true}) или по городам. */
    void setArmyView(boolean byUnit) {
        military.setByUnit(byUnit);
    }

    void setRival(int player) {
        rival = player;
    }

    void openRivalMenu() {
        military.openMenu();
    }

    /** Юнит военного советника под курсором или -1. */
    int hoverUnit() {
        return military.hoverUnit();
    }

    /** Страница внешнего советника: проверке по кадру — выделить игрока и переключить вид соглашений. */
    ForeignPage foreign() {
        return foreign;
    }

    void setShift(boolean shift) {
        screen.setShift(shift);
    }

    void shiftEra(int step) {
        science.shiftEra(step);
    }

    boolean pediaHover() {
        return screen.pediaHover();
    }

    void open(int advisor, MapSnapshot map, int player) {
        if (advisor == AdvisorScreen.TRADE) {
            // Путь и товары спрашиваются у ядра один раз, когда советника открывают.
            tradeGoods = new int[map.playerCount()][];
            for (int other = 0; other < tradeGoods.length; other++) {
                tradeGoods[other] = other == player || !map.diplomacy().hasContact(player, other) ? null : tradeDesk.apply(other);
            }
        }
        if (advisor == AdvisorScreen.FOREIGN) {
            foreign.open(player);
        }
        if (advisor == AdvisorScreen.MILITARY) {
            if (rival == player || rival >= map.playerCount()) {
                rival = MapSnapshot.NONE;
            }
            if (rival == MapSnapshot.NONE) {
                rival = otherPlayer(map, player, 0);
            }
        }
        if (advisor == AdvisorScreen.SCIENCE && player < map.playerCount()) {
            // Научный встаёт на эпоху технологии, которую игрок изучает или может изучать.
            int tech = map.players().playerResearch(player);
            for (int other = 0; tech == MapSnapshot.NONE && other < map.players().techs().size(); other++) {
                tech = map.players().playerCanResearch(player, other) ? other : tech;
            }
            science.setEra(tech == MapSnapshot.NONE ? 0 : map.players().techs().get(tech).era());
        }
        screen.open(advisor);
    }

    void close() {
        screen.close();
    }

    void scroll(int amount, int mouseX, int screenWidth, int screenHeight) {
        screen.scroll(amount, mouseX, screenWidth, screenHeight);
    }

    private void refresh(MapSnapshot map, int player) {
        int era = Math.min(ERAS - 1, map.players().playerEra(player));
        int mood = HAPPY;
        String remark = "";
        if (screen.kind() == AdvisorScreen.DOMESTIC) {
            domestic.setView(domesticView(map, player));
            int cities = 0;
            int starving = 0;
            for (int city = 0; city < map.cities().cityCount(); city++) {
                if (map.cities().cityOwner(city) == player) {
                    cities++;
                    starving += map.cities().cityFoodSurplus(city) < 0 ? 1 : 0;
                }
            }
            mood = cities == 0 || starving > 0 ? SAD : HAPPY;
            remark = cities == 0 ? "We have no cities yet. Let us found one."
                    : starving > 0 ? starving + (starving == 1 ? " of our cities is" : " of our cities are") + " starving!"
                    : "Our cities are doing well.";
        }
        if (screen.kind() == AdvisorScreen.CULTURE) {
            culture.setView(cultureView(map, player));
            int gain = 0;
            int total = 0;
            for (int city = 0; city < map.cities().cityCount(); city++) {
                if (map.cities().cityOwner(city) == player) {
                    gain += map.cities().cityCultureGain(city);
                    total += map.cities().cityCulture(city);
                }
            }
            remark = gain > 0 ? "Our culture grows by " + gain + " every turn."
                    : total == 0 ? "Our people have no culture to boast of yet. Build temples and libraries!"
                    : "Our culture is known, but nothing adds to it: we have no temples or libraries.";
        }
        if (screen.kind() == AdvisorScreen.TRADE) {
            trade.setView(tradeView(map, player));
            int partners = 0;
            for (int[] goods : tradeGoods) {
                partners += goods != null ? 1 : 0;
            }
            remark = partners == 0 ? "We have no one to trade with yet."
                    : "We can trade with " + partners + (partners == 1 ? " nation." : " nations.");
        }
        if (screen.kind() == AdvisorScreen.SCIENCE) {
            science.setView(scienceView(map, player));
            int research = map.players().playerResearch(player);
            int hover = science.hoverTech();
            mood = research == MapSnapshot.NONE ? SURPRISED : HAPPY;
            boolean asked = hover != MapSnapshot.NONE && hover != research && map.players().playerCanResearch(player, hover);
            int turns = asked ? map.players().techTurns(player, hover) : map.players().playerResearchTurns(player);
            String span = turns + (turns == 1 ? " turn." : " turns.");
            // Цель — последняя в очереди исследований.
            int goal = MapSnapshot.NONE;
            int queued = 0;
            for (int tech = 0; tech < map.players().techs().size(); tech++) {
                int place = map.players().techQueuePlace(player, tech);
                goal = place > queued ? tech : goal;
                queued = Math.max(queued, place);
            }
            boolean closed = hover != MapSnapshot.NONE && !asked && hover != research && !map.players().playerKnows(player, hover);
            remark = asked ? map.players().techs().get(hover).name() + " would take our wise men " + span
                    : closed ? map.players().techs().get(hover).name() + " needs other advances first. Shall we make it our goal?"
                    : research == MapSnapshot.NONE ? "Our wise men await your orders. What shall we study?"
                    : map.players().techs().get(research).name() + " will be ours in " + span + " We have "
                    + map.players().playerBeakers(player) + " of " + map.players().techCost(research) + " beakers and add "
                    + map.players().playerScience(player) + " a turn."
                    + (goal == MapSnapshot.NONE ? "" : " Then " + queued + " more toward " + map.players().techs().get(goal).name() + ".");
        }
        if (screen.kind() == AdvisorScreen.MILITARY) {
            military.setView(militaryView(map, player));
            int units = 0;
            for (int unit = 0; unit < map.units().unitSlots(); unit++) {
                units += map.units().unitExists(unit) && map.units().unitOwner(unit) == player && map.units().unitDef(unit).attack() > 0 ? 1 : 0;
            }
            // Сравнение с армией выбранной цивилизации; разница меньше трети считается равенством.
            int ours = armyStrength(map, player);
            int theirs = rival == MapSnapshot.NONE ? 0 : armyStrength(map, rival);
            mood = units == 0 || ours * 4 < theirs * 3 ? SAD : HAPPY;
            remark = units == 0 ? "We have no army to speak of."
                    : rival == MapSnapshot.NONE ? "We have " + units + (units == 1 ? " fighting unit." : " fighting units.")
                    : ours * 3 > theirs * 4 ? "Compared to these guys, we have a strong military!"
                    : ours * 4 < theirs * 3 ? "Compared to these guys, our military is weak."
                    : "Compared to these guys, we have an average military.";
        }
        if (screen.kind() == AdvisorScreen.FOREIGN) {
            foreign.setView(foreignView(map, player));
            int known = 0;
            int wars = 0;
            String enemy = "";
            for (int other = 0; other < map.playerCount(); other++) {
                if (other != player && map.diplomacy().hasContact(player, other) && !map.outcome().playerDefeated(other)) {
                    known++;
                    if (map.diplomacy().atWar(player, other)) {
                        wars++;
                        enemy = map.players().playerName(other);
                    }
                }
            }
            mood = wars > 0 ? SAD : HAPPY;
            remark = known == 0 ? "We have not met any other nation yet."
                    : wars == 0 ? "We are at peace with everyone we know."
                    : wars == 1 ? "We are at war with " + enemy + "."
                    : wars == known ? "We are at war with everyone we know."
                    : "We are at war with " + wars + " nations.";
        }
        screen.setFace(new AdvisorScreen.Face(mood, era, remark));
    }

    private static String turns(int turns) {
        return turns < 0 ? "(never)" : "(" + turns + (turns == 1 ? " turn)" : " turns)");
    }

    private DomesticPage.View domesticView(MapSnapshot map, int player) {
        int income = map.players().playerIncome(player) + map.players().playerScience(player);
        int luxury = map.players().playerLuxury(player);
        // Как в оригинале: доход — вся торговля городов, наука — первая из трат.
        List<String> sources = List.of("From cities: +" + income, "From taxmen: +0", "From other civs: +0",
                "From interest: +0");
        List<String> costs = List.of("-" + map.players().playerScience(player) + ": Science", "-" + luxury + ": Entertainment",
                "-0: Corruption", "-0: Maintenance", "-0: Unit costs", "-0: To other civs");
        int research = map.players().playerResearch(player);
        // Под ползунком науки — изучаемая технология и срок при нынешней доле.
        String researchText = research == MapSnapshot.NONE ? "No research"
                : map.players().techs().get(research).name() + " " + turns(map.players().playerResearchTurns(player));
        int government = map.players().playerGovernment(player);
        int anarchy = map.players().playerAnarchy(player);
        String governmentText = government == MapSnapshot.NONE ? "none in these rules"
                : map.players().governments().get(government).name() + (anarchy > 0 ? " (" + anarchy + " more turns)" : "");
        List<DomesticPage.City> cities = new ArrayList<>();
        for (int city = 0; city < map.cities().cityCount(); city++) {
            if (map.cities().cityOwner(city) != player) {
                continue;
            }
            int surplus = map.cities().cityFoodSurplus(city);
            // Потерь щитов и коррупции в игре нет: первые числа этих пар — нули.
            List<String> values = List.of((map.cities().cityFood(city) - surplus) + "." + Math.max(0, surplus),
                    "0." + map.cities().cityShields(city), "0." + map.cities().cityCommerce(city), Integer.toString(map.cities().cityMaintenance(city)),
                    map.cities().cityHappy(city) + "." + map.cities().cityContent(city), Integer.toString(map.cities().cityScience(city)),
                    Integer.toString(map.cities().cityTaxes(city)));
            List<DomesticPage.Citizen> citizens = new ArrayList<>();
            for (int citizen = 0; citizen < map.cities().cityPopulation(city); citizen++) {
                citizens.add(new DomesticPage.Citizen(map.cities().citizenNation(city, citizen),
                        CitizenHeads.mood(map, city, citizen), CitizenHeads.gapsBefore(map, city, citizen)));
            }
            int build = map.cities().cityBuild(city);
            int turns = map.cities().cityBuildTurns(city);
            String title = "";
            String unit = "";
            if (map.cities().cityConstruction(city) != MapSnapshot.NONE) {
                title = map.cities().buildings().get(map.cities().cityConstruction(city)).name();
            } else if (build != MapSnapshot.NONE) {
                unit = map.units().unitTypes().get(build).id();
                title = UnitNames.display(unit);
            }
            cities.add(new DomesticPage.City(city, map.cities().cityName(city), map.cities().cityDisorder(city), surplus < 0, values,
                    map.players().playerEra(player), citizens, title, unit, player, turns(turns)));
        }
        return new DomesticPage.View(sources, "Income: " + income, costs,
                "Expenses: " + (map.players().playerScience(player) + luxury), "Treasury: " + map.players().playerGold(player) + " Gold",
                "Net Gain:+" + map.players().playerIncome(player), map.players().playerScienceRate(player), map.players().playerLuxuryRate(player),
                researchText, research == MapSnapshot.NONE, governmentText, government == MapSnapshot.NONE, cities);
    }

    private int icon(MapSnapshot map, int type) {
        Integer icon = resourceIcons.get(map.resourceTypes().get(type).id());
        return icon == null ? -1 : icon;
    }

    /** Ближайший к клетке город игрока или {@link MapSnapshot#NONE}. */
    private static int nearestCity(MapSnapshot map, int player, int tile) {
        int best = MapSnapshot.NONE;
        int least = Integer.MAX_VALUE;
        for (int city = 0; city < map.cities().cityCount(); city++) {
            int distance = map.cities().cityOwner(city) == player ? map.grid().distance(tile, map.cities().cityTile(city)) : least;
            if (distance < least) {
                least = distance;
                best = city;
            }
        }
        return best;
    }

    private TradePage.View tradeView(MapSnapshot map, int player) {
        // Свои источники: по значку на каждый, без бонусных (бонусные не торгуются).
        List<TradePage.Good> local = new ArrayList<>();
        for (int type = 0; type < map.resourceTypes().size(); type++) {
            if (map.resourceTypes().get(type).kind() == ResourceDef.Kind.BONUS) {
                continue;
            }
            for (int tile = 0; tile < map.grid().tileCount() && local.size() < 256; tile++) {
                if (map.tileOwner(tile) == player && map.resourceIndex(tile) == type) {
                    int near = nearestCity(map, player, tile);
                    local.add(new TradePage.Good(icon(map, type), near == MapSnapshot.NONE ? "" : "Near " + map.cities().cityName(near)));
                }
            }
        }
        // Ввоз и вывоз — ресурсы действующих сделок игрока.
        List<TradePage.Good> imports = new ArrayList<>();
        List<TradePage.Good> exports = new ArrayList<>();
        for (int deal = 0; deal < map.diplomacy().dealCount(); deal++) {
            if (map.diplomacy().dealFirst(deal) != player && map.diplomacy().dealSecond(deal) != player) {
                continue;
            }
            for (int i = 0; i < map.diplomacy().dealItemCount(deal); i++) {
                long item = map.diplomacy().dealItem(deal, i);
                if (DealRules.kind(item) == DealRules.Kind.RESOURCE) {
                    ResourceDef resource = map.resourceTypes().get(DealRules.arg(item));
                    int partner = map.diplomacy().dealFirst(deal) == player ? map.diplomacy().dealSecond(deal) : map.diplomacy().dealFirst(deal);
                    TradePage.Good good = new TradePage.Good(icon(map, DealRules.arg(item)),
                            "Fine " + resource.name() + " (" + map.players().playerName(partner) + ")");
                    (DealRules.giver(item) == player ? exports : imports).add(good);
                }
            }
        }
        int capital = MapSnapshot.NONE;
        for (int city = 0; city < map.cities().cityCount(); city++) {
            capital = map.cities().cityOwner(city) == player && map.cities().isCapital(city) ? city : capital;
        }
        List<String> trading = new ArrayList<>();
        List<TradePage.Unconnected> unconnected = new ArrayList<>();
        for (int city = 0; city < map.cities().cityCount(); city++) {
            if (map.cities().cityOwner(city) != player) {
                continue;
            }
            if (map.cities().cityConnected(city)) {
                trading.add(map.cities().cityName(city));
                continue;
            }
            List<Integer> icons = new ArrayList<>();
            for (int type = 0; type < map.resourceTypes().size() && icons.size() < 4; type++) {
                if (map.resourceTypes().get(type).kind() != ResourceDef.Kind.BONUS && map.cities().cityHasResource(city, type)) {
                    icons.add(icon(map, type));
                }
            }
            // Чего городу не хватает до столицы: на одном с ней материке — дороги, иначе — пути по морю.
            String route = capital != MapSnapshot.NONE && map.cities().cityContinent(city) == map.cities().cityContinent(capital)
                    ? "Land Route" : "Sea Route";
            unconnected.add(new TradePage.Unconnected(map.cities().cityName(city),
                    "We need a " + route + " to " + map.cities().cityName(city), icons));
        }
        // Знакомые игроки одним списком: сначала те, с чьей столицей есть торговый путь, затем заголовок и остальные.
        List<TradePage.Partner> partners = new ArrayList<>();
        for (int pass = 0; pass < 2; pass++) {
            if (pass == 1) {
                partners.add(new TradePage.Partner("Cannot Trade With", true, List.of()));
            }
            for (int other = 0; other < map.playerCount(); other++) {
                int[] goods = other < tradeGoods.length ? tradeGoods[other] : null;
                if (other == player || !map.diplomacy().hasContact(player, other) || map.outcome().playerDefeated(other)
                        || (goods != null) != (pass == 0)) {
                    continue;
                }
                List<TradePage.Good> sold = new ArrayList<>();
                for (int i = 0; goods != null && i < goods.length; i++) {
                    sold.add(new TradePage.Good(icon(map, goods[i]), map.resourceTypes().get(goods[i]).name()));
                }
                partners.add(new TradePage.Partner(map.players().playerName(other), false, sold));
            }
        }
        // Заголовок «Cannot Trade With» без игроков под ним не нужен.
        if (!partners.isEmpty() && partners.get(partners.size() - 1).header()) {
            partners.remove(partners.size() - 1);
        }
        return new TradePage.View(map.players().playerName(player) + " - Trade Agreements", local, imports, exports, trading,
                unconnected, partners);
    }

    /** Что технология откроет игроку: юниты, положенные его цивилизации, затем постройки и чудеса (не больше шести). */
    private List<SciencePage.Unlock> unlocks(MapSnapshot map, int player, TechDef def) {
        List<SciencePage.Unlock> list = new ArrayList<>();
        for (int type = 0; type < map.units().unitTypes().size() && list.size() < 6; type++) {
            if (def.id().equals(map.units().unitTypes().get(type).requiresTech()) && map.players().playerUnitAvailable(player, type)) {
                String id = map.units().unitTypes().get(type).id();
                list.add(new SciencePage.Unlock(unitPediaKeys.get(id), id));
            }
        }
        for (String building : techBuildings.getOrDefault(def.id(), List.of())) {
            if (list.size() < 6) {
                list.add(new SciencePage.Unlock(building, ""));
            }
        }
        return list;
    }

    private SciencePage.View scienceView(MapSnapshot map, int player) {
        int research = map.players().playerResearch(player);
        boolean queue = false;
        for (int tech = 0; tech < map.players().techs().size() && !queue; tech++) {
            queue = map.players().techQueuePlace(player, tech) > 0;
        }
        List<SciencePage.Tech> techs = new ArrayList<>();
        for (int tech = 0; tech < map.players().techs().size(); tech++) {
            TechDef def = map.players().techs().get(tech);
            int[] at = techPositions.get(def.id());
            if (at == null) {
                continue;
            }
            boolean possible = map.players().playerCanResearch(player, tech);
            int place = map.players().techQueuePlace(player, tech);
            // Столбцы листа: известна, изучается (и стоит в очереди), можно изучать, пока закрыта.
            int state = map.players().playerKnows(player, tech) ? 0 : tech == research || place > 0 ? 1 : possible ? 2 : 3;
            // Как в оригинале: при очереди перед названием — место, изучаемая первая.
            String name = !queue ? def.name() : tech == research ? "1." + def.name()
                    : place > 0 ? (place + 1) + "." + def.name() : def.name();
            // У открытой для изучения — срок в скобках.
            if (possible) {
                int turns = map.players().techTurns(player, tech);
                name += " (" + turns + (turns == 1 ? " turn)" : " turns)");
            }
            techs.add(new SciencePage.Tech(tech, def.id(), Math.max(0, Math.min(3, def.era())), at[0], at[1], name, state,
                    def.optional(), unlocks(map, player, def)));
        }
        return new SciencePage.View(techs, player, Math.min(ERAS - 1, map.players().playerEra(player)));
    }

    /** Есть ли у двоих действующая сделка с пунктом этого вида; {@code target} — третья сторона пункта или NONE. */
    private static boolean dealt(MapSnapshot map, int a, int b, DealRules.Kind kind, int target) {
        for (int deal = 0; deal < map.diplomacy().dealCount(); deal++) {
            if (map.diplomacy().dealFirst(deal) == a && map.diplomacy().dealSecond(deal) == b
                    || map.diplomacy().dealFirst(deal) == b && map.diplomacy().dealSecond(deal) == a) {
                for (int i = 0; i < map.diplomacy().dealItemCount(deal); i++) {
                    long item = map.diplomacy().dealItem(deal, i);
                    if (DealRules.kind(item) == kind && (target == MapSnapshot.NONE || DealRules.arg(item) == target)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private ForeignPage.View foreignView(MapSnapshot map, int player) {
        // Рассаживает по кругу игрока и знакомых ему живых игроков по порядку номеров.
        int[] seats = new int[ForeignPage.SLOTS];
        java.util.Arrays.fill(seats, MapSnapshot.NONE);
        seats[0] = player;
        int slot = 1;
        int hidden = 0;
        for (int other = 0; other < map.playerCount(); other++) {
            if (other == player || !map.diplomacy().hasContact(player, other) || map.outcome().playerDefeated(other)) {
                continue;
            }
            if (slot < ForeignPage.SLOTS) {
                seats[slot++] = other;
            } else {
                hidden++;
            }
        }
        List<ForeignPage.Head> heads = new ArrayList<>();
        for (int i = 0; i < slot; i++) {
            int who = seats[i];
            int mood = who == player ? LeaderArt.HAPPY : map.diplomacy().atWar(player, who) ? LeaderArt.ANGRY : LeaderArt.NEUTRAL;
            heads.add(new ForeignPage.Head(who, leaders.label(map, who), mood, map.players().playerEra(who)));
        }
        int[][][] links = new int[2][ForeignPage.SLOTS][ForeignPage.SLOTS];
        boolean[][][] against = new boolean[2][ForeignPage.SLOTS][ForeignPage.SLOTS];
        DealRules.Kind[] joint = {DealRules.Kind.ALLIANCE, DealRules.Kind.EMBARGO};
        int[] paired = {ForeignPage.ALLIANCE, ForeignPage.EMBARGO};
        for (int a = 0; a < slot; a++) {
            for (int b = 0; b < slot; b++) {
                if (a == b) {
                    continue;
                }
                for (int tab = 0; tab < 2; tab++) {
                    for (int third = 0; third < map.playerCount(); third++) {
                        // Союз или эмбарго {@code a} с третьим против {@code b}.
                        if (third != seats[a] && third != seats[b] && dealt(map, seats[a], third, joint[tab], seats[b])) {
                            against[tab][a][b] = true;
                        }
                    }
                }
                if (b < a) {
                    continue;
                }
                int pa = seats[a];
                int pb = seats[b];
                boolean war = map.diplomacy().atWar(pa, pb);
                int treaties = 0;
                treaties |= war ? 1 << ForeignPage.WAR : 0;
                treaties |= !war && map.diplomacy().hasContact(pa, pb) ? 1 << ForeignPage.PEACE : 0;
                treaties |= map.diplomacy().mutualProtection(pa, pb) ? 1 << ForeignPage.PROTECTION : 0;
                treaties |= map.diplomacy().rightOfPassage(pa, pb) ? 1 << ForeignPage.PASSAGE : 0;
                treaties |= map.diplomacy().relationLocked(pa, pb) && !war ? 1 << ForeignPage.LOCKED : 0;
                treaties |= dealt(map, pa, pb, joint[0], MapSnapshot.NONE) ? 1 << paired[0] : 0;
                // Торгуют — идёт сделка с ресурсом или золотом за ход; могли бы — знакомы и не воюют.
                boolean active = dealt(map, pa, pb, DealRules.Kind.RESOURCE, MapSnapshot.NONE)
                        || dealt(map, pa, pb, DealRules.Kind.GOLD_PER_TURN, MapSnapshot.NONE);
                int trades = 0;
                trades |= active ? 1 << ForeignPage.ACTIVE : 0;
                trades |= !active && !war && map.diplomacy().hasContact(pa, pb) ? 1 << ForeignPage.POTENTIAL : 0;
                trades |= dealt(map, pa, pb, joint[1], MapSnapshot.NONE) ? 1 << paired[1] : 0;
                links[0][a][b] = treaties;
                links[1][a][b] = trades;
            }
        }
        return new ForeignPage.View(heads, hidden, links, against);
    }

    /** Чужой игрок по порядку, не считая {@code player}: номер игрока или {@link MapSnapshot#NONE}. */
    private static int otherPlayer(MapSnapshot map, int player, int row) {
        for (int other = 0; other < map.playerCount(); other++) {
            if (other != player && row-- == 0) {
                return other;
            }
        }
        return MapSnapshot.NONE;
    }

    /** Грубая сила армии для реплики советника: сумма атаки и защиты всех юнитов. */
    private static int armyStrength(MapSnapshot map, int owner) {
        int strength = 0;
        for (int unit = 0; unit < map.units().unitSlots(); unit++) {
            if (map.units().unitExists(unit) && map.units().unitOwner(unit) == owner) {
                strength += map.units().unitDef(unit).attack() + map.units().unitDef(unit).defense();
            }
        }
        return strength;
    }

    private static MilitaryPage.Unit armyUnit(MapSnapshot map, int unit) {
        var grid = map.grid();
        int tile = map.units().unitTile(unit);
        return new MilitaryPage.Unit(unit, map.units().unitDef(unit).id(), map.units().unitOwner(unit),
                (grid.x(tile) + 0.5f) / grid.width(), 1 - (grid.y(tile) + 0.5f) / grid.height());
    }

    private MilitaryPage.Side militarySide(MapSnapshot map, int owner) {
        if (owner == MapSnapshot.NONE) {
            return null;
        }
        List<MilitaryPage.Unit> all = new ArrayList<>();
        List<List<MilitaryPage.Unit>> byType = new ArrayList<>();
        for (int type = 0; type < map.units().unitTypes().size(); type++) {
            byType.add(new ArrayList<>());
        }
        for (int unit = 0; unit < map.units().unitSlots(); unit++) {
            if (map.units().unitExists(unit) && map.units().unitOwner(unit) == owner) {
                MilitaryPage.Unit entry = armyUnit(map, unit);
                all.add(entry);
                byType.get(map.units().unitTypeIndex(unit)).add(entry);
            }
        }
        List<MilitaryPage.TypeLine> types = new ArrayList<>();
        for (int type = 0; type < byType.size(); type++) {
            if (!byType.get(type).isEmpty()) {
                String id = map.units().unitTypes().get(type).id();
                types.add(new MilitaryPage.TypeLine(id, UnitNames.display(id), byType.get(type)));
            }
        }
        List<MilitaryPage.CityLine> cities = new ArrayList<>();
        for (int city = 0; city < map.cities().cityCount(); city++) {
            if (map.cities().cityOwner(city) != owner) {
                continue;
            }
            List<MilitaryPage.Unit> garrison = new ArrayList<>();
            for (int unit = map.units().firstUnitAt(map.cities().cityTile(city)); unit != MapSnapshot.NONE; unit = map.units().nextUnit(unit)) {
                garrison.add(armyUnit(map, unit));
            }
            // Справа — военный юнит, который город строит, и через сколько ходов достроит.
            int build = map.cities().cityBuild(city);
            int turns = map.cities().cityBuildTurns(city);
            boolean military = build != MapSnapshot.NONE
                    && (map.units().unitTypes().get(build).attack() > 0 || map.units().unitTypes().get(build).defense() > 0);
            cities.add(new MilitaryPage.CityLine(city, map.cities().cityName(city), garrison,
                    military ? map.units().unitTypes().get(build).id() : "", owner,
                    military ? (turns < 0 ? "never" : turns + (turns == 1 ? " turn" : " turns")) : ""));
        }
        return new MilitaryPage.Side(owner, cities, types, all);
    }

    private MilitaryPage.View militaryView(MapSnapshot map, int player) {
        int total = 0;
        for (int unit = 0; unit < map.units().unitSlots(); unit++) {
            total += map.units().unitExists(unit) && map.units().unitOwner(unit) == player ? 1 : 0;
        }
        List<String> counters = List.of("Total Units", Integer.toString(total), "Allowed Units", "no limit",
                "Army Support Cost", "0 gold/turn");
        List<MilitaryPage.Civ> civs = new ArrayList<>();
        for (int other = 0; other < map.playerCount(); other++) {
            if (other != player) {
                civs.add(new MilitaryPage.Civ(other, map.players().playerName(other)));
            }
        }
        // Дипломатии нет: все чужие — враги, как и у внешнего советника.
        return new MilitaryPage.View("The Army of " + map.players().playerName(player),
                rival == MapSnapshot.NONE ? "No other civilizations" : "The Army of " + map.players().playerName(rival), counters,
                militarySide(map, player), militarySide(map, rival), rival != MapSnapshot.NONE, civs,
                rival == MapSnapshot.NONE ? "" : map.players().playerName(rival));
    }

    /** Сколько культуры за ход дают городу его чудеса, великие и малые. */
    private static int wonderCulture(MapSnapshot map, int city) {
        int sum = 0;
        for (int building = 0; building < map.cities().buildings().size(); building++) {
            var def = map.cities().buildings().get(building);
            if (def.kind() != BuildingDef.Kind.IMPROVEMENT && map.cities().cityHasBuilding(city, building)) {
                sum += def.culture();
            }
        }
        return sum;
    }

    private CulturePage.View cultureView(MapSnapshot map, int player) {
        List<CulturePage.City> cities = new ArrayList<>();
        int total = 0;
        for (int city = 0; city < map.cities().cityCount(); city++) {
            if (map.cities().cityOwner(city) != player) {
                continue;
            }
            total += map.cities().cityCulture(city);
            List<CulturePage.Building> buildings = new ArrayList<>();
            for (int building = 0; building < map.cities().buildings().size(); building++) {
                if (map.cities().cityHasBuilding(city, building)) {
                    var def = map.cities().buildings().get(building);
                    buildings.add(new CulturePage.Building(def.name(), def.culture() > 0 ? "+" + def.culture() : "",
                            def.kind() != BuildingDef.Kind.IMPROVEMENT));
                }
            }
            int wonders = wonderCulture(map, city);
            cities.add(new CulturePage.City(city, map.cities().cityName(city), map.cities().cityCulture(city),
                    map.cities().cityBorderLevel(city) + 1, map.cities().cityCultureGain(city), map.cities().cityCultureGain(city) - wonders,
                    wonders, buildings));
        }
        // Летосчисления в игре нет: вместо даты — номер хода.
        return new CulturePage.View(String.valueOf(total), "Current Date: Turn " + map.turn(), cities);
    }

    List<UiAction> update(FrameInput input, int screenWidth, int screenHeight, MapSnapshot map, int player) {
        if (!screen.isOpen()) {
            return List.of();
        }
        refresh(map, player);
        return screen.update(input, screenWidth, screenHeight);
    }

    void paint(Render render, int screenWidth, int screenHeight, int mouseX, int mouseYDown, MapSnapshot map, int player) {
        if (!screen.isOpen()) {
            return;
        }
        refresh(map, player);
        screen.paint(render, screenWidth, screenHeight, mouseX, mouseYDown);
    }
}
