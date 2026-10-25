package dev.game4x.assets.civ3;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.Charset;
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

/**
 * {@code Text/diplomacy.txt}: реплики экрана переговоров оригинала. Запись — строка {@code #ИМЯ} заглавными,
 * под ней четыре управляющие строки и сами реплики:
 *
 * <pre>
 * ; $PLAYER0 = player's name
 * #AIPROPOSALRESPONSE
 * #civ 0
 * #power 0
 * #mood 1
 * #random 12
 * "Let us hear your idea..."
 * ...
 * </pre>
 *
 * <p>Реплики идут блоками: {@code #civ 1} — свой блок на цивилизацию (номер записи RACE, нулевой блок —
 * общий), {@code #power 1} — три блока по соотношению сил, {@code #mood 1} — три блока по отношению (от
 * дружелюбного к враждебному), {@code #random N} — N вариантов на выбор. Вложенность — в этом порядке:
 * цивилизация, сила, отношение, вариант; она снята с файла Conquests по числу строк записей и по смыслу
 * реплик, описания формата нет. Записи без управляющих строк ({@code #HEADINGS}, {@code #GOLD}) — просто списки.
 *
 * <p>Что значит подстановка ({@code $PLAYER0}, {@code $CIVADJ6}), сказано в комментариях перед записью
 * ({@code ; $CIVADJ6 = AI's people (NOUN)}): по ним она получает роль ({@link #OUR_LEADER} и другие), а
 * без комментария — по своему имени. Файл берётся один — первый найденный по порядку поиска.
 */
public final class Civ3Diplomacy {

    /** Отношение собеседника — блок реплик при {@code #mood 1}; так же, от слабого к сильному, — {@code #power 1}. */
    public static final int FRIENDLY = 0;
    public static final int NEUTRAL = 1;
    public static final int HOSTILE = 2;
    private static final int LEVELS = 3;

    /** Роли подстановок: игрок («наш») и собеседник («их»). */
    public static final String OUR_LEADER = "our.leader";
    public static final String OUR_CIV = "our.civ";
    public static final String OUR_ADJECTIVE = "our.adjective";
    public static final String OUR_NOUN = "our.noun";
    public static final String THEIR_LEADER = "their.leader";
    public static final String THEIR_CIV = "their.civ";
    public static final String THEIR_ADJECTIVE = "their.adjective";
    public static final String THEIR_NOUN = "their.noun";
    /** О чём речь: пункты сделки. */
    public static final String ITEMS = "items";
    /** Что предлагает собеседник, пришедший с обменом ({@code $TECH5}, {@code $LUXURY5}). */
    public static final String OFFERED = "offered";

    private static final Pattern VARIABLE = Pattern.compile("\\$([A-Za-z_]+)(\\d+)");
    private static final Pattern MEANING = Pattern.compile(";\\s*\\$([A-Za-z_]+\\d+)\\s*=\\s*(.*)");
    /** Файлы игры — в кодировке Windows: в ней набраны «умные» кавычки и тире. */
    private static final Charset CHARSET = Charset.forName("windows-1252");

    /**
     * Запись файла.
     *
     * @param random сколько вариантов реплики в блоке; 0 — запись-список без блоков
     * @param roles  роль подстановки по её имени с номером ({@code CIVADJ6})
     */
    public record Section(String name, boolean byCiv, boolean byPower, boolean byMood, int random, List<String> lines,
                          Map<String, String> roles) {

        public Section {
            lines = List.copyOf(lines);
            roles = Map.copyOf(roles);
        }

        /**
         * Реплика записи. Чего в записи нет (цивилизации, варианта), заменяется общим блоком или остатком
         * от деления, так что строка находится всегда, пока запись не пуста.
         *
         * @param civ     номер цивилизации собеседника в правилах (запись RACE)
         * @param power   соотношение сил, 0..2
         * @param mood    отношение собеседника, {@link #FRIENDLY}..{@link #HOSTILE}
         * @param variant какой из вариантов взять; берётся по модулю их числа
         */
        public Optional<String> line(int civ, int power, int mood, int variant) {
            if (lines.isEmpty()) {
                return Optional.empty();
            }
            int perMood = Math.max(1, random);
            int perPower = perMood * (byMood ? LEVELS : 1);
            int perCiv = perPower * (byPower ? LEVELS : 1);
            int civs = byCiv ? Math.max(1, lines.size() / perCiv) : 1;
            int index = (civ >= 0 && civ < civs ? civ : 0) * perCiv + (byPower ? clamp(power) : 0) * perPower
                    + (byMood ? clamp(mood) : 0) * perMood + Math.floorMod(variant, perMood);
            return Optional.of(lines.get(Math.floorMod(index, lines.size())));
        }

        private static int clamp(int level) {
            return Math.max(0, Math.min(LEVELS - 1, level));
        }
    }

    private final Map<String, Section> sections = new TreeMap<>();

    private Civ3Diplomacy() {
    }

    /**
     * @param roots каталоги поиска по порядку, см. {@code Civ3Install.searchRoots()}
     * @return записи первого найденного файла; без файла — пустой набор
     */
    public static Civ3Diplomacy read(List<Path> roots) {
        for (Path from : roots) {
            Optional<Path> file = Civ3Script.child(from, "Text").flatMap(text -> Civ3Script.child(text, "diplomacy.txt"));
            if (file.isPresent()) {
                try {
                    return parse(Files.readAllLines(file.get(), CHARSET));
                } catch (IOException e) {
                    throw new UncheckedIOException("Cannot read " + file.get(), e);
                }
            }
        }
        return new Civ3Diplomacy();
    }

    public static Civ3Diplomacy parse(List<String> lines) {
        Civ3Diplomacy result = new Civ3Diplomacy();
        Map<String, String> pending = new TreeMap<>();
        String name = null;
        int[] flags = new int[4];
        List<String> body = new ArrayList<>();
        Map<String, String> roles = Map.of();
        for (String raw : lines) {
            String line = raw.strip();
            Matcher meaning = MEANING.matcher(line);
            if (meaning.matches()) {
                String role = role(meaning.group(1), meaning.group(2));
                if (role != null) {
                    pending.put(meaning.group(1).toUpperCase(Locale.ROOT), role);
                }
            } else if (line.startsWith("#") && line.length() > 1 && Character.isUpperCase(line.charAt(1))) {
                result.add(name, flags, body, roles);
                name = line.substring(1).strip();
                flags = new int[4];
                body = new ArrayList<>();
                roles = new TreeMap<>(pending);
                pending.clear();
            } else if (name != null && line.startsWith("#")) {
                String[] words = line.substring(1).trim().split("\\s+");
                int flag = List.of("civ", "power", "mood", "random").indexOf(words[0]);
                if (flag >= 0 && words.length > 1 && words[1].matches("\\d+")) {
                    flags[flag] = Integer.parseInt(words[1]);
                }
            } else if (name != null && !line.isEmpty() && !line.startsWith(";")) {
                body.add(unquote(line));
            }
        }
        result.add(name, flags, body, roles);
        return result;
    }

    private void add(String name, int[] flags, List<String> body, Map<String, String> roles) {
        if (name != null) {
            sections.putIfAbsent(name.toUpperCase(Locale.ROOT),
                    new Section(name, flags[0] != 0, flags[1] != 0, flags[2] != 0, flags[3], body, roles));
        }
    }

    /** Реплика без кавычек, прямых и «умных»; сами знаки оригинала приведены к простым. */
    private static String unquote(String line) {
        String plain = line.replace('“', '"').replace('”', '"').replace('’', '\'')
                .replace('‘', '\'').replace("–", "-").replace("—", "-").replace("…", "...");
        return plain.length() > 1 && plain.startsWith("\"") && plain.endsWith("\"")
                ? plain.substring(1, plain.length() - 1) : plain;
    }

    /** Роль подстановки по её описанию в комментарии, а если оно ничего не говорит — по имени; {@code null} — неизвестна. */
    private static String role(String variable, String meaning) {
        String name = variable.replaceAll("\\d+$", "").toUpperCase(Locale.ROOT);
        String text = meaning.toLowerCase(Locale.ROOT);
        if (name.equals("GIVE") || name.equals("GET")) {
            return ITEMS;
        }
        if (name.equals("TECH") || name.equals("LUXURY")) {
            return OFFERED;
        }
        boolean theirs = text.contains("ai's") || text.startsWith("ai ");
        if (!theirs && !text.contains("player")) {
            return byName(name);
        }
        String who = theirs ? "their." : "our.";
        return who + (text.contains("(adj)") ? "adjective" : text.contains("(noun)") ? "noun"
                : text.contains("civ") ? "civ" : "leader");
    }

    private static String byName(String name) {
        return switch (name) {
            case "PLAYER" -> OUR_LEADER;
            case "AI", "LEADER" -> THEIR_LEADER;
            case "CIVNAME" -> THEIR_CIV;
            case "CIVADJ" -> THEIR_ADJECTIVE;
            case "CIVNOUN" -> THEIR_NOUN;
            case "GIVE", "GET" -> ITEMS;
            case "TECH", "LUXURY" -> OFFERED;
            default -> null;
        };
    }

    /** @param name имя записи без решётки, регистр не важен */
    public Optional<Section> section(String name) {
        return Optional.ofNullable(sections.get(name.toUpperCase(Locale.ROOT)));
    }

    /** Строки записи-списка ({@code HEADINGS}, {@code AGREEMENTS}, {@code GOLD}); нет записи — пусто. */
    public List<String> list(String name) {
        return section(name).map(Section::lines).orElse(List.of());
    }

    public int size() {
        return sections.size();
    }

    /**
     * Подставляет значения в реплику.
     *
     * @param values значение по роли ({@link #OUR_LEADER}...); подстановка без роли или без значения пропадает
     */
    public static String fill(Section section, String line, Map<String, String> values) {
        Matcher matcher = VARIABLE.matcher(line);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String role = section.roles().get((matcher.group(1) + matcher.group(2)).toUpperCase(Locale.ROOT));
            if (role == null) {
                role = byName(matcher.group(1).toUpperCase(Locale.ROOT));
            }
            String value = role == null ? null : values.get(role);
            matcher.appendReplacement(out, Matcher.quoteReplacement(value == null ? "" : value));
        }
        matcher.appendTail(out);
        return out.toString();
    }
}
