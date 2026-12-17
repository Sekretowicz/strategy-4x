package dev.game4x.playtest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.world.World;

import javax.swing.BorderFactory;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.UIManager;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Image;
import java.awt.Insets;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.stream.Stream;

/**
 * Окно запуска игры для человека ({@code ./playtest.cmd ui:game}, EXE {@code dist/Game/Game.exe}): три закладки.
 * <ul>
 * <li>«New game» — партия с записью, игра «как есть»: цивилизация игрока, соперники («All random» — все случайные),
 * размер мира, «World settings…» (пресет мира и поля генератора карты), варвары, победы, seed карты — каждый раз
 * новый («Another map»). «Developer settings…» — спека-основа из {@code playtest/specs} (стартовые юниты, критерии),
 * предел ходов, вечный мир, туман, автоигра. Неочевидное по умолчанию выключено, и основа его не включает: вечный мир
 * и предел ходов — только руками в этом окне (решение пользователя от 2026-11-11). Спека
 * пишется в {@code playtest/recorded/setups/<имя>.json} и играется в прототипе ({@code run.cmd spec:<файл>}); игрок —
 * первый в списке цивилизаций.</li>
 * <li>«Continue» — сохранения из {@code playtest/recorded} с цивилизацией и ходом из заголовка
 * ({@link PlaytestRun#saveHeader}), открываются в прототипе ({@code run.cmd load:<файл>}).</li>
 * <li>«Recorded games» — отчёты партий человека: выжимка, комментарии к ходам, карта и сравнение с ИИ на том же мире
 * ({@code playtest.cmd versus:<файл>}).</li>
 * </ul>
 * Окно своих расчётов не ведёт: мир и записи — те же {@link PlaytestRun} и {@link PlaytestSpec}, что у плейтеста.
 * Прототип перед запуском собирается ({@code run.cmd}), его вывод — {@code playtest/target/game.log}; упал — окно с
 * концом лога. Подписи — английские.
 */
public final class GameLauncher extends JFrame {

    private static final String TITLE = "strategy-4x";
    private static final String RANDOM = "Random";
    private static final String AS_SETUP = "As in setup";
    private static final String CUSTOM = "Custom";
    /** Поля генератора: имя в спеке, подпись, нижняя и верхняя граница, шаг (как в окне плейтестов). */
    private static final Object[][] MAP_LABELS = {
            {"continents", "Continents", 1, 20, 1}, {"land", "Land, %", 5, 95, 5}, {"islands", "Islands, %", 0, 500, 25},
            {"waters", "Lakes, rivers, inland seas, %", 0, 500, 25}, {"hills", "Hills, %", 0, 60, 2},
            {"mountains", "Mountains, %", 0, 40, 2}, {"wetness", "Wetness (dry − / wet +)", -100, 100, 5},
            {"temperature", "Temperature (cold − / warm +)", -100, 100, 5},
            {"bonus", "Bonus resources, %", 0, 500, 25}};
    private static final int PREVIEW = 300;
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ENGLISH);
    /** Варвары: подпись и число спеки ({@code barbarians}, агрессивность в процентах); {@code null} — как в основе. */
    private static final Map<String, Integer> BARBARIANS = new LinkedHashMap<>();

    static {
        BARBARIANS.put(AS_SETUP, null);
        BARBARIANS.put("None", 0);
        BARBARIANS.put("Few (50%)", 50);
        BARBARIANS.put("Normal (100%)", 100);
        BARBARIANS.put("Many (150%)", 150);
        BARBARIANS.put("Raging (200%)", 200);
    }

    private final BiqRules biq;
    private final Path root;
    private final Path recorded;
    private final ObjectMapper reader = com.fasterxml.jackson.databind.json.JsonMapper.builder()
            .enable(com.fasterxml.jackson.core.json.JsonReadFeature.ALLOW_JAVA_COMMENTS).build();
    private final List<String> civNames = new ArrayList<>();
    private final Map<String, JsonNode> worlds = new LinkedHashMap<>();

    private final JComboBox<String> setup = new JComboBox<>();
    private final JComboBox<String> civ = new JComboBox<>();
    private final JSpinner opponents = new JSpinner(new SpinnerNumberModel(3, 0, 30, 1));
    private final JPanel opponentPanel = new JPanel(new GridLayout(0, 2, 6, 2));
    private final List<JComboBox<String>> opponentSlots = new ArrayList<>();
    private final JComboBox<String> size = new JComboBox<>();
    private final List<dev.game4x.civ3.Civ3Scenario.WorldSize> sizes;
    /** Пресет мира в окне «World settings»: «Custom» и файлы {@code playtest/worlds}; выбор кладёт его числа в поля. */
    private final JComboBox<String> world = new JComboBox<>();
    /** Поля генератора карты ({@link PlaytestSpec.MapSpec}) по имени в спеке; подписи — {@link #MAP_LABELS}. */
    private final Map<String, JSpinner> mapFields = new LinkedHashMap<>();
    private final JLabel worldSummary = new JLabel();
    private final JComboBox<String> barbarians = new JComboBox<>(BARBARIANS.keySet().toArray(String[]::new));
    private final JCheckBox peace = new JCheckBox("Players never go to war with each other");
    private final Map<String, JCheckBox> wins = new LinkedHashMap<>();
    /** Победы по умолчанию — как в оригинале: господство, завоевание, культура, космос и время. */
    static final List<String> DEFAULT_WINS = List.of("domination", "conquest", "culture", "space_race", PlaytestSpec.TIME);
    /** Предел ходов по умолчанию — как в оригинале. */
    static final int DEFAULT_TURNS = 540;
    private final JSpinner turns = new JSpinner(new SpinnerNumberModel(DEFAULT_TURNS, 1, 2000, 10));
    private final JSpinner seed = new JSpinner(new SpinnerNumberModel(1, 0, Integer.MAX_VALUE, 1));
    private final JCheckBox fog = new JCheckBox("Fog of war", true);
    /** Уровень сложности (секция DIFF сценария); по умолчанию — «Regent», где правила не искажены. */
    private final JComboBox<String> difficulty = new JComboBox<>();
    private final JCheckBox autoplay = new JCheckBox("AI plays for me too (watch)");
    private final JCheckBox sound = new JCheckBox("Sound", true);
    private final JComboBox<String> window = new JComboBox<>(new String[] {"1280x800", "1600x900", "1920x1080"});
    private final JLabel preview = new JLabel("", JLabel.CENTER);
    private final JLabel previewInfo = new JLabel(" ");
    private int previewGeneration;

    private final DefaultTableModel saves = table("Saved game", "Civilization", "Turn", "Setup", "Saved");
    private final List<Path> saveFiles = new ArrayList<>();
    private final JTable saveTable = new JTable(saves);
    private final DefaultTableModel games = table("Game", "Civilization", "Turns", "Notes", "Recorded");
    private final List<Path> gameFiles = new ArrayList<>();
    private final List<JsonNode> gameReports = new ArrayList<>();
    private final JTable gameTable = new JTable(games);
    private final JLabel status = new JLabel(" ");
    private static final String BUILT_IN_LABEL = "Built-in (no Civ3 needed)";
    private static final String CIV3_LABEL = "Civ3 installation";
    /** Графика игры: своя встроенная или установка Civ3 (выбор помнится в {@code config/local.launcher.properties}). */
    private final JComboBox<String> graphics = new JComboBox<>(new String[] {BUILT_IN_LABEL, CIV3_LABEL});
    private final JTextField civ3Path = new JTextField(30);
    private final JButton browseCiv3 = new JButton("Browse…");
    private final JLabel graphicsNote = new JLabel(" ");
    private final Path graphicsConfig;

    private GameLauncher(BiqRules biq) {
        super(TITLE);
        this.biq = biq;
        this.root = biq.file().toAbsolutePath().getParent().getParent();
        this.recorded = root.resolve("playtest").resolve("recorded");
        this.graphicsConfig = root.resolve("config").resolve("local.launcher.properties");
        this.sizes = biq.worldSizes();
        for (CivDef def : biq.playableCivs()) {
            civNames.add(def.name());
        }
        civNames.sort(String::compareTo);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        saveTable.getColumnModel().getColumn(0).setPreferredWidth(320);
        gameTable.getColumnModel().getColumn(0).setPreferredWidth(320);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("New game", newGamePanel());
        tabs.addTab("Continue", continuePanel());
        tabs.addTab("Recorded games", recordedPanel());
        tabs.addChangeListener(e -> {
            if (tabs.getSelectedIndex() == 1) {
                refreshSaves();
            } else if (tabs.getSelectedIndex() == 2) {
                refreshGames();
            }
        });
        status.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        JPanel content = new JPanel(new BorderLayout());
        content.add(tabs, BorderLayout.CENTER);
        JPanel south = new JPanel(new BorderLayout());
        south.add(graphicsPanel(), BorderLayout.NORTH);
        south.add(status, BorderLayout.SOUTH);
        content.add(south, BorderLayout.SOUTH);
        setContentPane(content);
        pack();
        setLocationRelativeTo(null);
    }

    // ---- Графика

    /** Полоса под вкладками: чем рисовать игру. Относится ко всем вкладкам — и к новой игре, и к продолжению. */
    private JComponent graphicsPanel() {
        LauncherGraphics.Choice saved = LauncherGraphics.load(graphicsConfig, root.resolve("local.properties"));
        graphics.setSelectedIndex(saved.mode() == LauncherGraphics.Mode.CIV3 ? 1 : 0);
        civ3Path.setText(saved.civ3Path());
        graphics.setToolTipText("Built-in: the game draws everything itself, no Civ3 files are needed. "
                + "Civ3 installation: use the pictures of a Civilization III you have installed.");
        browseCiv3.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser(civ3Path.getText().isBlank() ? null : civ3Path.getText());
            chooser.setDialogTitle("Folder where Civilization III is installed");
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                civ3Path.setText(chooser.getSelectedFile().getAbsolutePath());
                graphics.setSelectedIndex(1);
            }
        });
        graphics.addActionListener(e -> graphicsChanged());
        civ3Path.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                graphicsChanged();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                graphicsChanged();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                graphicsChanged();
            }
        });
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        row.add(new JLabel("Graphics"));
        row.add(graphics);
        row.add(civ3Path);
        row.add(browseCiv3);
        JPanel panel = new JPanel(new BorderLayout());
        panel.add(row, BorderLayout.NORTH);
        graphicsNote.setBorder(BorderFactory.createEmptyBorder(0, 10, 4, 8));
        panel.add(graphicsNote, BorderLayout.SOUTH);
        panel.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, java.awt.Color.LIGHT_GRAY));
        showGraphics();
        return panel;
    }

    private LauncherGraphics.Choice graphicsChoice() {
        return new LauncherGraphics.Choice(graphics.getSelectedIndex() == 1 ? LauncherGraphics.Mode.CIV3
                : LauncherGraphics.Mode.BUILT_IN, civ3Path.getText());
    }

    /** Игрок поменял выбор: показать, годится ли он, и запомнить. Само открытие окна ничего не записывает. */
    private void graphicsChanged() {
        showGraphics();
        try {
            LauncherGraphics.save(graphicsConfig, graphicsChoice());
        } catch (RuntimeException e) {
            graphicsNote.setText(graphicsNote.getText() + " (the choice could not be saved: " + e.getMessage() + ")");
        }
    }

    private void showGraphics() {
        LauncherGraphics.Choice choice = graphicsChoice();
        boolean civ3 = choice.mode() == LauncherGraphics.Mode.CIV3;
        civ3Path.setEnabled(civ3);
        browseCiv3.setEnabled(civ3);
        String problem = civ3 ? LauncherGraphics.problem(choice.civ3Path()) : null;
        if (!civ3) {
            graphicsNote.setForeground(java.awt.Color.DARK_GRAY);
            graphicsNote.setText("The game draws everything itself: terrain, cities, units. Civ3 is not needed.");
        } else if (problem != null) {
            graphicsNote.setForeground(new java.awt.Color(170, 40, 30));
            graphicsNote.setText(problem);
        } else {
            graphicsNote.setForeground(new java.awt.Color(30, 120, 50));
            graphicsNote.setText("Civ3 found: the game draws with its pictures. Nothing is copied.");
        }
    }

    // ---- New game

    private JComponent newGamePanel() {
        for (String name : specNames()) {
            setup.addItem(name);
        }
        civ.addItem(RANDOM);
        civNames.forEach(civ::addItem);
        for (dev.game4x.civ3.Civ3Scenario.WorldSize each : sizes) {
            size.addItem(each.name() + " (" + each.width() + " × " + each.width() + ", " + each.civs() + " civs)");
        }
        size.addItem(AS_SETUP);
        for (String name : PlaytestSpec.WINS) {
            wins.put(name, new JCheckBox(label(name), DEFAULT_WINS.contains(name)));
        }
        world.addItem(CUSTOM);
        loadWorlds();
        worlds.forEach((name, preset) -> world.addItem(name + " — " + preset.path("description").asText()));
        for (Object[] field : MAP_LABELS) {
            JSpinner spinner = new JSpinner(new SpinnerNumberModel((int) field[2], (int) field[2], (int) field[3], (int) field[4]));
            spinner.addChangeListener(e -> worldChanged());
            mapFields.put((String) field[0], spinner);
        }

        JPanel form = new JPanel(new GridBagLayout());
        Rows add = new Rows(form);
        add.row("Your civilization", civ);
        JButton allRandom = new JButton("All random");
        allRandom.setToolTipText("Your civilization and every opponent are picked at random");
        allRandom.addActionListener(e -> {
            civ.setSelectedItem(RANDOM);
            opponentSlots.forEach(slot -> slot.setSelectedItem(RANDOM));
        });
        JPanel opponentRow = new JPanel(new BorderLayout(6, 0));
        opponentRow.add(opponents, BorderLayout.CENTER);
        opponentRow.add(allRandom, BorderLayout.EAST);
        add.row("Opponents", opponentRow);
        add.row("", opponentPanel);
        add.row("World size", size);
        JButton worldButton = new JButton("World settings…");
        worldButton.addActionListener(e -> showWorldSettings());
        JPanel worldRow = new JPanel(new BorderLayout(6, 0));
        worldRow.add(worldSummary, BorderLayout.CENTER);
        worldRow.add(worldButton, BorderLayout.EAST);
        add.row("World", worldRow);
        add.row("Barbarians", barbarians);
        List<dev.game4x.core.data.DifficultyDef> levels = biq.rules().mood().levels();
        for (dev.game4x.core.data.DifficultyDef level : levels) {
            difficulty.addItem(level.name());
        }
        if (!levels.isEmpty()) {
            difficulty.setSelectedIndex(Math.min(dev.game4x.core.world.World.DEFAULT_DIFFICULTY, levels.size() - 1));
            add.row("Difficulty", difficulty);
        }
        add.row("Map seed", seed);
        JPanel winPanel = new JPanel(new GridLayout(0, 3, 6, 0));
        wins.values().forEach(winPanel::add);
        add.row("Victory", winPanel);
        JPanel options = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        options.add(sound);
        options.add(new JLabel("   Window "));
        options.add(window);
        add.row("Options", options);

        setup.addActionListener(e -> loadSetup());
        opponents.addChangeListener(e -> rebuildOpponents());
        civ.addActionListener(e -> schedulePreview());
        size.addActionListener(e -> {
            int index = size.getSelectedIndex();
            if (index >= 0 && index < sizes.size()) {
                opponents.setValue(Math.max(0, sizes.get(index).civs() - 1));
            }
            schedulePreview();
        });
        seed.addChangeListener(e -> schedulePreview());
        peace.addActionListener(e -> schedulePreview());

        preview.setPreferredSize(new Dimension(PREVIEW, PREVIEW));
        preview.setBorder(BorderFactory.createEtchedBorder());
        JButton another = new JButton("Another map");
        another.setToolTipText("The same settings, a new random map");
        another.addActionListener(e -> seed.setValue(new Random().nextInt(100_000)));
        JPanel previewBottom = new JPanel(new BorderLayout(6, 0));
        previewBottom.add(previewInfo, BorderLayout.CENTER);
        previewBottom.add(another, BorderLayout.EAST);
        JPanel right = new JPanel(new BorderLayout(0, 6));
        right.add(preview, BorderLayout.CENTER);
        right.add(previewBottom, BorderLayout.SOUTH);
        right.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        JButton developer = new JButton("Developer settings…");
        developer.addActionListener(e -> showDeveloperSettings());
        JButton start = new JButton("Start game");
        start.setFont(start.getFont().deriveFont(Font.BOLD, start.getFont().getSize() + 2f));
        start.addActionListener(e -> startNewGame());
        JPanel bottom = new JPanel(new BorderLayout());
        JPanel bottomLeft = new JPanel(new FlowLayout(FlowLayout.LEFT));
        bottomLeft.add(developer);
        JPanel bottomRight = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        bottomRight.add(new JLabel("In game: Esc — menu (save, load, notes, statistics), F10 — turn note"));
        bottomRight.add(start);
        bottom.add(bottomLeft, BorderLayout.WEST);
        bottom.add(bottomRight, BorderLayout.EAST);

        JPanel top = new JPanel(new BorderLayout());
        top.add(form, BorderLayout.NORTH);
        seed.setEditor(new JSpinner.NumberEditor(seed, "#"));
        JPanel panel = new JPanel(new BorderLayout());
        panel.add(new JScrollPane(top), BorderLayout.CENTER);
        panel.add(right, BorderLayout.EAST);
        panel.add(bottom, BorderLayout.SOUTH);
        if (specNames().contains("babylon-iroquois")) {
            setup.setSelectedItem("babylon-iroquois");
        }
        loadSetup();
        // Игра «как есть»: каждый раз новая карта.
        seed.setValue(new Random().nextInt(100_000));
        return panel;
    }

    /** Строки формы «подпись — поле». */
    private static final class Rows {
        private final JPanel form;
        private final GridBagConstraints c = new GridBagConstraints();
        private int row;

        Rows(JPanel form) {
            this.form = form;
            c.insets = new Insets(3, 6, 3, 6);
            c.anchor = GridBagConstraints.WEST;
            c.fill = GridBagConstraints.HORIZONTAL;
        }

        void row(String label, JComponent field) {
            c.gridy = row++;
            c.gridx = 0;
            c.weightx = 0;
            form.add(new JLabel(label), c);
            c.gridx = 1;
            c.weightx = 1;
            form.add(field, c);
        }
    }

    /**
     * «World settings…»: пресет мира и все поля генератора карты. Пресет кладёт свои числа поверх полей (и размер,
     * если он в нём есть); «Reset» — числа генератора по умолчанию; «Cancel» возвращает прежние.
     */
    private void showWorldSettings() {
        List<JComponent> state = new ArrayList<>(mapFields.values());
        state.add(world);
        state.add(size);
        JPanel form = new JPanel(new GridBagLayout());
        Rows add = new Rows(form);
        add.row("Preset", world);
        for (Object[] field : MAP_LABELS) {
            add.row((String) field[1], mapFields.get((String) field[0]));
        }
        JButton reset = new JButton("Reset to standard");
        reset.addActionListener(e -> {
            setMap(PlaytestSpec.MapSpec.DEFAULT);
            world.setSelectedItem(CUSTOM);
        });
        add.row("", reset);
        java.awt.event.ActionListener apply = e -> {
            int index = world.getSelectedIndex() - 1;
            if (index < 0) {
                return;
            }
            JsonNode preset = new ArrayList<>(worlds.values()).get(index);
            if (preset.has("size")) {
                for (int i = 0; i < sizes.size(); i++) {
                    if (sizes.get(i).width() == preset.get("size").asInt()) {
                        size.setSelectedIndex(i);
                    }
                }
            }
            preset.path("map").fields().forEachRemaining(field -> {
                JSpinner spinner = mapFields.get(field.getKey());
                if (spinner != null) {
                    spinner.setValue(field.getValue().asInt());
                }
            });
            // Числа поставлены, а название пресета остаётся выбранным: видно, откуда они.
        };
        world.addActionListener(apply);
        dialog("World settings", form, state);
        world.removeActionListener(apply);
    }

    /**
     * «Developer settings…»: то, чего в игре «как есть» нет — спека-основа, туман, автоигра, вечный мир, предел ходов.
     */
    private void showDeveloperSettings() {
        JPanel form = new JPanel(new GridBagLayout());
        Rows add = new Rows(form);
        add.row("Base setup (playtest spec)", setup);
        add.row("Turn limit", turns);
        add.row("", peace);
        add.row("", fog);
        add.row("", autoplay);
        dialog("Developer settings", form, List.of(setup, turns, peace, fog, autoplay));
    }

    /** Модальное окно с полями; «Cancel» (и крестик) возвращает поля {@code state} к прежним значениям. */
    private void dialog(String title, JComponent form, List<JComponent> state) {
        List<Object> before = new ArrayList<>();
        for (JComponent each : state) {
            before.add(valueOf(each));
        }
        javax.swing.JDialog dialog = new javax.swing.JDialog(this, title, true);
        boolean[] ok = {false};
        JButton accept = new JButton("OK");
        accept.addActionListener(e -> {
            ok[0] = true;
            dialog.dispose();
        });
        JButton cancel = new JButton("Cancel");
        cancel.addActionListener(e -> dialog.dispose());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.add(cancel);
        buttons.add(accept);
        JPanel content = new JPanel(new BorderLayout());
        content.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        content.add(form, BorderLayout.CENTER);
        content.add(buttons, BorderLayout.SOUTH);
        dialog.setContentPane(content);
        dialog.getRootPane().setDefaultButton(accept);
        dialog.pack();
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
        if (!ok[0]) {
            for (int i = 0; i < state.size(); i++) {
                restore(state.get(i), before.get(i));
            }
        }
        schedulePreview();
    }

    private static Object valueOf(JComponent field) {
        if (field instanceof JSpinner spinner) {
            return spinner.getValue();
        }
        if (field instanceof JCheckBox box) {
            return box.isSelected();
        }
        return ((JComboBox<?>) field).getSelectedItem();
    }

    private static void restore(JComponent field, Object value) {
        if (field instanceof JSpinner spinner) {
            spinner.setValue(value);
        } else if (field instanceof JCheckBox box) {
            box.setSelected((Boolean) value);
        } else if (!java.util.Objects.equals(((JComboBox<?>) field).getSelectedItem(), value)) {
            ((JComboBox<?>) field).setSelectedItem(value);
        }
    }

    private void setMap(PlaytestSpec.MapSpec map) {
        mapFields.get("continents").setValue(map.continents());
        mapFields.get("land").setValue(map.land());
        mapFields.get("islands").setValue(map.islands());
        mapFields.get("waters").setValue(map.waters());
        mapFields.get("hills").setValue(map.hills());
        mapFields.get("mountains").setValue(map.mountains());
        mapFields.get("wetness").setValue(map.wetness());
        mapFields.get("temperature").setValue(map.temperature());
        mapFields.get("bonus").setValue(map.bonus());
    }

    /** Строка сводки мира на главной закладке и новая мини-карта. */
    private void worldChanged() {
        int continents = (Integer) mapFields.get("continents").getValue();
        worldSummary.setText(continents + (continents == 1 ? " continent" : " continents") + ", land "
                + mapFields.get("land").getValue() + "%, islands " + mapFields.get("islands").getValue() + "%");
        schedulePreview();
    }

    private static String label(String win) {
        String text = win.replace('_', ' ');
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private List<String> specNames() {
        try (Stream<Path> files = Files.list(root.resolve("playtest").resolve("specs"))) {
            return files.map(file -> file.getFileName().toString()).filter(name -> name.endsWith(".json"))
                    .map(name -> name.replaceFirst("\\.json$", "")).sorted().toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    private void loadWorlds() {
        try (Stream<Path> files = Files.list(root.resolve("playtest").resolve("worlds"))) {
            for (Path file : files.filter(each -> each.toString().endsWith(".json")).sorted().toList()) {
                worlds.put(file.getFileName().toString().replaceFirst("\\.json$", ""), reader.readTree(file.toFile()));
            }
        } catch (IOException e) {
            status.setText("No world presets: " + e.getMessage());
        }
    }

    private PlaytestSpec base() {
        return PlaytestSpec.load(root.resolve("playtest").resolve("specs").resolve(setup.getSelectedItem() + ".json"));
    }

    /**
     * Поля из основы: цивилизации, размер, варвары, мир, победы. Вечный мир, предел ходов и seed основа не трогает:
     * для игры они неочевидны — мир не вечный, предел — из правил, карта своя.
     */
    private void loadSetup() {
        if (setup.getSelectedItem() == null) {
            return;
        }
        PlaytestSpec spec;
        try {
            spec = base();
        } catch (RuntimeException e) {
            error("Cannot read the setup", e);
            return;
        }
        List<String> names = spec.civs().stream().map(this::civName).toList();
        civ.setSelectedItem(names.isEmpty() ? RANDOM : names.get(0));
        opponents.setValue(Math.max(0, names.size() - 1));
        rebuildOpponents();
        for (int i = 1; i < names.size() && i - 1 < opponentSlots.size(); i++) {
            opponentSlots.get(i - 1).setSelectedItem(names.get(i));
        }
        size.setSelectedItem(AS_SETUP);
        for (int i = 0; i < sizes.size(); i++) {
            if (sizes.get(i).width() == spec.size()) {
                size.setSelectedIndex(i);
            }
        }
        // Выбор размера ставит число соперников файла: вернуть их из основы.
        opponents.setValue(Math.max(0, names.size() - 1));
        for (int i = 1; i < names.size() && i - 1 < opponentSlots.size(); i++) {
            opponentSlots.get(i - 1).setSelectedItem(names.get(i));
        }
        world.setSelectedItem(CUSTOM);
        setMap(spec.map());
        barbarians.setSelectedItem(AS_SETUP);
        for (Map.Entry<String, Integer> entry : BARBARIANS.entrySet()) {
            if (entry.getValue() != null && entry.getValue().equals(spec.barbarians())) {
                barbarians.setSelectedItem(entry.getKey());
            }
        }
        // Основа «как в файле» (wins не заданы) — победы по умолчанию как в оригинале, а не пустой набор файла.
        List<String> chosen = spec.victory() && spec.wins() == null
                ? DEFAULT_WINS : Launcher.chosenWins(spec, biq.rules().victory());
        wins.forEach((name, box) -> box.setSelected(chosen.contains(name)));
        schedulePreview();
    }

    private String civName(String nameOrId) {
        for (CivDef def : biq.playableCivs()) {
            if (def.name().equalsIgnoreCase(nameOrId) || def.id().equalsIgnoreCase(nameOrId)) {
                return def.name();
            }
        }
        return RANDOM;
    }

    private void rebuildOpponents() {
        int count = (Integer) opponents.getValue();
        while (opponentSlots.size() > count) {
            opponentPanel.remove(opponentSlots.remove(opponentSlots.size() - 1));
        }
        while (opponentSlots.size() < count) {
            JComboBox<String> slot = new JComboBox<>();
            slot.addItem(RANDOM);
            civNames.forEach(slot::addItem);
            slot.addActionListener(e -> schedulePreview());
            opponentSlots.add(slot);
            opponentPanel.add(slot);
        }
        opponentPanel.revalidate();
        opponentPanel.repaint();
        schedulePreview();
    }

    /**
     * Цивилизации по порядку, игрок первым: выбранные как есть, «Random» — из не выбранных, повторимо от seed карты.
     */
    private List<String> civs() {
        List<String> chosen = new ArrayList<>();
        chosen.add((String) civ.getSelectedItem());
        opponentSlots.forEach(slot -> chosen.add((String) slot.getSelectedItem()));
        List<String> free = new ArrayList<>(civNames);
        free.removeAll(chosen);
        java.util.Collections.shuffle(free, new Random((Integer) seed.getValue()));
        List<String> result = new ArrayList<>();
        for (String name : chosen) {
            if (!RANDOM.equals(name)) {
                result.add(name);
            } else if (!free.isEmpty()) {
                result.add(free.remove(0));
            } else {
                throw new IllegalArgumentException("More players than civilizations");
            }
        }
        if (result.stream().distinct().count() != result.size()) {
            throw new IllegalArgumentException("A civilization is chosen twice");
        }
        return result;
    }

    /** Спека новой партии: основа и поля окна поверх. */
    private PlaytestSpec spec() {
        ObjectNode tree = PlaytestRun.JSON.valueToTree(base());
        List<String> civs = civs();
        tree.put("name", (civs.get(0) + "-" + setup.getSelectedItem()).toLowerCase(Locale.ROOT).replace(' ', '-'));
        tree.putArray("seeds").add(((Integer) seed.getValue()).longValue());
        ArrayNode civList = tree.putArray("civs");
        civs.forEach(civList::add);
        int sizeIndex = size.getSelectedIndex();
        if (sizeIndex >= 0 && sizeIndex < sizes.size()) {
            tree.put("size", sizes.get(sizeIndex).width());
        }
        ObjectNode map = tree.putObject("map");
        mapFields.forEach((key, spinner) -> map.put(key, (Integer) spinner.getValue()));
        Integer barbs = BARBARIANS.get((String) barbarians.getSelectedItem());
        if (barbs != null) {
            tree.put("barbarians", barbs);
        }
        tree.put("peace", peace.isSelected());
        ArrayNode chosenWins = tree.arrayNode();
        wins.forEach((name, box) -> {
            if (box.isSelected()) {
                chosenWins.add(name);
            }
        });
        tree.put("victory", !chosenWins.isEmpty());
        if (chosenWins.isEmpty()) {
            tree.remove("wins");
        } else {
            tree.set("wins", chosenWins);
        }
        tree.put("turns", (Integer) turns.getValue());
        // Партия человека идёт до победы или предела ходов: остановки партии ИИ ей только мешают.
        tree.remove("untilSettled");
        tree.remove("untilClaimed");
        tree.put("untilFull", false);
        try {
            return PlaytestRun.JSON.treeToValue(tree, PlaytestSpec.class);
        } catch (IOException e) {
            throw new IllegalArgumentException(e.getMessage(), e);
        }
    }

    private void schedulePreview() {
        int generation = ++previewGeneration;
        Timer timer = new Timer(350, e -> {
            if (generation == previewGeneration) {
                preview(generation);
            }
        });
        timer.setRepeats(false);
        timer.start();
    }

    private void preview(int generation) {
        PlaytestSpec spec;
        try {
            spec = spec();
        } catch (RuntimeException e) {
            previewInfo.setText(e.getMessage());
            return;
        }
        long mapSeed = spec.seeds()[0];
        previewInfo.setText("Generating the map…");
        new SwingWorker<BufferedImage, Void>() {
            private String info;

            @Override
            protected BufferedImage doInBackground() {
                World shown = PlaytestRun.preview(spec, mapSeed, biq);
                info = "<html>" + spec.size() + " × " + spec.size() + ", seed " + mapSeed + "<br>"
                        + String.join(", ", spec.civs()) + "</html>";
                return MapImage.image(shown);
            }

            @Override
            protected void done() {
                if (generation != previewGeneration) {
                    return;
                }
                try {
                    BufferedImage image = get();
                    double scale = Math.min((double) PREVIEW / image.getWidth(), (double) PREVIEW / image.getHeight());
                    preview.setIcon(new ImageIcon(image.getScaledInstance(
                            Math.max(1, (int) (image.getWidth() * scale)), Math.max(1, (int) (image.getHeight() * scale)),
                            Image.SCALE_SMOOTH)));
                    previewInfo.setText(info);
                } catch (Exception e) {
                    previewInfo.setText("No map: " + (e.getCause() != null ? e.getCause().getMessage() : e.getMessage()));
                }
            }
        }.execute();
    }

    private void startNewGame() {
        PlaytestSpec spec;
        try {
            spec = spec();
        } catch (RuntimeException e) {
            error("The game settings are not valid", e);
            return;
        }
        Path file = recorded.resolve("setups").resolve(spec.name() + ".json");
        try {
            spec.save(file);
        } catch (IOException e) {
            error("Cannot write the setup", e);
            return;
        }
        launch("Starting " + spec.civs().get(0) + " on seed " + spec.seeds()[0], "run.cmd",
                "spec:" + file.toAbsolutePath(), "seed:" + spec.seeds()[0], "fog:" + (fog.isSelected() ? "on" : "off"),
                "ai:" + (autoplay.isSelected() ? "all" : "on"), "sound:" + (sound.isSelected() ? "on" : "off"),
                "window:" + window.getSelectedItem(), "difficulty:" + Math.max(0, difficulty.getSelectedIndex()));
    }

    // ---- Continue

    private JComponent continuePanel() {
        saveTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        saveTable.setAutoCreateRowSorter(false);
        saveTable.addMouseListener(doubleClick(this::continueSelected));
        JButton go = new JButton("Continue");
        go.addActionListener(e -> continueSelected());
        JButton refresh = new JButton("Refresh");
        refresh.addActionListener(e -> refreshSaves());
        JButton folder = new JButton("Open folder");
        folder.addActionListener(e -> open(recorded));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.add(new JLabel("A snapshot (Ctrl+S, Save as) continues as a new game and stays as it was"));
        buttons.add(folder);
        buttons.add(refresh);
        buttons.add(go);
        JPanel panel = new JPanel(new BorderLayout());
        panel.add(new JScrollPane(saveTable), BorderLayout.CENTER);
        panel.add(buttons, BorderLayout.SOUTH);
        return panel;
    }

    private void refreshSaves() {
        List<Path> files = newestFirst(recorded, ".save");
        status.setText("Reading " + files.size() + " saved games…");
        new SwingWorker<List<Object[]>, Void>() {
            @Override
            protected List<Object[]> doInBackground() {
                List<Object[]> rows = new ArrayList<>();
                for (Path file : files) {
                    String civName = "?";
                    String turn = "?";
                    String spec = "?";
                    try {
                        JsonNode header = PlaytestRun.saveHeader(file);
                        JsonNode civs = header.path("specification").path("civs");
                        int human = header.path("human").asInt(-1);
                        civName = human >= 0 && human < civs.size() ? civs.get(human).asText() : "AI only";
                        turn = Integer.toString(header.path("played").asInt() + 1);
                        spec = header.path("specification").path("name").asText();
                    } catch (IOException | RuntimeException e) {
                        civName = "cannot read: " + e.getMessage();
                    }
                    rows.add(new Object[] {name(file, ".save"), civName, turn, spec, modified(file)});
                }
                return rows;
            }

            @Override
            protected void done() {
                try {
                    fill(saves, get());
                    saveFiles.clear();
                    saveFiles.addAll(files);
                    status.setText(files.size() + " saved games in " + root.relativize(recorded));
                } catch (Exception e) {
                    status.setText("Cannot list saved games: " + e.getMessage());
                }
            }
        }.execute();
    }

    private void continueSelected() {
        int row = saveTable.getSelectedRow();
        if (row < 0 || row >= saveFiles.size()) {
            status.setText("Choose a saved game");
            return;
        }
        Path file = saveFiles.get(row);
        launch("Loading " + file.getFileName(), "run.cmd", "load:" + file.toAbsolutePath(),
                "window:" + window.getSelectedItem(), "sound:" + (sound.isSelected() ? "on" : "off"));
    }

    // ---- Recorded games

    private JComponent recordedPanel() {
        gameTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        gameTable.addMouseListener(doubleClick(() -> selectedGame().ifPresent(file -> open(sibling(file, ".txt")))));
        JButton summary = new JButton("Summary");
        summary.addActionListener(e -> selectedGame().ifPresent(file -> open(sibling(file, ".txt"))));
        JButton notes = new JButton("Turn notes");
        notes.addActionListener(e -> showNotes());
        JButton map = new JButton("Map");
        map.addActionListener(e -> selectedGame().ifPresent(file -> open(sibling(file, ".png"))));
        JButton versus = new JButton("Compare with AI");
        versus.setToolTipText("The AI plays the same world for as many turns; the comparison opens when it is done");
        versus.addActionListener(e -> compareWithAi());
        JButton refresh = new JButton("Refresh");
        refresh.addActionListener(e -> refreshGames());
        JButton folder = new JButton("Open folder");
        folder.addActionListener(e -> open(recorded));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.add(folder);
        buttons.add(refresh);
        buttons.add(map);
        buttons.add(notes);
        buttons.add(versus);
        buttons.add(summary);
        JPanel panel = new JPanel(new BorderLayout());
        panel.add(new JScrollPane(gameTable), BorderLayout.CENTER);
        panel.add(buttons, BorderLayout.SOUTH);
        return panel;
    }

    /** Отчёты партий человека: {@code .json} с полем {@code human}, кроме партий ИИ ({@code -ai}) и спек. */
    private void refreshGames() {
        List<Path> files = newestFirst(recorded, ".json").stream()
                .filter(file -> !file.getFileName().toString().endsWith(".spec.json")).toList();
        status.setText("Reading " + files.size() + " reports…");
        new SwingWorker<List<Object[]>, Void>() {
            private final List<Path> kept = new ArrayList<>();
            private final List<JsonNode> reports = new ArrayList<>();

            @Override
            protected List<Object[]> doInBackground() {
                List<Object[]> rows = new ArrayList<>();
                for (Path file : files) {
                    try {
                        JsonNode report = PlaytestRun.JSON.readTree(file.toFile());
                        if (!report.hasNonNull("human") || report.path("human").asText().isEmpty()
                                || file.getFileName().toString().contains("-ai")) {
                            continue;
                        }
                        int noteCount = 0;
                        for (JsonNode event : report.path("events")) {
                            noteCount += "note".equals(event.path("type").asText()) ? 1 : 0;
                        }
                        rows.add(new Object[] {name(file, ".json"), civName(report.path("human").asText()),
                                report.path("turnsPlayed").asText(), noteCount, modified(file)});
                        kept.add(file);
                        reports.add(((ObjectNode) report).without(List.of("series", "cities", "unitsByType")));
                    } catch (IOException | RuntimeException e) {
                        // Не отчёт партии: пропустить.
                    }
                }
                return rows;
            }

            @Override
            protected void done() {
                try {
                    fill(games, get());
                    gameFiles.clear();
                    gameFiles.addAll(kept);
                    gameReports.clear();
                    gameReports.addAll(reports);
                    status.setText(kept.size() + " recorded games in " + root.relativize(recorded));
                } catch (Exception e) {
                    status.setText("Cannot list recorded games: " + e.getMessage());
                }
            }
        }.execute();
    }

    private java.util.Optional<Path> selectedGame() {
        int row = gameTable.getSelectedRow();
        if (row < 0 || row >= gameFiles.size()) {
            status.setText("Choose a recorded game");
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(gameFiles.get(row));
    }

    private void showNotes() {
        int row = gameTable.getSelectedRow();
        if (selectedGame().isEmpty()) {
            return;
        }
        StringBuilder text = new StringBuilder();
        for (JsonNode event : gameReports.get(row).path("events")) {
            if ("note".equals(event.path("type").asText())) {
                text.append("Turn ").append(event.path("turn").asText()).append(": ")
                        .append(event.path("text").asText()).append('\n');
            }
        }
        JTextArea area = new JTextArea(text.length() == 0 ? "No notes. In game: F10 or Esc → Turn note." : text.toString(),
                20, 70);
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        JOptionPane.showMessageDialog(this, new JScrollPane(area), "Turn notes — " + gameFiles.get(row).getFileName(),
                JOptionPane.PLAIN_MESSAGE);
    }

    /** {@code playtest.cmd versus:<отчёт>}: ИИ играет тот же мир, потом открывается {@code <спека>-<seed>-versus.txt}. */
    private void compareWithAi() {
        int row = gameTable.getSelectedRow();
        if (selectedGame().isEmpty()) {
            return;
        }
        Path file = gameFiles.get(row);
        JsonNode report = gameReports.get(row);
        Path result = file.resolveSibling(report.path("spec").asText() + "-" + report.path("seed").asText()
                + "-versus.txt");
        status.setText("The AI is playing the same world (" + report.path("turnsPlayed").asText()
                + " turns); the comparison opens when it is done…");
        run("playtest.cmd", List.of("versus:" + file.toAbsolutePath()), root.resolve("playtest").resolve("target")
                .resolve("versus.log"), Map.of(), code -> {
                    if (Files.exists(result)) {
                        status.setText("Comparison: " + root.relativize(result));
                        open(result);
                    } else {
                        status.setText("The comparison failed (exit " + code + "); log: playtest/target/versus.log");
                    }
                });
    }

    // ---- Запуск

    /** Прототип: {@code run.cmd} с аргументами; вывод — {@code playtest/target/game.log}, падение — окно с концом лога. */
    private void launch(String what, String script, String... args) {
        LauncherGraphics.Choice choice = graphicsChoice();
        if (choice.mode() == LauncherGraphics.Mode.CIV3) {
            String problem = LauncherGraphics.problem(choice.civ3Path());
            if (problem != null) {
                JOptionPane.showMessageDialog(this, problem + ".\nChoose the Civ3 folder, or switch Graphics to "
                        + "\"" + BUILT_IN_LABEL + "\".", TITLE, JOptionPane.WARNING_MESSAGE);
                return;
            }
        }
        Path log = root.resolve("playtest").resolve("target").resolve("game.log");
        status.setText(what + " — building the game first, the window opens in a few seconds…");
        run(script, List.of(args), log, LauncherGraphics.environment(choice), code -> status.setText(code == 0
                ? "The game is closed" : "The game stopped (exit " + code + "); log: " + root.relativize(log)));
    }

    private void run(String script, List<String> args, Path log, Map<String, String> environment,
                     java.util.function.IntConsumer whenDone) {
        ProcessBuilder builder = new ProcessBuilder(Scripts.command(root, script, args));
        builder.directory(root.toFile());
        builder.redirectErrorStream(true);
        environment.forEach((name, value) -> {
            if (value == null) {
                builder.environment().remove(name);
            } else {
                builder.environment().put(name, value);
            }
        });
        try {
            Files.createDirectories(log.getParent());
            builder.redirectOutput(log.toFile());
            Process process = builder.start();
            Thread watcher = new Thread(() -> {
                int code;
                try {
                    code = process.waitFor();
                } catch (InterruptedException e) {
                    return;
                }
                int exit = code;
                SwingUtilities.invokeLater(() -> {
                    whenDone.accept(exit);
                    if (exit != 0) {
                        showLog(log, exit);
                    }
                });
            }, "game-process");
            watcher.setDaemon(true);
            watcher.start();
        } catch (IOException e) {
            error("Cannot start " + script, e);
        }
    }

    private void showLog(Path log, int code) {
        List<String> lines;
        try {
            lines = Files.readAllLines(log, java.nio.charset.Charset.forName(
                    System.getProperty("native.encoding", "UTF-8")));
        } catch (IOException | RuntimeException e) {
            lines = List.of("No log: " + e.getMessage());
        }
        JTextArea text = new JTextArea(String.join("\n", lines.subList(Math.max(0, lines.size() - 40), lines.size())),
                24, 100);
        text.setEditable(false);
        text.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JOptionPane.showMessageDialog(this, new JScrollPane(text), "Stopped with exit " + code + "; full log: " + log,
                JOptionPane.ERROR_MESSAGE);
    }

    // ---- Мелочи

    private static DefaultTableModel table(String... columns) {
        return new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
    }

    private static void fill(DefaultTableModel model, List<Object[]> rows) {
        model.setRowCount(0);
        rows.forEach(model::addRow);
    }

    private static java.awt.event.MouseListener doubleClick(Runnable action) {
        return new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) {
                    action.run();
                }
            }
        };
    }

    /** Файлы каталога с этим окончанием, новые первыми (при равном времени — по имени). */
    private static List<Path> newestFirst(Path dir, String suffix) {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(dir)) {
            return files.filter(file -> file.getFileName().toString().endsWith(suffix))
                    .sorted(Comparator.comparingLong((Path file) -> file.toFile().lastModified()).reversed()
                            .thenComparing(Path::toString))
                    .toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    private static String name(Path file, String suffix) {
        String name = file.getFileName().toString();
        return name.substring(0, name.length() - suffix.length());
    }

    private static String modified(Path file) {
        return WHEN.format(LocalDateTime.ofInstant(Instant.ofEpochMilli(file.toFile().lastModified()),
                ZoneId.systemDefault()));
    }

    private static Path sibling(Path report, String suffix) {
        return report.resolveSibling(name(report, ".json") + suffix);
    }

    private void open(Path file) {
        try {
            if (!Files.exists(file)) {
                status.setText("No file " + file);
                return;
            }
            Desktop.getDesktop().open(file.toFile());
        } catch (IOException | UnsupportedOperationException e) {
            error("Cannot open " + file, e);
        }
    }

    private void error(String what, Throwable e) {
        String message = e.getMessage() == null ? e.toString() : e.getMessage();
        JOptionPane.showMessageDialog(this, what + ":\n" + message, TITLE, JOptionPane.ERROR_MESSAGE);
    }

    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (ReflectiveOperationException | javax.swing.UnsupportedLookAndFeelException e) {
            // Остаётся оформление Java по умолчанию.
        }
        BiqRules biq;
        try {
            biq = BiqRules.conquests();
        } catch (RuntimeException e) {
            JOptionPane.showMessageDialog(null, e.getMessage(), TITLE, JOptionPane.ERROR_MESSAGE);
            System.exit(2);
            return;
        }
        SwingUtilities.invokeLater(() -> {
            GameLauncher launcher = new GameLauncher(biq);
            launcher.setVisible(true);
            System.out.println(Launcher.READY);
            System.out.flush();
            String shot = System.getProperty("s4x.shot");
            if (shot != null) {
                // Кадр окна без глаз (playtest.cmd ui:game shot:файл.png, tab:N — закладка, dialog:world|developer —
                // открытое окно настроек): через 6 с в файл и выход.
                JTabbedPane tabs = (JTabbedPane) launcher.getContentPane().getComponent(0);
                tabs.setSelectedIndex(Integer.getInteger("s4x.tab", 0));
                new Timer(6000, e -> {
                    java.awt.Container shown = launcher.getContentPane();
                    for (java.awt.Window owned : launcher.getOwnedWindows()) {
                        if (owned.isShowing() && owned instanceof javax.swing.JDialog dialog) {
                            shown = dialog.getContentPane();
                        }
                    }
                    BufferedImage image = new BufferedImage(shown.getWidth(), shown.getHeight(),
                            BufferedImage.TYPE_INT_RGB);
                    shown.paint(image.getGraphics());
                    try {
                        javax.imageio.ImageIO.write(image, "png", Path.of(shot).toFile());
                    } catch (IOException ex) {
                        ex.printStackTrace();
                    }
                    System.exit(0);
                }).start();
                String dialog = System.getProperty("s4x.dialog");
                if ("world".equals(dialog)) {
                    SwingUtilities.invokeLater(launcher::showWorldSettings);
                } else if ("developer".equals(dialog)) {
                    SwingUtilities.invokeLater(launcher::showDeveloperSettings);
                }
            }
        });
    }
}
