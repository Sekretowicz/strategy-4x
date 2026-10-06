package dev.game4x.civ3;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Файл сценария Civ3 Conquests (.biq), разобранный на секции.
 *
 * <p>После заголовка в 736 байт идут секции: имя из четырёх букв, число записей, затем записи,
 * каждая с длиной в первых четырёх байтах. Разбор полей записей — дело вызывающего: здесь только
 * границы. Секции, которые никто не читает, просто лежат в файле и ничему не мешают.
 *
 * <p>Раскладка секций — по {@code QueryCiv3} из OpenCiv3 (MIT), см. THIRD_PARTY_NOTICES.md.
 */
public final class BiqFile {

    private static final Charset CIV3_CHARSET = Charset.forName("windows-1252");
    private static final int TITLE_OFFSET = 672;
    private static final int TITLE_LENGTH = 64;
    private static final int SECTIONS_START = 736;

    private final byte[] data;
    private final Map<String, List<Record>> sections = new LinkedHashMap<>();

    private BiqFile(byte[] data) {
        this.data = data;
        parseSections();
    }

    public static BiqFile read(Path file) {
        try {
            return parse(Files.readAllBytes(file));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + file, e);
        }
    }

    /** @param bytes содержимое файла, сжатое или уже распакованное */
    public static BiqFile parse(byte[] bytes) {
        byte[] data = PkwareDcl.looksCompressed(bytes) ? PkwareDcl.decompress(bytes) : bytes;
        if (data.length < SECTIONS_START || data[0] != 'B' || data[1] != 'I' || data[2] != 'C' || data[3] != 'X') {
            throw new IllegalArgumentException("Not a Civ3 Conquests BIQ file");
        }
        return new BiqFile(data);
    }

    public String title() {
        return string(TITLE_OFFSET, TITLE_LENGTH);
    }

    public boolean hasSection(String name) {
        return sections.containsKey(name);
    }

    /** Записи секции; пустой список, если секции в файле нет. */
    public List<Record> section(String name) {
        return sections.getOrDefault(name, List.of());
    }

    /** Имена секций в порядке следования в файле. */
    public List<String> sectionNames() {
        return List.copyOf(sections.keySet());
    }

    private void parseSections() {
        int offset = SECTIONS_START;
        while (offset + 8 <= data.length) {
            String name = sectionName(offset);
            int count = int32(offset + 4);
            offset += 8;
            List<Record> records = new ArrayList<>(Math.max(count, 0));
            if (name.equals("FLAV")) {
                // Единственная секция без длин записей: число групп, затем в каждой группе число
                // вкусов N и N записей по 264 + 4 * N байт.
                for (int group = 0; group < count; group++) {
                    int flavors = int32(offset);
                    offset += 4;
                    int size = 264 + 4 * flavors;
                    for (int i = 0; i < flavors; i++) {
                        records.add(record(name, offset, size));
                        offset += size;
                    }
                }
            } else {
                for (int i = 0; i < count; i++) {
                    int length = int32(offset);
                    records.add(record(name, offset + 4, length));
                    offset += 4 + length;
                }
            }
            sections.put(name, List.copyOf(records));
        }
    }

    private String sectionName(int offset) {
        for (int i = 0; i < 4; i++) {
            byte b = data[offset + i];
            if (b < 'A' || b > 'Z') {
                throw new IllegalArgumentException("Section header expected at offset " + offset);
            }
        }
        return new String(data, offset, 4, CIV3_CHARSET);
    }

    private Record record(String section, int offset, int length) {
        if (length < 0 || offset + length > data.length) {
            throw new IllegalArgumentException("Record of " + section + " at offset " + offset + " runs past end of file");
        }
        return new Record(offset, length);
    }

    private int int32(int offset) {
        if (offset + 4 > data.length) {
            throw new IllegalArgumentException("Unexpected end of file at offset " + offset);
        }
        return (data[offset] & 0xFF) | (data[offset + 1] & 0xFF) << 8
                | (data[offset + 2] & 0xFF) << 16 | (data[offset + 3] & 0xFF) << 24;
    }

    private String string(int offset, int maxLength) {
        int length = 0;
        while (length < maxLength && data[offset + length] != 0) {
            length++;
        }
        return new String(data, offset, length, CIV3_CHARSET);
    }

    /** Одна запись секции. Смещения отсчитываются от начала данных записи, после поля длины. */
    public final class Record {

        private final int start;
        private final int length;

        private Record(int start, int length) {
            this.start = start;
            this.length = length;
        }

        public int length() {
            return length;
        }

        public int u8(int offset) {
            check(offset, 1);
            return data[start + offset] & 0xFF;
        }

        public int int32(int offset) {
            check(offset, 4);
            return BiqFile.this.int32(start + offset);
        }

        /** Строка фиксированной ширины, обрезанная по первому нулю. */
        public String string(int offset, int maxLength) {
            check(offset, maxLength);
            return BiqFile.this.string(start + offset, maxLength);
        }

        private void check(int offset, int size) {
            if (offset < 0 || offset + size > length) {
                throw new IllegalArgumentException("Field at " + offset + " is outside the record of length " + length);
            }
        }
    }
}
