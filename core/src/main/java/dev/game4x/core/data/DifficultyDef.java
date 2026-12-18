package dev.game4x.core.data;

/**
 * Уровень сложности (запись DIFF сценария Civ3: Chieftain … Sid).
 *
 * @param name            название уровня
 * @param contentCitizens сколько жителей города рождаются довольными (поле +64 записи)
 * @param costFactor      «cost factor» (+100): цена технологий делится на {@code min(costFactor, 10)}, а щиты
 *                        городов ИИ умножаются на {@code 10 / costFactor}; 10 (Regent) ничего не меняет
 * @param aiDefenders     сколько лишних сухопутных защитников получает ИИ при старте (+72)
 * @param aiAttackers     сколько лишних сухопутных нападающих (+76)
 * @param aiExtraStart1   сколько лишних копий «Start Unit 1» правил (в Conquests — поселенец) (+80)
 * @param aiExtraStart2   сколько лишних копий «Start Unit 2» (рабочий) (+84)
 */
public record DifficultyDef(String name, int contentCitizens, int costFactor, int aiDefenders, int aiAttackers,
                            int aiExtraStart1, int aiExtraStart2) {

    public DifficultyDef {
        name = name == null ? "" : name;
        costFactor = Math.max(1, costFactor);
        contentCitizens = Math.max(0, contentCitizens);
        aiDefenders = Math.max(0, aiDefenders);
        aiAttackers = Math.max(0, aiAttackers);
        aiExtraStart1 = Math.max(0, aiExtraStart1);
        aiExtraStart2 = Math.max(0, aiExtraStart2);
    }

    /** Цена технологии: доля от нормы в тысячных (1000 — норма). */
    public int researchCostPermille() {
        return 10_000 / Math.min(costFactor, 10);
    }

    /** Щиты города ИИ после поправки сложности. */
    public int aiShields(int shields) {
        return shields * 10 / costFactor;
    }
}
