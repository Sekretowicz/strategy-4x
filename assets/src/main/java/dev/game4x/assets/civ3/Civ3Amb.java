package dev.game4x.assets.civ3;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Звуковой сценарий Civ3 (файл AMB): несколько WAV и моменты, когда каждый должен прозвучать.
 * Внутри — блоки {@code kmap} с именами WAV и обычный MIDI: первая дорожка задаёт темп, остальные
 * — по одной на WAV, и нота в дорожке означает «сыграть».
 *
 * <p>Случайные сдвиги громкости и скорости, которые сценарий тоже умеет, не читаются.
 */
public final class Civ3Amb {

    /** Один звук сценария. */
    public record Entry(String wavName, float delaySeconds) {
    }

    private static final int DEFAULT_MICROS_PER_QUARTER = 500_000;

    private Civ3Amb() {
    }

    /** @return звуки по возрастанию задержки */
    public static List<Entry> decode(byte[] data) {
        int midi = indexOf(data, "MThd", 0);
        if (midi < 0) {
            throw new IllegalArgumentException("No MIDI part in AMB");
        }
        List<String> wavs = wavNames(data, midi);
        int ticksPerQuarter = u16be(data, midi + 12);
        int micros = DEFAULT_MICROS_PER_QUARTER;
        List<Integer> noteTicks = new ArrayList<>();
        int track = indexOf(data, "MTrk", midi);
        for (int number = 0; track >= 0; number++) {
            int end = track + 8 + i32be(data, track + 4);
            int[] found = scanTrack(data, track + 8, end);
            if (found[1] > 0) {
                micros = found[1];
            }
            // Нулевая дорожка — служебная; дорожка без ноты молчит.
            if (number > 0) {
                noteTicks.add(found[0]);
            }
            track = indexOf(data, "MTrk", end);
        }
        float secondsPerTick = ticksPerQuarter <= 0 ? 0 : micros / 1_000_000f / ticksPerQuarter;
        List<Entry> entries = new ArrayList<>();
        for (int i = 0; i < wavs.size(); i++) {
            int ticks = i < noteTicks.size() ? noteTicks.get(i) : 0;
            if (ticks >= 0 && !wavs.get(i).isEmpty()) {
                entries.add(new Entry(wavs.get(i), ticks * secondsPerTick));
            }
        }
        entries.sort(Comparator.comparingDouble(Entry::delaySeconds));
        return entries;
    }

    /** Имена WAV из блоков {@code kmap} по порядку; блок без имени даёт пустую строку, чтобы не сбить счёт. */
    private static List<String> wavNames(byte[] data, int limit) {
        List<String> names = new ArrayList<>();
        int kmap = indexOf(data, "kmap", 0);
        while (kmap >= 0 && kmap < limit) {
            int next = indexOf(data, "kmap", kmap + 4);
            int end = next >= 0 && next < limit ? next : limit;
            String name = "";
            for (int i = kmap; i + 4 <= end; i++) {
                if (data[i] == '.' && (data[i + 1] | 0x20) == 'w' && (data[i + 2] | 0x20) == 'a'
                        && (data[i + 3] | 0x20) == 'v') {
                    int start = i;
                    while (start > kmap && data[start - 1] >= 0x20 && data[start - 1] < 0x7F) {
                        start--;
                    }
                    name = new String(data, start, i + 4 - start, StandardCharsets.ISO_8859_1);
                    break;
                }
            }
            names.add(name);
            kmap = next;
        }
        return names;
    }

    /**
     * Проходит события дорожки MIDI.
     *
     * @return два числа: время первой ноты в тиках (-1 — нот нет) и темп в микросекундах на четверть (0 — не задан)
     */
    private static int[] scanTrack(byte[] data, int at, int end) {
        int time = 0;
        int firstNote = -1;
        int tempo = 0;
        int status = 0;
        while (at < end) {
            int delta = 0;
            int b;
            do {
                b = data[at++] & 0xFF;
                delta = delta << 7 | b & 0x7F;
            } while ((b & 0x80) != 0);
            time += delta;
            int first = data[at] & 0xFF;
            if (first == 0xFF) {
                int type = data[at + 1] & 0xFF;
                int length = data[at + 2] & 0xFF;
                if (type == 0x51 && length == 3) {
                    tempo = (data[at + 3] & 0xFF) << 16 | (data[at + 4] & 0xFF) << 8 | (data[at + 5] & 0xFF);
                }
                at += 3 + length;
                continue;
            }
            if (first == 0xF0 || first == 0xF7) {
                at += 2 + (data[at + 1] & 0xFF);
                continue;
            }
            // Обычное событие; без старшего бита — «бегущий статус»: команда та же, что у прошлого.
            if ((first & 0x80) != 0) {
                status = first;
                at++;
            }
            int kind = status & 0xF0;
            if (kind == 0x90 && firstNote < 0 && (data[at + 1] & 0xFF) > 0) {
                firstNote = time;
            }
            at += kind == 0xC0 || kind == 0xD0 ? 1 : 2;
        }
        return new int[] {firstNote, tempo};
    }

    private static int indexOf(byte[] data, String tag, int from) {
        outer:
        for (int i = Math.max(0, from); i + tag.length() <= data.length; i++) {
            for (int j = 0; j < tag.length(); j++) {
                if (data[i + j] != tag.charAt(j)) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }

    private static int u16be(byte[] data, int at) {
        return (data[at] & 0xFF) << 8 | (data[at + 1] & 0xFF);
    }

    private static int i32be(byte[] data, int at) {
        return u16be(data, at) << 16 | u16be(data, at + 2);
    }
}
