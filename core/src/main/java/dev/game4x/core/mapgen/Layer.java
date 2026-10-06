package dev.game4x.core.mapgen;

/**
 * Номера слоёв шума. У каждой величины свой слой, иначе, например, влажность повторяла бы высоту.
 * Фрактальный шум занимает три номера подряд, поэтому шаг — 10.
 */
final class Layer {

    static final int SHAPE = 0;
    static final int SHAPE_JITTER = 10;
    static final int INLAND_WATER = 20;
    static final int SEA_WIDTH = 30;
    static final int ELEVATION = 40;
    static final int RIDGE = 50;
    static final int TEMPERATURE = 60;
    static final int MOISTURE = 70;
    static final int VEGETATION = 80;
    static final int MARSH = 90;
    static final int RIDGE_FINE = 100;
    static final int RANGE_MASK = 110;
    static final int COAST = 120;
    static final int SHELF = 140;
    static final int PINE = 150;
    static final int RIVER = 160;
    static final int POLAR = 170;
    /** Ресурсы занимают номера от этого и дальше: по два на каждый тип ресурса. */
    static final int RESOURCE = 1000;

    private Layer() {
    }
}
