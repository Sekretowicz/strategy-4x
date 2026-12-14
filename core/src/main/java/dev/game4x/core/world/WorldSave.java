package dev.game4x.core.world;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInput;
import java.io.DataInputStream;
import java.io.DataOutput;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Сохранение состояния партии: всё изменяемое в {@link World} и снятый с карты покров.
 *
 * <p>Сохраняется состояние, а не определения: загрузка кладёт его поверх мира, который клиент построил заново из
 * тех же правил и карты (у партии по спеке — из спеки и seed), и проверяет, что мир тот же: число игроков, клеток,
 * типов, длины массивов и карта под покровом. Поля пишутся по имени все, кроме {@code static} и {@code transient}
 * ({@code transient} у {@code World} — то, что конструктор выводит из правил и карты, и рабочая память). Новое поле
 * состояния поэтому сохраняется само, а поле, которого нет в файле (сохранение старше кода), остаётся как в новом
 * мире и попадает в {@link Loaded#missing}. Типы полей — примитивы, их массивы, {@code String}, {@code String[]},
 * {@code int[][]}, {@code long[][]}; другое поле без {@code transient} — ошибка при сохранении: решить, что с ним.
 *
 * <p>Отражение здесь допустимо: это граница, не горячий цикл. Поля обходятся по имени — файл не зависит от
 * порядка объявления.
 */
public final class WorldSave {

    private static final int MAGIC = 0x53345857; // "S4XW"
    /**
     * Версия формата. 1 — поля {@code World} плоско, по именам; 2 — поля вынесенных состояний ({@code cities.cityTile},
     * {@code units.unitOwner}...) лежат под именем состояния. Читаются все версии от 1: имя из старой версии
     * приводится к нынешнему в {@link #migrate}. Новое переименование или перенос поля — новая версия и новое
     * правило там же; образец каждой версии лежит в {@code playtest/saves/formats} (тест «старое сохранение грузится»).
     */
    private static final int VERSION = 2;
    /** Запись карты в файле: клетки без покрова битами. Имя не может совпасть с полем: в нём точка. */
    private static final String COVER = "map.cover";
    /** Отпечаток карты под покровом: грунт, высота, признаки, ресурсы клеток. */
    private static final String MAP = "map.print";

    private static final byte INT = 1;
    private static final byte LONG = 2;
    private static final byte SHORT = 3;
    private static final byte BYTE = 4;
    private static final byte BOOLEAN = 5;
    private static final byte INTS = 6;
    private static final byte LONGS = 7;
    private static final byte SHORTS = 8;
    private static final byte BYTES = 9;
    private static final byte BOOLEANS = 10;
    private static final byte STRINGS = 11;
    private static final byte INT_ROWS = 12;
    private static final byte LONG_ROWS = 13;
    private static final byte STRING = 14;

    /**
     * Итог загрузки.
     *
     * @param missing поля мира, которых нет в файле: сохранение старше кода, они остались как в новом мире
     * @param unknown записи файла, которых нет в мире: поле убрано из кода, запись пропущена
     */
    public record Loaded(List<String> missing, List<String> unknown) {

        public Loaded {
            missing = List.copyOf(missing);
            unknown = List.copyOf(unknown);
        }
    }

    /** Сохранение не от этой партии или повреждено. */
    public static final class Mismatch extends RuntimeException {

        public Mismatch(String message) {
            super(message);
        }
    }

    private WorldSave() {
    }

    /** Сохраняет мир в файл (сжатый). */
    public static void save(World world, Path file) throws IOException {
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(
                new GZIPOutputStream(Files.newOutputStream(file))))) {
            write(world, out);
        }
    }

    /** Кладёт сохранённое в файле {@link #save} поверх мира той же партии. */
    public static Loaded load(World world, Path file) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(
                new GZIPInputStream(Files.newInputStream(file))))) {
            return read(world, in);
        }
    }

    /** Пишет состояние мира в поток; читает его {@link #read}. Поток не закрывается. */
    public static void write(World world, DataOutput out) throws IOException {
        List<Saved> fields = savedFields(world);
        out.writeInt(MAGIC);
        out.writeInt(VERSION);
        out.writeInt(fields.size() + 2);
        out.writeUTF(MAP);
        out.writeByte(LONG);
        out.writeLong(mapPrint(world.map()));
        WorldMap map = world.map();
        int tiles = map.grid().tileCount();
        long[] bare = new long[(tiles + 63) >>> 6];
        for (int tile = 0; tile < tiles; tile++) {
            if (map.coverIndex(tile) == WorldMap.NO_TYPE) {
                bare[tile >>> 6] |= 1L << tile;
            }
        }
        out.writeUTF(COVER);
        out.writeByte(LONGS);
        writeLongs(out, bare);
        for (Saved saved : fields) {
            byte tag = tagOf(saved.field());
            out.writeUTF(saved.name());
            out.writeByte(tag);
            writeValue(out, tag, get(saved.field(), saved.holder()));
        }
    }

    /**
     * Кладёт состояние из потока поверх мира, построенного заново из тех же правил и карты.
     *
     * @throws Mismatch файл не от этой партии: другое число игроков или клеток, другая карта, другие длины массивов
     */
    public static Loaded read(World world, DataInput in) throws IOException {
        if (in.readInt() != MAGIC) {
            throw new Mismatch("Not a saved game");
        }
        int version = in.readInt();
        if (version < 1 || version > VERSION) {
            throw new Mismatch("Saved game version " + version + ", this code reads 1 to " + VERSION);
        }
        TreeMap<String, Saved> byName = new TreeMap<>();
        for (Saved saved : savedFields(world)) {
            byName.put(saved.name(), saved);
        }
        java.util.Map<String, String> moved = movedFields(byName.keySet());
        List<String> unknown = new ArrayList<>();
        long[] bare = null;
        int count = in.readInt();
        for (int entry = 0; entry < count; entry++) {
            String name = migrate(version, in.readUTF(), byName.keySet(), moved);
            byte tag = in.readByte();
            Object value = readValue(in, tag);
            if (name.equals(MAP)) {
                if ((Long) value != mapPrint(world.map())) {
                    throw new Mismatch("The map differs from the saved one (has the map generator changed?)");
                }
                continue;
            }
            if (name.equals(COVER)) {
                bare = (long[]) value;
                continue;
            }
            // Что осталось в byName к концу — полей, которых в файле нет.
            Saved saved = byName.remove(name);
            if (saved == null) {
                unknown.add(name);
                continue;
            }
            if (tagOf(saved.field()) != tag) {
                throw new Mismatch("Field " + name + " has another type in the save");
            }
            put(saved.field(), saved.holder(), value);
        }
        if (bare != null) {
            WorldMap map = world.map();
            int tiles = map.grid().tileCount();
            if (bare.length != (tiles + 63) >>> 6) {
                throw new Mismatch("The save has another number of tiles");
            }
            for (int tile = 0; tile < tiles; tile++) {
                boolean cleared = (bare[tile >>> 6] & (1L << tile)) != 0;
                boolean hasCover = map.coverIndex(tile) != WorldMap.NO_TYPE;
                if (cleared && hasCover) {
                    // Покров снят рабочими; tileHeight и обзор уже сохранены таким, какими стали.
                    map.clearCover(tile);
                } else if (!cleared && !hasCover) {
                    throw new Mismatch("Tile " + tile + " has cover in the save but not on the map");
                }
            }
        }
        return new Loaded(new ArrayList<>(byName.keySet()), unknown);
    }

    /**
     * Приводит имя записи старой версии к нынешнему. С версии 1 на 2 поля, которые теперь лежат во вложенных
     * состояниях, получили приставку: плоское имя, которого в мире нет, а во вложенном состоянии есть (и одно), —
     * это оно.
     */
    private static String migrate(int version, String name, java.util.Set<String> current,
                                  java.util.Map<String, String> moved) {
        if (version < 2 && !current.contains(name) && moved.containsKey(name)) {
            return moved.get(name);
        }
        return name;
    }

    /** Простое имя поля вложенного состояния → полное; неоднозначные имена (в двух состояниях) пропущены. */
    private static java.util.Map<String, String> movedFields(java.util.Set<String> current) {
        java.util.Map<String, String> moved = new TreeMap<>();
        java.util.Set<String> ambiguous = new java.util.TreeSet<>();
        for (String full : current) {
            int dot = full.indexOf('.');
            if (dot < 0) {
                continue;
            }
            String simple = full.substring(dot + 1);
            if (moved.put(simple, full) != null) {
                ambiguous.add(simple);
            }
        }
        moved.keySet().removeAll(ambiguous);
        return moved;
    }

    /**
     * Сохраняемое поле: само поле, объект, в котором оно лежит (мир или его вложенное состояние), и имя в файле — у
     * состояния с приставкой «состояние.».
     */
    private record Saved(String name, Object holder, Field field) {
    }

    /** Поля мира и его состояний ({@code VictoryState}...), которые сохраняются, по имени. */
    private static List<Saved> savedFields(World world) {
        List<Saved> fields = new ArrayList<>();
        for (Field field : World.class.getDeclaredFields()) {
            int modifiers = field.getModifiers();
            if (Modifier.isStatic(modifiers) || Modifier.isTransient(modifiers)) {
                continue;
            }
            field.setAccessible(true);
            if (field.getType().getSimpleName().endsWith("State")) {
                Object state = get(field, world);
                for (Field inner : state.getClass().getDeclaredFields()) {
                    int innerModifiers = inner.getModifiers();
                    if (!Modifier.isStatic(innerModifiers) && !Modifier.isTransient(innerModifiers)) {
                        inner.setAccessible(true);
                        fields.add(new Saved(field.getName() + "." + inner.getName(), state, inner));
                    }
                }
            } else {
                fields.add(new Saved(field.getName(), world, field));
            }
        }
        fields.sort(Comparator.comparing(Saved::name));
        return fields;
    }

    private static byte tagOf(Field field) {
        Class<?> type = field.getType();
        if (type == int.class) {
            return INT;
        } else if (type == long.class) {
            return LONG;
        } else if (type == short.class) {
            return SHORT;
        } else if (type == byte.class) {
            return BYTE;
        } else if (type == boolean.class) {
            return BOOLEAN;
        } else if (type == int[].class) {
            return INTS;
        } else if (type == long[].class) {
            return LONGS;
        } else if (type == short[].class) {
            return SHORTS;
        } else if (type == byte[].class) {
            return BYTES;
        } else if (type == boolean[].class) {
            return BOOLEANS;
        } else if (type == String[].class) {
            return STRINGS;
        } else if (type == int[][].class) {
            return INT_ROWS;
        } else if (type == long[][].class) {
            return LONG_ROWS;
        } else if (type == String.class) {
            return STRING;
        }
        throw new IllegalStateException("World." + field.getName() + " of type " + type.getSimpleName()
                + " cannot be saved: mark it transient if the constructor derives it, or save it another way");
    }

    private static Object get(Field field, Object holder) {
        try {
            return field.get(holder);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Ставит сохранённое значение. У неизменяемого поля примитив должен совпасть (это проверка, что партия та
     * же), массив — по длине, и тогда переписывается содержимое; изменяемое поле получает массив из файла.
     */
    private static void put(Field field, Object world, Object value) {
        boolean fixed = Modifier.isFinal(field.getModifiers());
        Object current = get(field, world);
        if (!fixed) {
            try {
                field.set(world, value);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
            return;
        }
        if (current == null || value == null) {
            if (current != value) {
                throw new Mismatch("Field " + field.getName() + " is empty on one side only");
            }
        } else if (!current.getClass().isArray()) {
            if (!current.equals(value)) {
                throw new Mismatch("This is another game: " + field.getName() + " is " + value + " in the save, "
                        + current + " here");
            }
        } else {
            int length = java.lang.reflect.Array.getLength(current);
            if (length != java.lang.reflect.Array.getLength(value)) {
                throw new Mismatch("This is another game: " + field.getName() + " has "
                        + java.lang.reflect.Array.getLength(value) + " entries in the save, " + length + " here");
            }
            System.arraycopy(value, 0, current, 0, length);
        }
    }

    private static void writeValue(DataOutput out, byte tag, Object value) throws IOException {
        switch (tag) {
            case INT -> out.writeInt((Integer) value);
            case LONG -> out.writeLong((Long) value);
            case SHORT -> out.writeShort((Short) value);
            case BYTE -> out.writeByte((Byte) value);
            case BOOLEAN -> out.writeBoolean((Boolean) value);
            case INTS -> writeInts(out, (int[]) value);
            case LONGS -> writeLongs(out, (long[]) value);
            case SHORTS -> {
                short[] array = (short[]) value;
                out.writeInt(array == null ? -1 : array.length);
                for (int i = 0; array != null && i < array.length; i++) {
                    out.writeShort(array[i]);
                }
            }
            case BYTES -> {
                byte[] array = (byte[]) value;
                out.writeInt(array == null ? -1 : array.length);
                if (array != null) {
                    out.write(array);
                }
            }
            case BOOLEANS -> {
                boolean[] array = (boolean[]) value;
                out.writeInt(array == null ? -1 : array.length);
                for (int i = 0; array != null && i < array.length; i++) {
                    out.writeBoolean(array[i]);
                }
            }
            case STRINGS -> {
                String[] array = (String[]) value;
                out.writeInt(array == null ? -1 : array.length);
                for (int i = 0; array != null && i < array.length; i++) {
                    writeString(out, array[i]);
                }
            }
            case INT_ROWS -> {
                int[][] rows = (int[][]) value;
                out.writeInt(rows == null ? -1 : rows.length);
                for (int i = 0; rows != null && i < rows.length; i++) {
                    writeInts(out, rows[i]);
                }
            }
            case LONG_ROWS -> {
                long[][] rows = (long[][]) value;
                out.writeInt(rows == null ? -1 : rows.length);
                for (int i = 0; rows != null && i < rows.length; i++) {
                    writeLongs(out, rows[i]);
                }
            }
            case STRING -> writeString(out, (String) value);
            default -> throw new IllegalStateException("Unknown tag " + tag);
        }
    }

    private static Object readValue(DataInput in, byte tag) throws IOException {
        return switch (tag) {
            case INT -> in.readInt();
            case LONG -> in.readLong();
            case SHORT -> in.readShort();
            case BYTE -> in.readByte();
            case BOOLEAN -> in.readBoolean();
            case INTS -> readInts(in);
            case LONGS -> readLongs(in);
            case SHORTS -> {
                int length = in.readInt();
                short[] array = length < 0 ? null : new short[length];
                for (int i = 0; i < length; i++) {
                    array[i] = in.readShort();
                }
                yield array;
            }
            case BYTES -> {
                int length = in.readInt();
                byte[] array = length < 0 ? null : new byte[length];
                if (array != null) {
                    in.readFully(array);
                }
                yield array;
            }
            case BOOLEANS -> {
                int length = in.readInt();
                boolean[] array = length < 0 ? null : new boolean[length];
                for (int i = 0; i < length; i++) {
                    array[i] = in.readBoolean();
                }
                yield array;
            }
            case STRINGS -> {
                int length = in.readInt();
                String[] array = length < 0 ? null : new String[length];
                for (int i = 0; i < length; i++) {
                    array[i] = readString(in);
                }
                yield array;
            }
            case INT_ROWS -> {
                int length = in.readInt();
                int[][] rows = length < 0 ? null : new int[length][];
                for (int i = 0; i < length; i++) {
                    rows[i] = readInts(in);
                }
                yield rows;
            }
            case LONG_ROWS -> {
                int length = in.readInt();
                long[][] rows = length < 0 ? null : new long[length][];
                for (int i = 0; i < length; i++) {
                    rows[i] = readLongs(in);
                }
                yield rows;
            }
            case STRING -> readString(in);
            default -> throw new Mismatch("Unknown entry type " + tag + " in the save");
        };
    }

    private static void writeInts(DataOutput out, int[] array) throws IOException {
        out.writeInt(array == null ? -1 : array.length);
        for (int i = 0; array != null && i < array.length; i++) {
            out.writeInt(array[i]);
        }
    }

    private static int[] readInts(DataInput in) throws IOException {
        int length = in.readInt();
        int[] array = length < 0 ? null : new int[length];
        for (int i = 0; i < length; i++) {
            array[i] = in.readInt();
        }
        return array;
    }

    private static void writeLongs(DataOutput out, long[] array) throws IOException {
        out.writeInt(array == null ? -1 : array.length);
        for (int i = 0; array != null && i < array.length; i++) {
            out.writeLong(array[i]);
        }
    }

    private static long[] readLongs(DataInput in) throws IOException {
        int length = in.readInt();
        long[] array = length < 0 ? null : new long[length];
        for (int i = 0; i < length; i++) {
            array[i] = in.readLong();
        }
        return array;
    }

    private static void writeString(DataOutput out, String value) throws IOException {
        out.writeBoolean(value != null);
        if (value != null) {
            out.writeUTF(value);
        }
    }

    private static String readString(DataInput in) throws IOException {
        return in.readBoolean() ? in.readUTF() : null;
    }

    /** Отпечаток того, что на карте не меняется: грунт, высота, признаки и ресурс каждой клетки. */
    private static long mapPrint(WorldMap map) {
        int tiles = map.grid().tileCount();
        long print = tiles;
        for (int tile = 0; tile < tiles; tile++) {
            print = print * 31 + map.groundIndex(tile);
            print = print * 31 + map.reliefIndex(tile);
            print = print * 31 + map.features(tile);
            print = print * 31 + map.resourceIndex(tile);
        }
        return print;
    }
}
