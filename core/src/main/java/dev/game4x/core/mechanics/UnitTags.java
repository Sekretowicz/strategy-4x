package dev.game4x.core.mechanics;

import dev.game4x.core.diplomacy.AttitudeRules;
import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.path.MoveCost;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

/**
 * Метки типов юнитов (UnitDef.tags): стихия, основание города, строится, разорение, улучшение. Часть бывшего {@code UnitRules}.
 */
public final class UnitTags {

    /** Юнит ходит по воде, а не по суше. */
    public static final String TAG_SEA = UnitDef.TAG_SEA;

    /** Юнит летает: рельеф ему не мешает. */
    public static final String TAG_AIR = UnitDef.TAG_AIR;

    /** Юнит умеет основать город, исчезая при этом. */
    public static final String TAG_FOUNDS_CITY = "founds_city";

    /**
     * Юнита можно строить в городах. Пока технологий нет, метку ставит тот, кто готовит данные:
     * импорт Civ3 — тем, кому в оригинале не нужна технология. Появятся технологии — метку сменит
     * требование.
     */
    public static final String TAG_BUILDABLE = "buildable";

    /** Юнит умеет разорять улучшения клетки, на которой стоит. */
    public static final String TAG_PILLAGE = "pillage";

    /** Сухопутный юнит умеет нападать с борта корабля на сушу (морская пехота), см. {@link TransportRules}. */
    public static final String TAG_AMPHIBIOUS = "amphibious";

    /** Юнит умеет влиться в свой город жителями (сколько — его цена в жителях). */
    public static final String TAG_JOINS_CITY = "joins_city";

    /** Устаревший юнит можно улучшить до типа из его цепочки {@code upgradesTo} («Upgrade Unit» в Civ3). */
    public static final String TAG_UPGRADES = "upgrades";

    private UnitTags() {
    }
}
