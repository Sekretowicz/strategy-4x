package dev.game4x.civ3render;

import dev.game4x.rendercommon.IsoProjection;
import dev.game4x.rendercommon.FallbackPainter;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.civ3.Civ3Flic;
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.assets.civ3.Civ3Palette;
import dev.game4x.assets.civ3.PcxImage;
import dev.game4x.assets.civ3.Civ3UnitArt;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.view.MapSnapshot;

import java.util.Map;
import java.util.Optional;

/**
 * Юниты на карте. Тип, у которого в установке Civ3 есть ролики, стоит спрайтом из них
 * ({@link Civ3UnitSprites}), в одежде цвета владельца; остальные — значком из листа
 * {@code Art/Units/units_32.pcx} (значки 32×32 в сетке с шагом 33) на подставке цвета владельца;
 * одежда на значке, как и в роликах, красится в цвет владельца отдельным слоем.
 * На клетке показывается один юнит — выбранный, если он там, иначе первый в стопке — и число
 * юнитов. Юнитов, занятых в сцене {@link UnitAnimator}, рисует он сам.
 */
public final class Civ3UnitRenderer implements Disposable {

    private static final int ICON = 32;
    private static final int PITCH = 33;
    private static final int COLUMNS = 14;
    private static final float DRAWN = 44;
    private static final float BASE_W = 46;
    private static final float BASE_H = 24;
    /** Высота одного деления полоски здоровья. */
    private static final float HP_STEP = 7;

    /**
     * Огоньки движения из {@code Art/interface/MovementLED.pcx}, 6×6 через 7 точек: зелёный — юнит
     * в этом ходу не ходил, жёлтый — ходил, но очки остались, красный — очков нет.
     */
    public static final int LED_SIZE = 6;
    private static final int LED_PITCH = 7;
    private static final int LED_FRESH = 0;
    private static final int LED_MOVED = 2;
    private static final int LED_SPENT = 4;

    private final Optional<Texture> texture;
    private final Optional<Texture> leds;
    /** Слой значков, нарисованный цветом цивилизации: рисуется поверх, умноженный на цвет игрока. */
    private final Optional<Texture> tint;
    private final IsoProjection iso;
    private final Civ3UnitSprites sprites;
    /** Номер значка по id типа юнита; тип без значка рисуется буквой. */
    private Map<String, Integer> icons = Map.of();
    /** Выбранного юнита отмечает курсор оригинала ({@link PathOverlay}), а не овал, который рисует код. */
    private boolean cursorSprite;

    /** Чьими глазами рисуются юниты: вне его обзора их не видно; {@link MapSnapshot#NONE} — видно всех. */
    private int viewer = MapSnapshot.NONE;

    public void setViewer(int viewer) {
        this.viewer = viewer;
    }

    public void setCursorSprite(boolean cursorSprite) {
        this.cursorSprite = cursorSprite;
    }

    public Civ3UnitRenderer(Optional<Civ3Install> civ3, IsoProjection iso, Civ3UnitSprites sprites) {
        this.sprites = sprites;
        Optional<PcxImage> sheet = civ3.flatMap(install -> install.pcx("Art/Units/units_32.pcx"));
        this.texture = sheet.map(Civ3Palette::withoutPlayerColor).map(Civ3TerrainRenderer::toTexture);
        this.tint = sheet.map(pcx -> Civ3Palette.playerColorLayer(pcx, sprites.whitePalette()))
                .map(Civ3TerrainRenderer::toTexture);
        this.leds = civ3.flatMap(install -> install.art("Art/interface/MovementLED.pcx"))
                .map(Civ3TerrainRenderer::toTexture);
        this.iso = iso;
    }

    /**
     * Огонёк движения юнита: левый нижний угол в координатах текущей проекции, {@code scale} — во
     * сколько раз крупнее родного размера.
     */
    /** Огонёк движения по состоянию: 0 не ходил, 1 ходил, но очки остались, 2 очков нет. */
    public void drawLedState(SpriteBatch batch, int state, float x, float y, float size) {
        int led = state <= 0 ? LED_FRESH : state == 1 ? LED_MOVED : LED_SPENT;
        leds.ifPresent(sheet -> batch.draw(sheet, x, y, size, size, 1 + led * LED_PITCH, 1, LED_SIZE, LED_SIZE, false, false));
    }

    public void drawLed(SpriteBatch batch, MapSnapshot map, int unit, float x, float y, float scale) {
        int moves = map.units().unitMoves(unit);
        int led = moves <= 0 ? LED_SPENT : moves < map.units().unitDef(unit).moves() * map.units().moveScale() ? LED_MOVED : LED_FRESH;
        leds.ifPresent(sheet -> batch.draw(sheet, x, y, LED_SIZE * scale, LED_SIZE * scale, 1 + led * LED_PITCH, 1,
                LED_SIZE, LED_SIZE, false, false));
    }

    public void setIcons(Map<String, Integer> icons) {
        this.icons = icons;
    }

    /**
     * Юнит, который показывается на клетке: выбранный, если стоит на ней, иначе первый в стопке. Занятых в
     * сценах рисует {@link UnitAnimator} — за клетку отвечает первый из остальных; с клетки, где бьётся один
     * из стопки, не рисуется никто.
     */
    private int shownUnit(MapSnapshot map, int tile, int selected, UnitAnimator animator) {
        if (animator.clears(tile) || !map.sight().visible(viewer, tile)) {
            return MapSnapshot.NONE;
        }
        if (map.units().unitExists(selected) && map.units().unitTile(selected) == tile && !animator.hides(selected)) {
            return selected;
        }
        int unit = map.units().firstUnitAt(tile);
        while (unit != MapSnapshot.NONE && animator.hides(unit)) {
            unit = map.units().nextUnit(unit);
        }
        return unit;
    }

    private static boolean visible(OrthographicCamera camera, float x, float y) {
        return Math.abs(x - camera.position.x) < camera.viewportWidth * camera.zoom / 2 + 128
                && Math.abs(y - camera.position.y) < camera.viewportHeight * camera.zoom / 2 + 128;
    }

    /**
     * Подставки под юнитами; вызывать между {@code shapes.begin(Filled)} и {@code end()}.
     *
     * @param blink доля от 0 до 1 для мигания выбранного юнита
     */
    /** Собственная графика проекта: рисует юниты, когда роликов и значков Civ3 нет. */
    private FallbackPainter proc;

    public void setProc(FallbackPainter proc) {
        this.proc = proc;
    }

    public void drawBases(ShapeRenderer shapes, OrthographicCamera camera, MapSnapshot map, Color[] playerColors,
                   int selected, float blink, float dx, float dy, UnitAnimator animator) {
        GridTopology grid = map.grid();
        for (int unit = 0; unit < map.units().unitSlots(); unit++) {
            if (!map.units().unitExists(unit) || shownUnit(map, map.units().unitTile(unit), selected, animator) != unit) {
                continue;
            }
            int tile = map.units().unitTile(unit);
            float cx = iso.worldX(grid.x(tile), grid.y(tile)) + dx;
            float cy = iso.worldY(grid.x(tile), grid.y(tile)) + dy;
            if (!visible(camera, cx, cy)) {
                continue;
            }
            if (unit == selected && !cursorSprite) {
                shapes.setColor(1, 1, 1, 0.45f + 0.55f * blink);
                shapes.ellipse(cx - BASE_W / 2 - 5, cy - BASE_H / 2 - 9, BASE_W + 10, BASE_H + 6);
            }
            // Спрайту подставка не нужна: владельца видно по одежде, как в оригинале.
            if (proc == null && sprites.clip(sprites.look(map.units().unitDef(unit).id(), map.units().unitOwner(unit)), Civ3UnitArt.DEFAULT) == null) {
                Color owner = playerColors[map.units().unitOwner(unit) % playerColors.length];
                shapes.setColor(0, 0, 0, 0.55f);
                shapes.ellipse(cx - BASE_W / 2 - 1, cy - BASE_H / 2 - 7, BASE_W + 2, BASE_H + 2);
                // Юнит, который в этом ходу уже сходил, стоит на потускневшей подставке.
                float light = map.units().unitMoves(unit) > 0 ? 1f : 0.55f;
                shapes.setColor(owner.r * light, owner.g * light, owner.b * light, 1);
                shapes.ellipse(cx - BASE_W / 2, cy - BASE_H / 2 - 6, BASE_W, BASE_H);
            }
            drawHealth(shapes, cx, cy, map.units().unitHitPoints(unit), map.units().unitMaxHitPoints(unit));
        }
    }

    /**
     * Полоска здоровья слева от юнита, как в Civ3: деление на очко, цвет — по доле уцелевшего.
     * Вызывать между {@code shapes.begin(Filled)} и {@code end()}.
     *
     * @param cx середина клетки, на которой стоит юнит
     */
    public static void drawHealth(ShapeRenderer shapes, float cx, float cy, int left, int full) {
        if (full <= 0) {
            // У гражданского юнита здоровья нет: над ним только огонёк движения.
            return;
        }
        float barX = cx - BASE_W / 2 - 7;
        float barY = cy - 2;
        shapes.setColor(0, 0, 0, 0.8f);
        shapes.rect(barX - 1, barY - 1, 6, full * HP_STEP + 1);
        if (left * 3 > full * 2) {
            shapes.setColor(0.2f, 0.85f, 0.2f, 1);
        } else if (left * 3 > full) {
            shapes.setColor(0.95f, 0.85f, 0.15f, 1);
        } else {
            shapes.setColor(0.9f, 0.2f, 0.15f, 1);
        }
        for (int point = 0; point < left; point++) {
            shapes.rect(barX, barY + point * HP_STEP, 4, HP_STEP - 1);
        }
    }

    /**
     * Сами юниты и число юнитов в стопке; вызывать между {@code batch.begin()} и {@code end()}.
     * Выбранный юнит переминается на месте, остальные стоят неподвижно.
     *
     * @param seconds время от запуска: по нему идёт ролик выбранного юнита
     */
    public void drawIcons(SpriteBatch batch, BitmapFont font, OrthographicCamera camera, MapSnapshot map,
                   Color[] playerColors, int selected, float seconds, float dx, float dy, UnitAnimator animator) {
        GridTopology grid = map.grid();
        for (int unit = 0; unit < map.units().unitSlots(); unit++) {
            if (!map.units().unitExists(unit) || shownUnit(map, map.units().unitTile(unit), selected, animator) != unit) {
                continue;
            }
            int tile = map.units().unitTile(unit);
            float cx = iso.worldX(grid.x(tile), grid.y(tile)) + dx;
            float cy = iso.worldY(grid.x(tile), grid.y(tile)) + dy;
            if (!visible(camera, cx, cy)) {
                continue;
            }
            Integer icon = icons.get(map.units().unitDef(unit).id());
            // Облик зависит от эпохи владельца: у рабочих и поселенцев новой эпохи свои ролики.
            String id = sprites.look(map.units().unitDef(unit).id(), map.units().unitOwner(unit));
            Civ3UnitSprites.Clip clip = sprites.clip(id, Civ3UnitArt.DEFAULT);
            // Рабочий за работой машет инструментом; остальные стоят, выбранный — переминается.
            Job job = map.units().unitJob(unit);
            Civ3UnitSprites.Clip working = job == null || clip == null ? null : sprites.clip(id, switch (job) {
                case ROAD, RAILROAD -> Civ3UnitArt.ROAD;
                case MINE -> Civ3UnitArt.MINE;
                case IRRIGATION -> Civ3UnitArt.IRRIGATE;
                case FORTRESS, COLONY, AIRFIELD -> Civ3UnitArt.FORTRESS;
            case CLEAR_FOREST -> Civ3UnitArt.FOREST;
            case CLEAR_WETLANDS -> Civ3UnitArt.JUNGLE;
            });
            // Укрепившийся замер в последнем кадре своего ролика «укрепиться».
            Civ3UnitSprites.Clip fortified = clip == null || map.units().unitOrder(unit) != UnitOrder.FORTIFY ? null
                    : sprites.clip(id, Civ3UnitArt.FORTIFY);
            if (working != null) {
                sprites.draw(batch, working, animator.facing(unit), seconds, true, cx, cy,
                        playerColors[map.units().unitOwner(unit) % playerColors.length], 1);
            } else if (fortified != null) {
                sprites.draw(batch, fortified, animator.facing(unit), 1000, false, cx, cy,
                        playerColors[map.units().unitOwner(unit) % playerColors.length], 1);
            } else if (clip != null) {
                sprites.draw(batch, clip, animator.facing(unit), unit == selected ? seconds : 0, true, cx, cy,
                        playerColors[map.units().unitOwner(unit) % playerColors.length], 1);
            } else if (texture.isPresent() && icon != null && icon >= 0
                    && (icon / COLUMNS + 1) * PITCH <= texture.get().getHeight()) {
                 drawSheetIcon(batch, icon, cx - DRAWN / 2, cy - 10, DRAWN,
                        playerColors[map.units().unitOwner(unit) % playerColors.length]);
            } else if (proc != null) {
                proc.drawUnit(batch, map.units().unitDef(unit).id(), playerColors[map.units().unitOwner(unit) % playerColors.length],
                        map.units().unitMoves(unit) <= 0, cx, cy + (map.cityAt(tile) != MapSnapshot.NONE ? 20 : 0));
            } else {
                font.setColor(Color.WHITE);
                font.draw(batch, id.substring(0, 1).toUpperCase(), cx - 4, cy + 6);
            }
            // Огонёк движения — над полоской здоровья (см. drawHealth).
            drawLed(batch, map, unit, cx - BASE_W / 2 - 8, cy - 2 + map.units().unitMaxHitPoints(unit) * HP_STEP + 1, 1);
            int stack = 0;
            for (int other = map.units().firstUnitAt(tile); other != MapSnapshot.NONE; other = map.units().nextUnit(other)) {
                stack += animator.hides(other) ? 0 : 1;
            }
            if (stack > 1) {
                font.setColor(Color.WHITE);
                font.draw(batch, Integer.toString(stack), cx + BASE_W / 2 - 6, cy - 2);
            }
        }
    }

    /**
     * Значок типа юнита в произвольном месте (в координатах текущей проекции): левый нижний угол
     * и размер стороны. Тип без значка рисуется первой буквой.
     *
     * @param owner цвет игрока, в который красится одежда на значке
     */
    public void drawIcon(SpriteBatch batch, BitmapFont font, String id, float x, float y, float size, Color owner) {
        Integer icon = icons.get(id);
        if (texture.isPresent() && icon != null && icon >= 0
                && (icon / COLUMNS + 1) * PITCH <= texture.get().getHeight()) {
            drawSheetIcon(batch, icon, x, y, size, owner);
        } else {
            font.setColor(Color.DARK_GRAY);
            font.draw(batch, id.substring(0, 1).toUpperCase(), x + size / 3, y + size * 0.7f);
            font.setColor(Color.WHITE);
        }
    }

    /**
     * Юнит в полный рост — стоп-кадр его ролика, как на кнопке производства оригинала: ноги приходятся
     * на ({@code cx}, {@code cy}).
     *
     * @param player владелец: от его эпохи зависит облик некоторых юнитов
     * @return {@code false}, если роликов у типа нет: вызывающий берёт значок
     */
    public boolean drawStanding(SpriteBatch batch, String id, int player, float cx, float cy, Color owner) {
        Civ3UnitSprites.Clip clip = sprites.clip(sprites.look(id, player), Civ3UnitArt.DEFAULT);
        if (clip == null) {
            return false;
        }
        sprites.draw(batch, clip, Civ3Flic.SOUTH_EAST, 0, false, cx, cy, owner, 1);
        return true;
    }

    private void drawSheetIcon(SpriteBatch batch, int icon, float x, float y, float size, Color owner) {
        int sourceX = 1 + icon % COLUMNS * PITCH;
        int sourceY = 1 + icon / COLUMNS * PITCH;
        batch.draw(texture.get(), x, y, size, size, sourceX, sourceY, ICON, ICON, false, false);
        batch.setColor(owner);
        batch.draw(tint.get(), x, y, size, size, sourceX, sourceY, ICON, ICON, false, false);
        batch.setColor(Color.WHITE);
    }

    @Override
    public void dispose() {
        tint.ifPresent(Texture::dispose);
        leds.ifPresent(Texture::dispose);
        texture.ifPresent(Texture::dispose);
    }
}
