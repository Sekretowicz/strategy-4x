package dev.game4x.assets.civ3;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * {@code Text/script.txt}: описания всплывающих окон оригинала. Запись — строка {@code #ИМЯ}
 * заглавными и под ней управляющие строки ({@code #слово} строчными) вперемешку с текстом:
 *
 * <pre>
 * #HURRY_CANNOT
 * #advisor Domestic Sad
 * We cannot hurry $IMPROVEMENT_WONDER_OR_UNIT0.
 *
 * #CHANGEMOBILIZATION
 * #xs 400
 * Set mobilization level to...
 * #itemlist
 * Normalcy
 * War-Time
 * </pre>
 *
 * <p>Разбираются {@code #advisor} (советник и его настроение), {@code #caption}, {@code #xs}
 * (ширина), {@code #text}, {@code #itemlist}, {@code #itemindex}, {@code #active},
 * {@code #popup_center}; остальное ({@code #wave}, {@code #map_center}, {@code #listbox},
 * {@code #button}...) пропускается. Строка текста продолжает предыдущую, если не начинается
 * с {@code ^}; {@code ^^} — строка по центру.
 *
 * <p>Файл берётся один — первый найденный по порядку поиска.
 */
public final class Civ3Script {

    /** {@code $LINK<показанное=ключ цивилопедии>}: остаётся показанное. */
    private static final Pattern LINK = Pattern.compile("\\$LINK<([^=>]*)(=[^>]*)?>");
    /** {@code $<3:has:have>}: формы по числу и роду строки 3; в английском берётся первая. */
    private static final Pattern FORMS = Pattern.compile("\\$<([A-Za-z#]?)(\\d+):([^:>]*)(?::([^>]*))?>");
    /** Значение с именем: {@code NUM0=26} подставляется только в {@code $NUM0}. */
    private static final Pattern NAMED = Pattern.compile("[A-Z_]+\\d+=.*", Pattern.DOTALL);
    /** {@code $CITY1}: имя для читателя файла, значение — подстановка с этим номером. */
    private static final Pattern PLACEHOLDER = Pattern.compile("\\$[A-Za-z_]+(\\d+)");

    /**
     * Описание окна.
     *
     * @param advisor  советник строчными ({@code domestic}, {@code cultural}...) или пусто
     * @param mood     его настроение строчными ({@code happy}, {@code sad}, {@code angry},
     *                 {@code surprised}) или пусто
     * @param caption  заголовок или пусто
     * @param width    значение {@code #xs} или 0, если ширина не задана
     * @param text     строки текста с подстановками как в файле (см. {@link #fill}); строка
     *                 по центру начинается с {@code ^}
     * @param items    пункты выбора
     * @param itemIds  что означает выбор пункта: обычно его номер, но {@code #itemindex} его меняет
     * @param active   пункт, выбранный при открытии
     * @param centered окно по центру экрана
     */
    public record Popup(String name, String advisor, String mood, String caption, int width, List<String> text,
                        List<String> items, List<Integer> itemIds, int active, boolean centered) {

        public Popup {
            text = List.copyOf(text);
            items = List.copyOf(items);
            itemIds = List.copyOf(itemIds);
        }
    }

    private final Map<String, Popup> popups = new TreeMap<>();

    private Civ3Script() {
    }

    /**
     * @param roots каталоги поиска по порядку, см. {@code Civ3Install.searchRoots()}
     * @return записи первого найденного файла; без файла — пустой набор
     */
    public static Civ3Script read(List<Path> roots) {
        for (Path from : roots) {
            Optional<Path> file = child(from, "Text").flatMap(text -> child(text, "script.txt"));
            if (file.isPresent()) {
                try {
                    return parse(Files.readAllLines(file.get(), StandardCharsets.ISO_8859_1));
                } catch (IOException e) {
                    throw new UncheckedIOException("Cannot read " + file.get(), e);
                }
            }
        }
        return new Civ3Script();
    }

    public static Civ3Script parse(List<String> lines) {
        Civ3Script script = new Civ3Script();
        Entry entry = null;
        for (String raw : lines) {
            String line = raw.strip();
            if (line.startsWith(";")) {
                continue;
            }
            if (line.startsWith("#") && line.length() > 1 && Character.isUpperCase(line.charAt(1))) {
                script.add(entry);
                entry = new Entry(line.substring(1).strip());
            } else if (entry != null && line.startsWith("#")) {
                entry.control(line.substring(1));
            } else if (entry != null && !line.isEmpty()) {
                entry.line(line);
            }
        }
        script.add(entry);
        return script;
    }

    private void add(Entry entry) {
        if (entry != null) {
            // Повтор имени в файле не переопределяет запись: игра берёт первую.
            popups.putIfAbsent(entry.name.toUpperCase(Locale.ROOT), entry.build());
        }
    }

    /** @param name имя записи без решётки, регистр не важен */
    public Optional<Popup> popup(String name) {
        return Optional.ofNullable(popups.get(name.toUpperCase(Locale.ROOT)));
    }

    public int size() {
        return popups.size();
    }

    /**
     * Подставляет значения в строку окна: {@code $CITY1} — {@code args[1]} (без значения остаётся
     * как есть), от {@code $LINK<текст=ключ>} остаётся текст, от {@code $<0:has:have>} — первая форма.
     * В одной записи под одним номером бывают разные значения ({@code $RULER_TITLE0} и {@code $NUM0}):
     * значение вида {@code NUM0=26} подставляется только в заполнитель с этим именем. Число в
     * {@code $<#0:is:are>} выбирает форму: единица — первую, иначе вторую.
     */
    public static String fill(String line, String... args) {
        String linked = LINK.matcher(line).replaceAll("$1");
        Matcher forms = FORMS.matcher(linked);
        StringBuilder formed = new StringBuilder();
        while (forms.find()) {
            String count = value("NUM" + forms.group(2), Integer.parseInt(forms.group(2)), args);
            boolean plural = forms.group(1).equals("#") && forms.group(4) != null && count != null
                    && count.matches("-?\\d+") && Integer.parseInt(count) != 1;
            forms.appendReplacement(formed, Matcher.quoteReplacement(plural ? forms.group(4) : forms.group(3)));
        }
        Matcher matcher = PLACEHOLDER.matcher(forms.appendTail(formed).toString());
        StringBuilder filled = new StringBuilder();
        while (matcher.find()) {
            String name = matcher.group().substring(1);
            String value = value(name, Integer.parseInt(matcher.group(1)), args);
            matcher.appendReplacement(filled, Matcher.quoteReplacement(value != null ? value : matcher.group()));
        }
        return matcher.appendTail(filled).toString();
    }

    /** Значение заполнителя: с его именем ({@code NUM0=26}), иначе по номеру среди значений без имени. */
    private static String value(String name, int index, String... args) {
        for (String arg : args) {
            if (arg.startsWith(name + "=")) {
                return arg.substring(name.length() + 1);
            }
        }
        return index < args.length && !NAMED.matcher(args[index]).matches() ? args[index] : null;
    }

    /** Строка без разметки: {@code {жирный}} и {@code [курсив]} остаются простым текстом. */
    public static String plain(String line) {
        return line.replaceAll("[{}\\[\\]]", "");
    }

    /** Запись, пока её строки ещё читаются. */
    private static final class Entry {
        final String name;
        String advisor = "";
        String mood = "";
        String caption = "";
        int width;
        final List<String> text = new ArrayList<>();
        final List<String> items = new ArrayList<>();
        final List<Integer> itemIds = new ArrayList<>();
        int nextItemId;
        int active;
        boolean centered;
        boolean inItems;

        Entry(String name) {
            this.name = name;
        }

        void control(String control) {
            int space = control.indexOf(' ');
            String word = (space < 0 ? control : control.substring(0, space)).toLowerCase(Locale.ROOT);
            String value = space < 0 ? "" : control.substring(space + 1).strip();
            switch (word) {
                case "advisor" -> {
                    // «#advisor Domestic Sad», «#advisor Domestic», а бывает и одно настроение: «#advisor Sad».
                    for (String part : value.toLowerCase(Locale.ROOT).split("\\s+")) {
                        switch (part) {
                            case "happy", "sad", "angry", "surprised" -> mood = part;
                            case "angy" -> mood = "angry";
                            case "" -> { }
                            default -> advisor = part;
                        }
                    }
                }
                case "caption" -> caption = value;
                case "xs" -> width = number(value, 0);
                case "text" -> inItems = false;
                case "itemlist" -> inItems = true;
                case "itemindex" -> nextItemId = number(value, nextItemId);
                case "active" -> active = number(value, 0);
                case "popup_center" -> centered = true;
                default -> { }
            }
        }

        void line(String line) {
            if (inItems) {
                items.add(line);
                itemIds.add(nextItemId++);
            } else if (line.startsWith("^")) {
                text.add(line.substring(1));
            } else if (text.isEmpty()) {
                text.add(line);
            } else {
                int last = text.size() - 1;
                text.set(last, text.get(last).isEmpty() ? line : text.get(last) + " " + line);
            }
        }

        Popup build() {
            return new Popup(name, advisor, mood, caption, width, text, items, itemIds, active, centered);
        }

        private static int number(String value, int otherwise) {
            try {
                return Integer.parseInt(value);
            } catch (NumberFormatException e) {
                return otherwise;
            }
        }
    }

    /** Имя на диске и в коде расходится регистром. */
    private static Optional<Path> child(Path directory, String name) {
        if (!Files.isDirectory(directory)) {
            return Optional.empty();
        }
        try (Stream<Path> children = Files.list(directory)) {
            return children.filter(path -> path.getFileName().toString().equalsIgnoreCase(name)).sorted().findFirst();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot list " + directory, e);
        }
    }
}
