package dev.game4x.core.data;

/**
 * Уровень сложности (запись DIFF сценария Civ3: Chieftain … Sid).
 *
 * @param name            название уровня
 * @param contentCitizens сколько жителей города рождаются довольными (поле +64 записи)
 * @param costFactor      «cost factor» (+100): цена технологий делится на {@code min(costFactor, 10)}, а щиты
 *                        городов ИИ умножаются на {@code 10 / costFactor}; 10 (Regent) ничего не меняет
 * @param aiDefenders     лишние защитники ИИ при старте на город (+72); пока только читается
 * @param aiAttackers     лишние нападающие ИИ при старте (+76); пока только читается
 */
public record DifficultyDef(String name, int contentCitizens, int costFactor, int aiDefenders, int aiAttackers) {

    public DifficultyDef {
        name = name == null ? "" : name;
        costFactor = Math.max(1, costFactor);
        contentCitizens = Math.max(0, contentCitizens);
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
