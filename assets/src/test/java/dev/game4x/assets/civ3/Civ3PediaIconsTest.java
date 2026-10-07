package dev.game4x.assets.civ3;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class Civ3PediaIconsTest {

    @TempDir
    Path root;

    private void write(String path, String text) throws IOException {
        Path file = root.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    @Test
    void entryGivesItsFirstPictureWithForwardSlashes() throws IOException {
        write("Text/PediaIcons.txt", "####################\n# Small Tech Icons\n####################\n\n"
                + "#TECH_Alphabet\r\nArt\\tech chooser\\Icons\\01-alphabet-small.pcx\r\n"
                + "#TECH_Alphabet_LARGE\r\nArt\\tech chooser\\Icons\\01-alphabet-large.pcx\r\n"
                + "#ICON_BLDG_Palace\nSINGLE\nart\\a.pcx\nart\\b.pcx\n");

        Civ3PediaIcons icons = Civ3PediaIcons.read(List.of(root));

        assertThat(icons.first("tech_alphabet")).contains("Art/tech chooser/Icons/01-alphabet-small.pcx");
        assertThat(icons.first("TECH_Alphabet_LARGE")).contains("Art/tech chooser/Icons/01-alphabet-large.pcx");
        assertThat(icons.first("TECH_Writing")).isEmpty();
        assertThat(icons.lines("ICON_BLDG_Palace")).containsExactly("SINGLE", "art/a.pcx", "art/b.pcx");
        assertThat(icons.lines("ICON_BLDG_Granary")).isEmpty();
        assertThat(icons.first(" Small Tech Icons")).isEmpty();
    }

    @Test
    void firstFileInSearchOrderWinsWhole() throws IOException {
        // У сценария файл свой и полный: записи базовой игры к нему не подмешиваются.
        write("scenario/text/Pediaicons.txt", "#TECH_Alphabet\nArt\\own.pcx\n");
        write("Text/PediaIcons.txt", "#TECH_Alphabet\nArt\\base.pcx\n#TECH_Writing\nArt\\writing.pcx\n");

        Civ3PediaIcons icons = Civ3PediaIcons.read(List.of(root.resolve("scenario"), root));

        assertThat(icons.first("TECH_Alphabet")).contains("Art/own.pcx");
        assertThat(icons.first("TECH_Writing")).isEmpty();
        assertThat(Civ3PediaIcons.read(List.of(root.resolve("missing"))).first("TECH_Alphabet")).isEmpty();
    }
}
