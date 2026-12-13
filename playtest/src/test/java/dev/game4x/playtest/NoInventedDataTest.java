package dev.game4x.playtest;

import dev.game4x.civ3.Civ3Ruleset;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * В модуле плейтеста игровые данные не пишутся руками: ни один исходник не создаёт определений юнитов,
 * цивилизаций, технологий, построек, рельефа, ресурсов, форм правления и чисел правил — они приходят только из
 * {@link Civ3Ruleset}. Подмена правил спекой идёт через {@code GameRules.with...} и записана в отчёте.
 */
class NoInventedDataTest {

    private static final String[] DEFINITIONS = {"UnitDef", "CivDef", "TechDef", "BuildingDef", "TerrainDef",
            "ResourceDef", "GovernmentDef", "GameRules", "ExperienceLevel", "JobDef"};

    @Test
    void sourcesCreateNoDefinitions() throws IOException {
        Pattern forbidden = Pattern.compile("new\\s+(" + String.join("|", DEFINITIONS) + ")\\s*\\(");
        List<String> found = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src"))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).sorted().toList()) {
                List<String> lines = Files.readAllLines(file);
                for (int line = 0; line < lines.size(); line++) {
                    if (forbidden.matcher(lines.get(line)).find()) {
                        found.add(file + ":" + (line + 1) + " " + lines.get(line).trim());
                    }
                }
            }
        }
        assertThat(found).as("game data in playtests comes only from " + Civ3Ruleset.FILE).isEmpty();
    }
}
