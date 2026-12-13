package dev.game4x.playtest;

import dev.game4x.civ3.Civ3Ruleset;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.VictoryParams;
import dev.game4x.core.world.World;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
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
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.UIManager;
import javax.swing.event.ChangeListener;
import javax.swing.table.AbstractTableModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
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
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

/**
 * Окно запуска плейтестов: та же спека ({@link PlaytestSpec}), что в {@code playtest/specs}, собирается из полей
 * окна и играется {@link Playtest#playAll} — окно ничего не считает само. Пресет — файл спеки; «Save spec as…»
 * пишет новый. Мини-карта — мир партии до первого хода ({@link PlaytestRun#preview}) с выбранным seed. Что писать в
 * отчёт — {@link PlaytestSpec.LogSpec} (пресеты фильтра и свои флажки), сохранения и картинки по ходу —
 * {@code saveEvery}, {@code mapEvery}. Сохранение открывается в прототипе копией ({@code ./run.cmd load:...}), чтобы
 * игра поверх не переписала снимок.
 * <p>
 * Запуск: {@code ./playtest.cmd ui:on} (собирает свежий код) или EXE из {@code playtest/package-launcher.cmd}.
 * Подписи окна — английские, как во всей игре.
 */
public final class Launcher extends JFrame {

    /** Строка, по которой {@code Bootstrap} понимает, что окно открылось и сборка позади. */
    static final String READY = "launcher ready";
    private static final int PREVIEW_WIDTH = 420;
    private static final int PREVIEW_HEIGHT = 260;

    private final Civ3Ruleset biq;
    private final Path root;
    private final Path specs;
    /** Спека пресета: из неё берутся поля, которых в окне нет (критерии). */
    private PlaytestSpec loaded;

    private final JComboBox<String> preset = new JComboBox<>();
    private final JTextField name = new JTextField(10);
    private final JTextField seeds = new JTextField(10);
    private final JSpinner size = spinner(80, 20, 400, 2);
    /** Размеры мира файла (WSIZ) и «Custom» последним: выбор размера ставит сторону карты и число игроков. */
    private final JComboBox<String> sizeChoice = new JComboBox<>();
    private final List<dev.game4x.civ3.Civ3Scenario.WorldSize> worldSizes;
    /** Пресеты мира — файлы {@code playtest/worlds/*.json}: накладываются на поля генератора. */
    private final JComboBox<String> worldPreset = new JComboBox<>();
    private final Map<String, JsonNode> worldPresets = new LinkedHashMap<>();
    /** Поля меняет программа (загрузка спеки): выбор размера тогда не трогает число игроков. */
    private boolean loading;
    private final JSpinner turns = spinner(200, 1, 2000, 10);
    private final JSpinner every = spinner(10, 1, 500, 1);
    private final JComboBox<String> barbarians = new JComboBox<>(new String[] {"as in file", "0", "50", "100", "150", "200"});
    private final JCheckBox peace = new JCheckBox("Eternal peace between players");
    /** Галочки побед по именам {@link PlaytestSpec#WINS}: как выбор условий при начале партии в оригинале. */
    private final Map<String, JCheckBox> wins = new LinkedHashMap<>();
    private final JCheckBox settled = new JCheckBox("Stop when no new cities for");
    private final JSpinner settledTurns = spinner(20, 1, 500, 5);
    private final JCheckBox claimed = new JCheckBox("Stop when land claimed, %");
    private final JSpinner claimedPercent = spinner(90, 1, 100, 5);
    private final JCheckBox full = new JCheckBox("Stop when no city sites left");
    private final JSpinner continents = spinner(1, 1, 20, 1);
    private final JSpinner land = spinner(40, 5, 95, 5);
    private final JSpinner islands = spinner(100, 0, 500, 25);
    private final JSpinner waters = spinner(125, 0, 500, 25);
    private final JSpinner hills = spinner(14, 0, 100, 2);
    private final JSpinner mountains = spinner(6, 0, 100, 2);
    private final JSpinner wetness = spinner(20, -100, 100, 5);
    private final JSpinner temperature = spinner(-20, -100, 100, 5);
    private final JSpinner bonus = spinner(100, 0, 500, 25);

    private final JLabel map = new JLabel("", JLabel.CENTER);
    private final JLabel mapInfo = new JLabel(" ");
    private final JSpinner previewSeed = spinner(1, 0, Integer.MAX_VALUE, 1);
    private final Timer previewTimer = new Timer(400, e -> preview());
    private int previewGeneration;

    private static final String RANDOM = "Random";
    /** Игроки по порядку: у каждого — цивилизация из файла или «Random». */
    private final JSpinner playerCount = spinner(4, 1, 31, 1);
    private final List<JComboBox<String>> slots = new ArrayList<>();
    private final JPanel slotPanel = new JPanel(new GridLayout(0, 2, 6, 2));
    private final JLabel players = new JLabel(" ");
    /** Сдвиг выбора случайных цивилизаций: «Reroll» меняет его, тот же сдвиг и seed — те же цивилизации. */
    private int reroll;
    private final List<String> civNames = new ArrayList<>();

    private final JCheckBox fileUnits = new JCheckBox();
    private final javax.swing.DefaultListModel<String> unitList = new javax.swing.DefaultListModel<>();
    private final JComboBox<String> unitChoice = new JComboBox<>();
    /** id типа юнита по его названию (в списке — названия, в спеке — id). */
    private final Map<String, String> unitIds = new LinkedHashMap<>();

    private final JComboBox<String> logPreset = new JComboBox<>(new String[] {"All", "Military", "Economy",
            "Settling", "Minimal", "Custom"});
    private final Map<Metric, JCheckBox> metrics = new LinkedHashMap<>();
    /** Флажок «вся группа» и флажки её метрик: он отмечен, когда отмечены все. */
    private final Map<JCheckBox, List<JCheckBox>> metricGroups = new LinkedHashMap<>();
    private final Map<String, JCheckBox> events = new LinkedHashMap<>();
    private final Map<String, JCheckBox> decisions = new LinkedHashMap<>();
    private final JTextField logPlayers = new JTextField("all", 14);
    private final JTextField logFrom = new JTextField(4);
    private final JTextField logTo = new JTextField(4);
    private final JCheckBox cityRows = new JCheckBox("Per-city rows (population, food, shields, trade)");
    private final JCheckBox oracle = new JCheckBox("Citizen oracle check (slow; oracle_* metrics)");
    private boolean applyingPreset;

    private final JTextField out = new JTextField(28);
    private final JCheckBox saveEvery = new JCheckBox("Save every");
    private final JSpinner saveTurns = spinner(25, 1, 1000, 5);
    private final JCheckBox mapEvery = new JCheckBox("Map image every");
    private final JSpinner mapTurns = spinner(50, 1, 1000, 10);
    private final JCheckBox saveAtEnd = new JCheckBox("Save at end");
    private final JSpinner threads = spinner(Math.max(1, Runtime.getRuntime().availableProcessors() - 1), 1, 64, 1);
    private final JButton run = new JButton("Run");
    private final JButton stop = new JButton("Stop");
    private final AtomicBoolean stopping = new AtomicBoolean();
    private final Runs runs = new Runs();
    private final JTable table = new JTable(runs);
    private final JLabel status = new JLabel(" ");
    /** Каталог и спека последнего прогона: из них открываются отчёты и сохранения. */
    private Path lastDir;
    private PlaytestSpec lastSpec;

    private Launcher(Civ3Ruleset biq) {
        super("Playtest launcher");
        this.biq = biq;
        this.root = biq.file().toAbsolutePath().getParent().getParent();
        this.specs = root.resolve("playtest").resolve("specs");
        this.worldSizes = biq.worldSizes();
        for (CivDef civ : biq.playableCivs()) {
            civNames.add(civ.name());
        }
        civNames.sort(String::compareTo);
        playerCount.setModel(new SpinnerNumberModel(4, 1, civNames.size(), 1));
        loadWorldPresets();
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        previewTimer.setRepeats(false);
        out.setText(root.resolve("playtest").resolve("target").resolve("playtests").toString());

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT));
        top.add(new JLabel("Preset"));
        top.add(preset);
        JButton saveAs = new JButton("Save spec as…");
        saveAs.addActionListener(e -> saveSpec());
        top.add(saveAs);
        top.add(Box.createHorizontalStrut(20));
        top.add(new JLabel("Rules: " + root.relativize(biq.file().toAbsolutePath())));

        JPanel columns = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.fill = GridBagConstraints.BOTH;
        c.weighty = 1;
        c.insets = new Insets(4, 4, 4, 4);
        c.weightx = 0;
        JPanel world = worldPanel();
        JScrollPane worldScroll = scroll(world);
        Dimension worldSize = new Dimension(world.getPreferredSize().width + 24, 200);
        worldScroll.setPreferredSize(worldSize);
        worldScroll.setMinimumSize(worldSize);
        columns.add(worldScroll, c);
        c.weightx = 0;
        columns.add(middlePanel(), c);
        c.weightx = 1;
        columns.add(logPanel(), c);

        JPanel bottom = new JPanel(new BorderLayout());
        bottom.add(outputPanel(), BorderLayout.NORTH);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getColumnModel().getColumn(2).setCellRenderer((t, value, selected, focus, row, column) -> {
            JProgressBar bar = new JProgressBar(0, 1000);
            bar.setValue((int) Math.round((Double) value * 1000));
            bar.setStringPainted(true);
            bar.setString(Math.round((Double) value * 100) + "%");
            return bar;
        });
        JScrollPane tableScroll = new JScrollPane(table);
        tableScroll.setPreferredSize(new Dimension(100, 150));
        bottom.add(tableScroll, BorderLayout.CENTER);
        bottom.add(runButtons(), BorderLayout.SOUTH);

        JPanel content = new JPanel(new BorderLayout());
        content.add(top, BorderLayout.NORTH);
        content.add(columns, BorderLayout.CENTER);
        content.add(bottom, BorderLayout.SOUTH);
        setContentPane(content);

        for (String spec : specNames()) {
            preset.addItem(spec);
        }
        preset.addActionListener(e -> {
            if (preset.getSelectedItem() != null) {
                load(specs.resolve(preset.getSelectedItem() + ".json"));
            }
        });
        listenForPreview();
        seeds.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                civsChanged();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                civsChanged();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                civsChanged();
            }
        });
        if (preset.getItemCount() > 0) {
            preset.setSelectedIndex(0);
        }
        logPreset.addActionListener(e -> applyLogPreset((String) logPreset.getSelectedItem()));
        applyLogPreset("All");
        pack();
        setSize(new Dimension(Math.max(getWidth(), 1300), Math.min(Math.max(getHeight(), 820), 1000)));
        setLocationRelativeTo(null);
    }

    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (ReflectiveOperationException | javax.swing.UnsupportedLookAndFeelException e) {
            // Остаётся оформление Java по умолчанию.
        }
        Civ3Ruleset biq;
        try {
            biq = Civ3Ruleset.conquests();
        } catch (RuntimeException e) {
            JOptionPane.showMessageDialog(null, e.getMessage(), "Playtest launcher", JOptionPane.ERROR_MESSAGE);
            System.exit(2);
            return;
        }
        SwingUtilities.invokeLater(() -> {
            Launcher launcher = new Launcher(biq);
            launcher.setVisible(true);
            System.out.println(READY);
            System.out.flush();
            String shot = System.getProperty("s4x.shot");
            if (shot != null) {
                // Кадр окна для проверки без глаз (playtest.cmd ui:on shot:файл.png): после мини-карты — в файл и выход.
                new Timer(6000, e -> {
                    BufferedImage image = new BufferedImage(launcher.getContentPane().getWidth(),
                            launcher.getContentPane().getHeight(), BufferedImage.TYPE_INT_RGB);
                    launcher.getContentPane().paint(image.getGraphics());
                    try {
                        javax.imageio.ImageIO.write(image, "png", Path.of(shot).toFile());
                    } catch (IOException ex) {
                        ex.printStackTrace();
                    }
                    System.exit(0);
                }).start();
            }
        });
    }

    // ---- Панели

    private JPanel worldPanel() {
        Form form = new Form();
        form.section("Game");
        form.row("Name", name);
        form.row("Seeds (1,4,9 or 1-5)", seeds);
        for (dev.game4x.civ3.Civ3Scenario.WorldSize each : worldSizes) {
            sizeChoice.addItem(String.format(Locale.ROOT, "%s — %d × %d, %d civs", each.name(), each.width(),
                    each.height(), each.civs()));
        }
        sizeChoice.addItem("Custom");
        sizeChoice.addActionListener(e -> sizeChosen());
        form.row("World size", sizeChoice);
        form.row("Map side (Custom)", size);
        form.row("Turns", turns);
        form.row("Sample every, turns", every);
        form.row("Barbarians", barbarians);
        form.wide(peace);
        form.section("Victory (none checked — nobody wins)");
        JPanel modes = new JPanel(new GridLayout(0, 2));
        VictoryParams file = biq.rules().victory();
        for (String name : PlaytestSpec.WINS) {
            JCheckBox box = new JCheckBox(winLabel(name, file));
            box.setToolTipText(winHint(name, file));
            wins.put(name, box);
            modes.add(box);
        }
        form.wide(modes);
        form.section("Stop early");
        form.row(settled, settledTurns);
        form.row(claimed, claimedPercent);
        form.wide(full);
        form.section("Map generator");
        worldPreset.addItem("Apply preset…");
        worldPresets.forEach((key, preset) -> worldPreset.addItem(key + " — " + preset.path("description").asText()));
        worldPreset.addActionListener(e -> {
            int index = worldPreset.getSelectedIndex();
            if (index > 0) {
                applyWorld(new ArrayList<>(worldPresets.values()).get(index - 1));
                worldPreset.setSelectedIndex(0);
            }
        });
        JButton reset = new JButton("Reset");
        reset.setToolTipText("World size Standard and the generator's default parameters");
        reset.addActionListener(e -> resetWorld());
        JPanel presetRow = new JPanel(new BorderLayout(4, 0));
        presetRow.add(worldPreset, BorderLayout.CENTER);
        presetRow.add(reset, BorderLayout.EAST);
        form.wide(presetRow);
        form.row("Continents", continents);
        form.row("Land, %", land);
        form.row("Islands, %", islands);
        form.row("Water bodies, %", waters);
        form.row("Hills, %", hills);
        form.row("Mountains, %", mountains);
        form.row("Wetness", wetness);
        form.row("Temperature", temperature);
        form.row("Bonus resources, %", bonus);
        form.end();
        return form.panel;
    }

    private JPanel middlePanel() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));

        JPanel preview = new JPanel(new BorderLayout(4, 4));
        preview.setBorder(BorderFactory.createTitledBorder("Map preview (before turn 1)"));
        map.setPreferredSize(new Dimension(PREVIEW_WIDTH, PREVIEW_HEIGHT));
        map.setOpaque(true);
        map.setBackground(new Color(0x1d3a5f));
        preview.add(map, BorderLayout.CENTER);
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        controls.add(new JLabel("Seed"));
        controls.add(previewSeed);
        JButton refresh = new JButton("Refresh");
        refresh.addActionListener(e -> preview());
        controls.add(refresh);
        JPanel south = new JPanel(new BorderLayout());
        south.add(controls, BorderLayout.NORTH);
        south.add(mapInfo, BorderLayout.SOUTH);
        preview.add(south, BorderLayout.SOUTH);
        panel.add(preview);

        JPanel civPanel = new JPanel(new BorderLayout(4, 4));
        civPanel.setBorder(BorderFactory.createTitledBorder("Players"));
        JPanel civControls = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        civControls.add(new JLabel("Count"));
        civControls.add(playerCount);
        playerCount.addChangeListener(e -> {
            setSlots(currentSlots());
            civsChanged();
        });
        JButton allRandom = new JButton("All random");
        allRandom.addActionListener(e -> {
            List<String> random = new ArrayList<>();
            for (int i = 0; i < slots.size(); i++) {
                random.add(RANDOM);
            }
            setSlots(random);
            civsChanged();
        });
        civControls.add(allRandom);
        JButton rerollButton = new JButton("Reroll");
        rerollButton.setToolTipText("Pick other civilizations for the Random slots");
        rerollButton.addActionListener(e -> {
            reroll++;
            civsChanged();
        });
        civControls.add(rerollButton);
        civPanel.add(civControls, BorderLayout.NORTH);
        // Строки — своей высоты, сверху: GridLayout иначе растянул бы их на всю панель.
        JPanel slotHolder = new JPanel(new BorderLayout());
        slotHolder.add(slotPanel, BorderLayout.NORTH);
        JScrollPane slotScroll = new JScrollPane(slotHolder, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        slotScroll.setPreferredSize(new Dimension(PREVIEW_WIDTH, 110));
        slotScroll.getVerticalScrollBar().setUnitIncrement(16);
        civPanel.add(slotScroll, BorderLayout.CENTER);
        players.setFont(players.getFont().deriveFont(java.awt.Font.PLAIN));
        civPanel.add(players, BorderLayout.SOUTH);
        panel.add(civPanel);

        JPanel unitPanel = new JPanel(new BorderLayout(4, 4));
        unitPanel.setBorder(BorderFactory.createTitledBorder("Start units"));
        dev.game4x.civ3.Civ3Scenario.StartUnits file = biq.startUnits();
        fileUnits.setText("As in the file: " + String.join(", ", file.units().stream().map(this::unitName).toList())
                + (file.scout() == null ? "" : "; " + unitName(file.scout()) + " for expansionists"));
        fileUnits.setSelected(true);
        fileUnits.addActionListener(e -> enableUnits());
        unitPanel.add(fileUnits, BorderLayout.NORTH);
        javax.swing.JList<String> chosen = new javax.swing.JList<>(unitList);
        chosen.setVisibleRowCount(3);
        unitPanel.add(new JScrollPane(chosen), BorderLayout.CENTER);
        for (dev.game4x.core.data.UnitDef unit : biq.units()) {
            unitIds.putIfAbsent(label(unit.id()), unit.id());
        }
        unitIds.keySet().stream().sorted().forEach(unitChoice::addItem);
        JPanel unitControls = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        unitControls.add(unitChoice);
        JButton add = new JButton("Add");
        add.addActionListener(e -> unitList.addElement((String) unitChoice.getSelectedItem()));
        JButton remove = new JButton("Remove");
        remove.addActionListener(e -> {
            int index = chosen.getSelectedIndex();
            if (index >= 0) {
                unitList.remove(index);
            }
        });
        unitControls.add(add);
        unitControls.add(remove);
        unitPanel.add(unitControls, BorderLayout.SOUTH);
        this.unitParts = List.of(chosen, add, remove, unitChoice);
        enableUnits();
        panel.add(unitPanel);
        return panel;
    }

    /** Поля своего списка стартовых юнитов: доступны, когда «как в файле» снято. */
    private List<JComponent> unitParts = List.of();

    private void enableUnits() {
        for (JComponent part : unitParts) {
            part.setEnabled(!fileUnits.isSelected());
        }
    }

    /** Название типа юнита из файла по его id или названию — id в читаемом виде («Ancient cavalry»). */
    private String unitName(String id) {
        return label(biq.unit(id).id());
    }

    private static String label(String id) {
        String text = id.replace('_', ' ');
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private JPanel logPanel() {
        JPanel panel = new JPanel(new BorderLayout(4, 4));
        panel.setBorder(BorderFactory.createTitledBorder("Logging"));
        JPanel head = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        head.add(new JLabel("Preset"));
        head.add(logPreset);
        head.add(new JLabel("— checkboxes override it"));
        panel.add(head, BorderLayout.NORTH);

        JTabbedPane tabs = new JTabbedPane();
        JPanel metricTab = new JPanel();
        metricTab.setLayout(new BoxLayout(metricTab, BoxLayout.Y_AXIS));
        for (Map.Entry<String, List<Metric>> group : Metric.GROUPS.entrySet()) {
            JPanel box = new JPanel(new GridLayout(0, 3));
            JCheckBox all = new JCheckBox(group.getKey() + " — all");
            List<JCheckBox> members = new ArrayList<>();
            for (Metric metric : group.getValue()) {
                JCheckBox each = new JCheckBox(metric.key());
                if (Metric.REQUIRED.contains(metric)) {
                    each.setSelected(true);
                    each.setEnabled(false);
                    each.setToolTipText("Always written: the summary and comparisons read it");
                }
                each.addActionListener(e -> customLog());
                metrics.put(metric, each);
                members.add(each);
                box.add(each);
            }
            metricGroups.put(all, members);
            all.addActionListener(e -> {
                for (JCheckBox each : members) {
                    if (each.isEnabled()) {
                        each.setSelected(all.isSelected());
                    }
                }
                customLog();
            });
            JPanel titled = new JPanel(new BorderLayout());
            titled.setBorder(BorderFactory.createEmptyBorder(4, 2, 4, 2));
            titled.add(all, BorderLayout.NORTH);
            titled.add(box, BorderLayout.CENTER);
            titled.setAlignmentX(Component.LEFT_ALIGNMENT);
            metricTab.add(titled);
        }
        tabs.addTab("Metrics", scroll(metricTab));

        tabs.addTab("Events", scroll(checkList(Recorder.EVENT_TYPES, events)));
        tabs.addTab("Decisions", scroll(checkList(Recorder.DECISION_KINDS, decisions)));

        Form filter = new Form();
        filter.section("Events and decisions");
        filter.row("Players (all or Rome, Greece)", logPlayers);
        filter.row("From turn", logFrom);
        filter.row("To turn", logTo);
        filter.section("Report parts");
        filter.wide(cityRows);
        filter.wide(oracle);
        filter.end();
        cityRows.addActionListener(e -> customLog());
        oracle.addActionListener(e -> customLog());
        tabs.addTab("Filter", filter.panel);
        panel.add(tabs, BorderLayout.CENTER);
        return panel;
    }

    private JPanel checkList(List<String> names, Map<String, JCheckBox> boxes) {
        JPanel panel = new JPanel(new GridLayout(0, 2));
        for (String each : names) {
            JCheckBox box = new JCheckBox(each);
            box.addActionListener(e -> customLog());
            boxes.put(each, box);
            panel.add(box);
        }
        JPanel wrap = new JPanel(new BorderLayout());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        JButton all = new JButton("All");
        all.addActionListener(e -> {
            boxes.values().forEach(box -> box.setSelected(true));
            customLog();
        });
        JButton none = new JButton("None");
        none.addActionListener(e -> {
            boxes.values().forEach(box -> box.setSelected(false));
            customLog();
        });
        buttons.add(all);
        buttons.add(none);
        wrap.add(buttons, BorderLayout.NORTH);
        wrap.add(panel, BorderLayout.CENTER);
        return wrap;
    }

    private JPanel outputPanel() {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        panel.add(new JLabel("Output"));
        panel.add(out);
        JButton browse = new JButton("…");
        browse.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser(out.getText());
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                out.setText(chooser.getSelectedFile().toString());
            }
        });
        panel.add(browse);
        panel.add(saveEvery);
        panel.add(saveTurns);
        panel.add(new JLabel("turns"));
        panel.add(mapEvery);
        panel.add(mapTurns);
        panel.add(new JLabel("turns"));
        panel.add(saveAtEnd);
        panel.add(new JLabel("Threads"));
        panel.add(threads);
        run.addActionListener(e -> runGames());
        stop.addActionListener(e -> {
            stopping.set(true);
            status.setText("Stopping: each game ends at the start of its next turn");
        });
        stop.setEnabled(false);
        panel.add(run);
        panel.add(stop);
        return panel;
    }

    private JPanel runButtons() {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        JButton summary = new JButton("Open summary");
        summary.addActionListener(e -> selected().ifPresent(base -> open(lastDir.resolve(base + ".txt"))));
        JButton json = new JButton("Open report JSON");
        json.addActionListener(e -> selected().ifPresent(base -> open(lastDir.resolve(base + ".json"))));
        JButton image = new JButton("Open map");
        image.addActionListener(e -> selected().ifPresent(base -> open(lastDir.resolve(base + ".png"))));
        JButton folder = new JButton("Open folder");
        folder.addActionListener(e -> open(lastDir != null ? lastDir : Path.of(out.getText())));
        JButton game = new JButton("Open save in game…");
        game.addActionListener(e -> openInGame());
        panel.add(summary);
        panel.add(json);
        panel.add(image);
        panel.add(folder);
        panel.add(game);
        panel.add(Box.createHorizontalStrut(20));
        panel.add(status);
        return panel;
    }

    // ---- Спека и поля

    private List<String> specNames() {
        List<String> names = new ArrayList<>();
        try (Stream<Path> files = Files.list(specs)) {
            files.map(file -> file.getFileName().toString()).filter(file -> file.endsWith(".json"))
                    .map(file -> file.substring(0, file.length() - 5)).sorted().forEach(names::add);
        } catch (IOException e) {
            status.setText("No specs in " + specs);
        }
        return names;
    }

    private void load(Path file) {
        PlaytestSpec spec;
        try {
            spec = PlaytestSpec.load(file);
        } catch (RuntimeException e) {
            error("Cannot read the spec", e);
            return;
        }
        loaded = spec;
        loading = true;
        name.setText(spec.name());
        StringBuilder list = new StringBuilder();
        for (long seed : spec.seeds()) {
            list.append(list.isEmpty() ? "" : ",").append(seed);
        }
        seeds.setText(list.toString());
        size.setValue(spec.size());
        selectSize(spec.size());
        turns.setValue(spec.turns());
        every.setValue(spec.every());
        barbarians.setSelectedItem(spec.barbarians() == null ? "as in file" : String.valueOf(spec.barbarians()));
        peace.setSelected(spec.peace());
        List<String> chosen = chosenWins(spec, biq.rules().victory());
        wins.forEach((name, box) -> box.setSelected(chosen.contains(name)));
        settled.setSelected(spec.untilSettled() != null);
        if (spec.untilSettled() != null) {
            settledTurns.setValue(spec.untilSettled());
        }
        claimed.setSelected(spec.untilClaimed() != null);
        if (spec.untilClaimed() != null) {
            claimedPercent.setValue(spec.untilClaimed());
        }
        full.setSelected(spec.untilFull());
        PlaytestSpec.MapSpec m = spec.map();
        continents.setValue(m.continents());
        land.setValue(m.land());
        islands.setValue(m.islands());
        waters.setValue(m.waters());
        hills.setValue(m.hills());
        mountains.setValue(m.mountains());
        wetness.setValue(m.wetness());
        temperature.setValue(m.temperature());
        bonus.setValue(m.bonus());
        List<String> names = new ArrayList<>();
        for (String civ : spec.civs()) {
            try {
                names.add(biq.civ(civ).name());
            } catch (Civ3Ruleset.UnknownName e) {
                status.setText(e.getMessage());
            }
        }
        playerCount.setValue(Math.max(1, names.size()));
        setSlots(names);
        reroll = 0;
        fileUnits.setSelected(spec.startUnits() == null);
        unitList.clear();
        for (String unit : spec.startUnits() == null ? List.<String>of() : spec.startUnits()) {
            try {
                unitList.addElement(unitName(unit));
            } catch (Civ3Ruleset.UnknownName e) {
                status.setText(e.getMessage());
            }
        }
        enableUnits();
        loading = false;
        civsChanged();
        saveEvery.setSelected(spec.saveEvery() != null);
        if (spec.saveEvery() != null) {
            saveTurns.setValue(spec.saveEvery());
        }
        mapEvery.setSelected(spec.mapEvery() != null);
        if (spec.mapEvery() != null) {
            mapTurns.setValue(spec.mapEvery());
        }
        if (spec.log() != null && !spec.log().equals(PlaytestSpec.LogSpec.ALL)) {
            applyLog(spec.log());
            logPreset.setSelectedItem("Custom");
        }
        previewSeed.setValue((int) spec.seeds()[0]);
        status.setText("Loaded " + root.relativize(file.toAbsolutePath()) + (spec.criteria().isEmpty() ? ""
                : " — " + spec.criteria().size() + " criteria kept from the file"));
        schedulePreview();
    }

    /** Спека из полей окна; критерии — из загруженного пресета. */
    private PlaytestSpec spec() {
        ObjectNode tree = PlaytestRun.JSON.createObjectNode();
        tree.put("name", name.getText().trim().isEmpty() ? "launcher" : name.getText().trim());
        ArrayNode list = tree.putArray("seeds");
        for (long seed : PlaytestSpec.seeds(seeds.getText())) {
            list.add(seed);
        }
        tree.put("size", (Integer) size.getValue());
        ArrayNode civList = tree.putArray("civs");
        civs(list.get(0).asLong()).forEach(civList::add);
        if (!fileUnits.isSelected()) {
            ArrayNode units = tree.putArray("startUnits");
            for (int i = 0; i < unitList.size(); i++) {
                units.add(unitIds.get(unitList.get(i)));
            }
        }
        tree.put("turns", (Integer) turns.getValue());
        tree.put("every", (Integer) every.getValue());
        String barbs = (String) barbarians.getSelectedItem();
        if (barbs != null && !barbs.startsWith("as")) {
            tree.put("barbarians", Integer.parseInt(barbs));
        }
        tree.put("peace", peace.isSelected());
        // Ни одной галочки — победы нет; иначе ровно отмеченные (условия файла как есть окно не пишет).
        ArrayNode chosenWins = tree.arrayNode();
        wins.forEach((name, box) -> {
            if (box.isSelected()) {
                chosenWins.add(name);
            }
        });
        tree.put("victory", !chosenWins.isEmpty());
        if (!chosenWins.isEmpty()) {
            tree.set("wins", chosenWins);
        }
        if (settled.isSelected()) {
            tree.put("untilSettled", (Integer) settledTurns.getValue());
        }
        if (claimed.isSelected()) {
            tree.put("untilClaimed", (Integer) claimedPercent.getValue());
        }
        tree.put("untilFull", full.isSelected());
        ObjectNode m = tree.putObject("map");
        m.put("continents", (Integer) continents.getValue());
        m.put("land", (Integer) land.getValue());
        m.put("islands", (Integer) islands.getValue());
        m.put("waters", (Integer) waters.getValue());
        m.put("hills", (Integer) hills.getValue());
        m.put("mountains", (Integer) mountains.getValue());
        m.put("wetness", (Integer) wetness.getValue());
        m.put("temperature", (Integer) temperature.getValue());
        m.put("bonus", (Integer) bonus.getValue());
        if (loaded != null) {
            tree.set("criteria", PlaytestRun.JSON.valueToTree(loaded.criteria()));
        }
        tree.set("log", PlaytestRun.JSON.valueToTree(log()));
        if (saveEvery.isSelected()) {
            tree.put("saveEvery", (Integer) saveTurns.getValue());
        }
        if (mapEvery.isSelected()) {
            tree.put("mapEvery", (Integer) mapTurns.getValue());
        }
        try {
            return PlaytestRun.JSON.treeToValue(tree, PlaytestSpec.class);
        } catch (IOException e) {
            throw new IllegalArgumentException(e.getMessage(), e);
        }
    }

    private void saveSpec() {
        PlaytestSpec spec;
        try {
            spec = spec();
        } catch (RuntimeException e) {
            error("The spec is not valid", e);
            return;
        }
        JFileChooser chooser = new JFileChooser(specs.toFile());
        chooser.setSelectedFile(specs.resolve(spec.name() + ".json").toFile());
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        Path file = chooser.getSelectedFile().toPath();
        if (Files.exists(file) && JOptionPane.showConfirmDialog(this, "Replace " + file.getFileName() + "?",
                "Save spec", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) {
            return;
        }
        try {
            spec.save(file);
            status.setText("Saved " + file);
            String base = file.getFileName().toString().replaceFirst("\\.json$", "");
            if (file.toAbsolutePath().getParent().equals(specs.toAbsolutePath())
                    && ((javax.swing.DefaultComboBoxModel<String>) preset.getModel()).getIndexOf(base) < 0) {
                preset.addItem(base);
            }
        } catch (IOException e) {
            error("Cannot save the spec", e);
        }
    }

    /**
     * Какие победы спеки отмечены: без победы — ни одной, со списком — он, «как в файле» — режимы файла и время, если у
     * файла есть предел ходов (в {@code conquests.biq} — только время).
     */
    static List<String> chosenWins(PlaytestSpec spec, VictoryParams file) {
        if (!spec.victory()) {
            return List.of();
        }
        if (spec.wins() != null) {
            return spec.wins();
        }
        List<String> names = new ArrayList<>();
        for (VictoryParams.Mode mode : VictoryParams.Mode.values()) {
            if (file.has(mode)) {
                names.add(mode.name().toLowerCase(Locale.ROOT));
            }
        }
        if (file.turnLimit() > 0) {
            names.add(PlaytestSpec.TIME);
        }
        return names;
    }

    private static String winLabel(String name, VictoryParams file) {
        String label = Character.toUpperCase(name.charAt(0)) + name.substring(1).replace('_', ' ');
        return name.equals(PlaytestSpec.TIME) ? label + " (turn " + file.turnLimit() + ")" : label;
    }

    /** Пороги из файла — подсказка к галочке. */
    private static String winHint(String name, VictoryParams file) {
        return switch (name) {
            case "domination" -> file.dominationLandPercent() + "% of land and " + file.dominationPopulationPercent()
                    + "% of population";
            case "conquest" -> "No rivals left alive";
            case "culture" -> file.cityCulture() + " culture in one city, or " + file.civCulture()
                    + " for the civ and twice any rival";
            case "victory_points" -> file.pointLimit() + " victory points";
            case "elimination" -> "A civ is out after losing " + file.citiesLost() + " cities";
            case "regicide" -> "A civ is out when it loses its king (no kings are placed at start)";
            case "mass_regicide" -> "A civ is out when it loses all its kings (no kings are placed at start)";
            case "space_race" -> "Build the spaceship; its parts can be built only with this victory";
            case PlaytestSpec.TIME -> "At turn " + file.turnLimit()
                    + " the best by victory points (if on) or score wins; reached only if Turns is at least that";
            default -> null;
        };
    }

    /** Выбор в строках игроков сейчас; строк меньше числа игроков — недостающие «Random». */
    private List<String> currentSlots() {
        List<String> current = new ArrayList<>();
        for (int i = 0; i < (Integer) playerCount.getValue(); i++) {
            current.add(i < slots.size() ? (String) slots.get(i).getSelectedItem() : RANDOM);
        }
        return current;
    }

    /** Строки игроков: по одной на {@code playerCount}, выбор — из {@code chosen} (не хватает — «Random»). */
    private void setSlots(List<String> chosen) {
        slots.clear();
        slotPanel.removeAll();
        int count = (Integer) playerCount.getValue();
        for (int i = 0; i < count; i++) {
            JComboBox<String> slot = new JComboBox<>();
            slot.addItem(RANDOM);
            civNames.forEach(slot::addItem);
            slot.setSelectedItem(i < chosen.size() && civNames.contains(chosen.get(i)) ? chosen.get(i) : RANDOM);
            slot.addActionListener(e -> civsChanged());
            slots.add(slot);
            JPanel row = new JPanel(new BorderLayout(4, 0));
            row.add(new JLabel(String.valueOf(i + 1)), BorderLayout.WEST);
            row.add(slot, BorderLayout.CENTER);
            slotPanel.add(row);
        }
        slotPanel.revalidate();
        slotPanel.repaint();
    }

    /**
     * Цивилизации игроков по порядку: выбранные как есть, «Random» — из ещё не взятых, случайно, но повторимо: от
     * первого seed спеки и сдвига {@link #reroll}. Так мини-карта и прогон видят одних и тех же игроков.
     */
    private List<String> civs(long seed) {
        List<String> chosen = currentSlots();
        List<String> free = new ArrayList<>(civNames);
        free.removeAll(chosen);
        Random random = new Random(seed * 1_000_003L + reroll);
        List<String> result = new ArrayList<>();
        for (String slot : chosen) {
            if (!slot.equals(RANDOM)) {
                result.add(slot);
            } else if (!free.isEmpty()) {
                result.add(free.remove(random.nextInt(free.size())));
            }
        }
        return result;
    }

    private void civsChanged() {
        if (loading) {
            return;
        }
        String text;
        try {
            List<String> resolved = civs(PlaytestSpec.seeds(seeds.getText())[0]);
            text = "Players: " + String.join(", ", resolved);
        } catch (RuntimeException e) {
            text = "Players: enter seeds first";
        }
        players.setText("<html>" + text + "</html>");
        schedulePreview();
    }

    // ---- Размер и пресеты мира

    private void selectSize(int side) {
        for (int i = 0; i < worldSizes.size(); i++) {
            if (worldSizes.get(i).width() == side && worldSizes.get(i).height() == side) {
                sizeChoice.setSelectedIndex(i);
                return;
            }
        }
        sizeChoice.setSelectedIndex(worldSizes.size());
    }

    /** Выбран размер мира: сторона карты из файла и, если выбирал человек, число игроков по умолчанию. */
    private void sizeChosen() {
        int index = sizeChoice.getSelectedIndex();
        boolean custom = index < 0 || index >= worldSizes.size();
        size.setEnabled(custom);
        if (custom) {
            return;
        }
        dev.game4x.civ3.Civ3Scenario.WorldSize chosen = worldSizes.get(index);
        size.setValue(chosen.width());
        if (!loading) {
            playerCount.setValue(Math.min(Math.max(1, chosen.civs()), civNames.size()));
        }
    }

    private void loadWorldPresets() {
        Path dir = root.resolve("playtest").resolve("worlds");
        com.fasterxml.jackson.databind.ObjectMapper reader = com.fasterxml.jackson.databind.json.JsonMapper.builder()
                .enable(com.fasterxml.jackson.core.json.JsonReadFeature.ALLOW_JAVA_COMMENTS).build();
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : files.filter(each -> each.toString().endsWith(".json")).sorted().toList()) {
                worldPresets.put(file.getFileName().toString().replaceFirst("\\.json$", ""),
                        reader.readTree(file.toFile()));
            }
        } catch (IOException e) {
            status.setText("No world presets: " + e.getMessage());
        }
    }

    /** Пресет мира поверх полей: меняет только названное в нём ({@code size}, поля {@code map}). */
    private void applyWorld(JsonNode preset) {
        if (preset.has("size")) {
            size.setValue(preset.get("size").asInt());
            selectSize(preset.get("size").asInt());
        }
        JsonNode m = preset.path("map");
        Map<String, JSpinner> fields = mapFields();
        m.fieldNames().forEachRemaining(key -> {
            JSpinner field = fields.get(key);
            if (field == null) {
                status.setText("Unknown map field " + key + " in a world preset");
            } else {
                field.setValue(m.get(key).asInt());
            }
        });
        schedulePreview();
    }

    /** Мир по умолчанию: размер Standard из файла (третья запись) и числа генератора по умолчанию. */
    private void resetWorld() {
        int standard = Math.min(2, worldSizes.size() - 1);
        if (standard >= 0) {
            sizeChoice.setSelectedIndex(standard);
        }
        PlaytestSpec.MapSpec defaults = PlaytestSpec.MapSpec.DEFAULT;
        continents.setValue(defaults.continents());
        land.setValue(defaults.land());
        islands.setValue(defaults.islands());
        waters.setValue(defaults.waters());
        hills.setValue(defaults.hills());
        mountains.setValue(defaults.mountains());
        wetness.setValue(defaults.wetness());
        temperature.setValue(defaults.temperature());
        bonus.setValue(defaults.bonus());
        schedulePreview();
    }

    private Map<String, JSpinner> mapFields() {
        Map<String, JSpinner> fields = new LinkedHashMap<>();
        fields.put("continents", continents);
        fields.put("land", land);
        fields.put("islands", islands);
        fields.put("waters", waters);
        fields.put("hills", hills);
        fields.put("mountains", mountains);
        fields.put("wetness", wetness);
        fields.put("temperature", temperature);
        fields.put("bonus", bonus);
        return fields;
    }

    // ---- Фильтр отчёта

    private PlaytestSpec.LogSpec log() {
        List<String> metricList = new ArrayList<>();
        boolean allMetrics = true;
        for (Map.Entry<Metric, JCheckBox> metric : metrics.entrySet()) {
            if (metric.getValue().isSelected()) {
                metricList.add(metric.getKey().key());
            } else {
                allMetrics = false;
            }
        }
        List<String> players = null;
        if (!logPlayers.getText().isBlank() && !logPlayers.getText().trim().equalsIgnoreCase("all")) {
            players = new ArrayList<>();
            for (String part : logPlayers.getText().split(",")) {
                if (!part.isBlank()) {
                    players.add(part.trim());
                }
            }
        }
        return new PlaytestSpec.LogSpec(allMetrics ? null : metricList, checked(events), checked(decisions), players,
                number(logFrom), number(logTo), cityRows.isSelected(), oracle.isSelected());
    }

    /** Отмеченные имена; все отмечены — {@code null} («все»). */
    private static List<String> checked(Map<String, JCheckBox> boxes) {
        List<String> names = new ArrayList<>();
        boxes.forEach((key, box) -> {
            if (box.isSelected()) {
                names.add(key);
            }
        });
        return names.size() == boxes.size() ? null : names;
    }

    private static Integer number(JTextField field) {
        String text = field.getText().trim();
        return text.isEmpty() ? null : Integer.valueOf(text);
    }

    private void applyLog(PlaytestSpec.LogSpec log) {
        applyingPreset = true;
        metrics.forEach((metric, box) -> box.setSelected(Metric.REQUIRED.contains(metric) || log.metrics() == null
                || log.metrics().contains(metric.key())));
        events.forEach((type, box) -> box.setSelected(log.events() == null || log.events().contains(type)));
        decisions.forEach((kind, box) -> box.setSelected(log.decisions() == null || log.decisions().contains(kind)));
        logPlayers.setText(log.players() == null ? "all" : String.join(", ", log.players()));
        logFrom.setText(log.from() == null ? "" : String.valueOf(log.from()));
        logTo.setText(log.to() == null ? "" : String.valueOf(log.to()));
        cityRows.setSelected(log.cities());
        oracle.setSelected(log.oracle());
        syncGroups();
        applyingPreset = false;
    }

    private void applyLogPreset(String name) {
        if (name == null || name.equals("Custom")) {
            return;
        }
        applyLog(logPreset(name));
    }

    /** Пресеты фильтра: с чего начать; флажки поверх делают фильтр «Custom». */
    static PlaytestSpec.LogSpec logPreset(String name) {
        return switch (name) {
            case "Military" -> new PlaytestSpec.LogSpec(groups("Army", "War", "Air, sea, bombard", "Diplomacy"),
                    List.of("city_taken", "city_destroyed", "defeated", "unit_captured", "war", "peace", "deal",
                            "deal_broken", "campaign_planned", "campaign_launched", "campaign_won",
                            "campaign_abandoned", "convoy_departed", "hunt_planned", "camp_cleared", "hunt_dropped",
                            "note"),
                    List.of("built", "gone"), null, null, null, false, false);
            case "Economy" -> new PlaytestSpec.LogSpec(groups("Cities", "Economy", "Workers", "Citizen oracle"),
                    List.of("city_founded", "tech", "era", "deal", "note"), List.of("built", "production", "work"),
                    null, null, null, true, true);
            case "Settling" -> new PlaytestSpec.LogSpec(groups("Cities", "Workers"),
                    List.of("city_founded", "colonists_sailed", "note"), List.of("built", "gone", "production"),
                    null, null, null, true, false);
            case "Minimal" -> new PlaytestSpec.LogSpec(List.of(), List.of("war", "peace", "city_taken", "defeated",
                    "note"), List.of(), null, null, null, false, false);
            default -> PlaytestSpec.LogSpec.ALL;
        };
    }

    private static List<String> groups(String... names) {
        List<String> keys = new ArrayList<>();
        for (String group : names) {
            for (Metric metric : Metric.GROUPS.get(group)) {
                keys.add(metric.key());
            }
        }
        return keys;
    }

    private void customLog() {
        syncGroups();
        if (!applyingPreset) {
            logPreset.setSelectedItem("Custom");
        }
    }

    private void syncGroups() {
        metricGroups.forEach((all, members) -> all.setSelected(members.stream().allMatch(JCheckBox::isSelected)));
    }

    // ---- Мини-карта

    private void listenForPreview() {
        ChangeListener change = e -> schedulePreview();
        for (JSpinner each : List.of(size, continents, land, islands, waters, hills, mountains, wetness,
                temperature, bonus, previewSeed)) {
            each.addChangeListener(change);
        }
    }

    private void schedulePreview() {
        previewTimer.restart();
    }

    private void preview() {
        PlaytestSpec spec;
        try {
            spec = spec();
        } catch (RuntimeException e) {
            mapInfo.setText("Cannot build the spec: " + e.getMessage());
            return;
        }
        if (spec.civs().isEmpty()) {
            mapInfo.setText("Check at least one civilization");
            return;
        }
        long seed = ((Integer) previewSeed.getValue()).longValue();
        int generation = ++previewGeneration;
        mapInfo.setText("Generating seed " + seed + "…");
        new SwingWorker<BufferedImage, Void>() {
            private String info;

            @Override
            protected BufferedImage doInBackground() {
                World world = PlaytestRun.preview(spec, seed, biq);
                int landTiles = 0;
                int tiles = world.map().grid().tileCount();
                for (int tile = 0; tile < tiles; tile++) {
                    landTiles += world.map().isWater(tile) ? 0 : 1;
                }
                info = String.format(Locale.ROOT, "Seed %d: %d × %d, land %d tiles (%d%%), %d players",
                        seed, spec.size(), spec.size(), landTiles, landTiles * 100 / Math.max(1, tiles),
                        world.playerCount());
                return MapImage.image(world);
            }

            @Override
            protected void done() {
                if (generation != previewGeneration) {
                    return;
                }
                try {
                    BufferedImage image = get();
                    double scale = Math.min((double) PREVIEW_WIDTH / image.getWidth(),
                            (double) PREVIEW_HEIGHT / image.getHeight());
                    map.setIcon(new ImageIcon(image.getScaledInstance(Math.max(1, (int) (image.getWidth() * scale)),
                            Math.max(1, (int) (image.getHeight() * scale)), Image.SCALE_SMOOTH)));
                    mapInfo.setText(info);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (java.util.concurrent.ExecutionException e) {
                    map.setIcon(null);
                    mapInfo.setText("No map: " + e.getCause().getMessage());
                }
            }
        }.execute();
    }

    // ---- Прогон

    private void runGames() {
        PlaytestSpec spec;
        Path dir;
        try {
            spec = spec();
            if (spec.civs().isEmpty()) {
                throw new IllegalArgumentException("Check at least one civilization");
            }
            dir = Path.of(out.getText().trim());
        } catch (RuntimeException e) {
            error("The spec is not valid", e);
            return;
        }
        lastDir = dir;
        lastSpec = spec;
        runs.start(spec);
        stopping.set(false);
        run.setEnabled(false);
        stop.setEnabled(true);
        boolean atEnd = saveAtEnd.isSelected();
        int threadCount = (Integer) threads.getValue();
        status.setText("Playing " + spec.seeds().length + " game(s) in " + threadCount + " thread(s)…");
        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() throws IOException {
                Files.createDirectories(dir);
                spec.save(dir.resolve(spec.name() + ".spec.json"));
                List<Playtest.Finished> games = Playtest.playAll(spec, biq, dir, atEnd, threadCount,
                        seed -> game -> {
                            SwingUtilities.invokeLater(() -> runs.progress(seed, game.played(), spec.turns()));
                            return !stopping.get();
                        });
                List<JsonNode> results = new ArrayList<>();
                int skipped = 0;
                for (Playtest.Finished game : games) {
                    if (game.run() == null) {
                        skipped++;
                        continue;
                    }
                    JsonNode result = game.run().result();
                    results.add(result);
                    SwingUtilities.invokeLater(() -> runs.finished(game.seed(), result));
                }
                if (results.size() > 1) {
                    Files.writeString(dir.resolve(spec.name() + "-series.txt"), Compare.series(results),
                            StandardCharsets.UTF_8);
                    return "Done: " + results.size() + " games; spread in " + spec.name() + "-series.txt"
                            + (skipped > 0 ? "; " + skipped + " seed(s) skipped: no map" : "");
                }
                return skipped > 0 ? "Done; " + skipped + " seed(s) skipped: the map could not be built" : "Done";
            }

            @Override
            protected void done() {
                run.setEnabled(true);
                stop.setEnabled(false);
                try {
                    status.setText(get());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (java.util.concurrent.ExecutionException e) {
                    status.setText("Failed");
                    error("The run failed", e.getCause());
                }
            }
        }.execute();
    }

    /** Имя файлов выбранной в таблице партии ({@code <спека>-<seed>}). */
    private java.util.Optional<String> selected() {
        int row = table.getSelectedRow();
        if (row < 0 && runs.getRowCount() == 1) {
            row = 0;
        }
        if (row < 0 || lastSpec == null) {
            status.setText("Select a game in the table");
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(lastSpec.name() + "-" + runs.seed(row));
    }

    /**
     * Сохранение — в прототип. Открывается копия в {@code view/}: прототип пишет отчёт и сохранение партии поверх
     * файла, который загрузил, а снимок по ходу партии должен остаться как был.
     */
    private void openInGame() {
        Path dir = lastDir != null ? lastDir : Path.of(out.getText().trim());
        JFileChooser chooser = new JFileChooser(dir.toFile());
        chooser.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("Saved games (.save)", "save"));
        selected().ifPresent(base -> chooser.setSelectedFile(dir.resolve(base + ".save").toFile()));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        Path save = chooser.getSelectedFile().toPath();
        try {
            Path view = save.toAbsolutePath().getParent().resolve("view");
            Files.createDirectories(view);
            Path copy = view.resolve(save.getFileName());
            Files.copy(save, copy, StandardCopyOption.REPLACE_EXISTING);
            ProcessBuilder game = new ProcessBuilder(Scripts.command(root, "run",
                    List.of("load:" + copy.toAbsolutePath())));
            game.directory(root.toFile());
            game.redirectErrorStream(true);
            game.redirectOutput(view.resolve("game.log").toFile());
            game.start();
            status.setText("Starting the game on " + copy.getFileName() + " (it compiles first; log: "
                    + view.resolve("game.log") + ")");
        } catch (IOException e) {
            error("Cannot start the game", e);
        }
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
        JOptionPane.showMessageDialog(this, what + ":\n" + message, "Playtest launcher", JOptionPane.ERROR_MESSAGE);
    }

    // ---- Мелочи

    private static JSpinner spinner(int value, int min, int max, int step) {
        JSpinner spinner = new JSpinner(new SpinnerNumberModel(value, min, max, step));
        ((JSpinner.DefaultEditor) spinner.getEditor()).getTextField().setColumns(5);
        return spinner;
    }

    private static JScrollPane scroll(JComponent component) {
        JScrollPane pane = new JScrollPane(component);
        pane.getVerticalScrollBar().setUnitIncrement(16);
        pane.setBorder(BorderFactory.createEmptyBorder());
        return pane;
    }

    /** Форма «подпись — поле» в два столбца с разделами. */
    private static final class Form {
        final JPanel panel = new JPanel(new GridBagLayout());
        private int row;

        void section(String title) {
            JLabel label = new JLabel(title);
            label.setFont(label.getFont().deriveFont(java.awt.Font.BOLD));
            GridBagConstraints c = constraints(0);
            c.gridwidth = 2;
            c.insets = new Insets(row == 0 ? 2 : 10, 4, 2, 4);
            panel.add(label, c);
            row++;
        }

        void row(String label, JComponent field) {
            row(new JLabel(label), field);
        }

        void row(JComponent label, JComponent field) {
            panel.add(label, constraints(0));
            GridBagConstraints c = constraints(1);
            c.fill = GridBagConstraints.HORIZONTAL;
            panel.add(field, c);
            row++;
        }

        void wide(JComponent field) {
            GridBagConstraints c = constraints(0);
            c.gridwidth = 2;
            panel.add(field, c);
            row++;
        }

        void end() {
            GridBagConstraints c = constraints(0);
            c.weighty = 1;
            panel.add(new JPanel(), c);
        }

        private GridBagConstraints constraints(int column) {
            GridBagConstraints c = new GridBagConstraints();
            c.gridx = column;
            c.gridy = row;
            c.anchor = GridBagConstraints.WEST;
            c.insets = new Insets(1, 4, 1, 4);
            return c;
        }
    }

    /** Таблица партий прогона: seed, состояние, ход, конец, вердикт. */
    private static final class Runs extends AbstractTableModel {
        private static final String[] COLUMNS = {"Seed", "Status", "Progress", "Turn", "End", "Passed", "Winner"};
        private long[] seeds = new long[0];
        private String[] status = new String[0];
        private int[] turn = new int[0];
        private int[] total = new int[0];
        private String[] end = new String[0];
        private String[] passed = new String[0];
        private String[] winner = new String[0];

        void start(PlaytestSpec spec) {
            int count = spec.seeds().length;
            seeds = spec.seeds().clone();
            status = new String[count];
            turn = new int[count];
            total = new int[count];
            end = new String[count];
            passed = new String[count];
            winner = new String[count];
            java.util.Arrays.fill(status, "waiting");
            java.util.Arrays.fill(total, spec.turns());
            java.util.Arrays.fill(end, "");
            java.util.Arrays.fill(passed, "");
            java.util.Arrays.fill(winner, "");
            fireTableDataChanged();
        }

        long seed(int row) {
            return seeds[row];
        }

        void progress(long seed, int played, int turns) {
            int row = row(seed);
            if (row >= 0 && !"done".equals(status[row])) {
                status[row] = "playing";
                turn[row] = played;
                total[row] = turns;
                fireTableRowsUpdated(row, row);
            }
        }

        void finished(long seed, JsonNode result) {
            int row = row(seed);
            if (row >= 0) {
                status[row] = "done";
                turn[row] = result.path("turnsPlayed").asInt();
                end[row] = result.path("end").asText();
                passed[row] = result.path("passed").asBoolean() ? "yes" : "NO";
                winner[row] = result.path("winner").asText("");
                if (!"turn limit".equals(end[row])) {
                    total[row] = turn[row];
                }
                fireTableRowsUpdated(row, row);
            }
        }

        private int row(long seed) {
            for (int i = 0; i < seeds.length; i++) {
                if (seeds[i] == seed) {
                    return i;
                }
            }
            return -1;
        }

        @Override
        public int getRowCount() {
            return seeds.length;
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Class<?> getColumnClass(int column) {
            return column == 2 ? Double.class : Object.class;
        }

        @Override
        public Object getValueAt(int row, int column) {
            return switch (column) {
                case 0 -> seeds[row];
                case 1 -> status[row];
                case 2 -> total[row] == 0 ? 0.0 : Math.min(1.0, (double) turn[row] / total[row]);
                case 3 -> turn[row] + " / " + total[row];
                case 4 -> end[row];
                case 5 -> passed[row];
                default -> winner[row];
            };
        }
    }
}
