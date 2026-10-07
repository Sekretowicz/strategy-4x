package dev.game4x.assets.civ3;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class Civ3UnitArtTest {

    @TempDir
    Path root;

    private Path write(String path, String text) throws IOException {
        Path file = root.resolve(path);
        Files.createDirectories(file.getParent());
        return Files.writeString(file, text);
    }

    @Test
    void expansionIniFindsClipsLeftInTheBaseGame() throws IOException {
        // Так лежит Infantry: в Play the World один INI, ролики и звуки — в базовой игре.
        write("civ3PTW/Art/Units/Infantry/Infantry.INI",
                "[Animations]\nDEFAULT=InfantryDefault.flc\nRUN=InfantryRun.flc\nWALK=\n"
                        + "[Sound Effects]\nDEATH=InfantryDeath.wav\n");
        write("Art/Units/Infantry/Infantry.INI", "[Animations]\nDEFAULT=Old.flc\n");
        Path run = write("Art/Units/Infantry/infantryrun.flc", "");
        Path death = write("Art/Units/Infantry/InfantryDeath.wav", "");

        Civ3UnitArt art = Civ3UnitArt.find(root, "Infantry").orElseThrow();

        assertThat(art.animation(Civ3UnitArt.RUN)).contains(run);
        assertThat(art.animation(Civ3UnitArt.DEFAULT)).isEmpty();
        assertThat(art.animation("WALK")).isEmpty();
        assertThat(art.sound(Civ3UnitArt.DEATH)).containsExactly(new Civ3UnitArt.Cue(death, 0));
    }

    @Test
    void iniMayPointIntoAnotherUnitFolder() throws IOException {
        write("civ3PTW/Art/Units/King/king.ini",
                "[Animations]\nDEFAULT=..\\Leader Ancient Times\\LeaderDefault.flc\n");
        Path clip = write("Art/Units/Leader Ancient Times/LeaderDefault.flc", "");

        Civ3UnitArt art = Civ3UnitArt.find(List.of(root.resolve("civ3PTW"), root), "King").orElseThrow();

        assertThat(art.animation(Civ3UnitArt.DEFAULT)).contains(clip);
    }
}
