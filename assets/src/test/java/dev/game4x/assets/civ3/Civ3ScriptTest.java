package dev.game4x.assets.civ3;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class Civ3ScriptTest {

    @TempDir
    Path root;

    private static Civ3Script script(String text) {
        return Civ3Script.parse(text.lines().toList());
    }

    @Test
    void advisorMessageHasAdvisorMoodAndText() {
        Civ3Script script = script("""
                ; Dialog box scripts
                #HURRY_CANNOT
                #advisor Domestic Sad
                We cannot hurry $IMPROVEMENT_WONDER_OR_UNIT0.

                #DISORDERNEWS
                #advisor Sad
                $CITY0 in flames. Film at eleven.
                """);

        Civ3Script.Popup popup = script.popup("hurry_cannot").orElseThrow();
        assertThat(popup.advisor()).isEqualTo("domestic");
        assertThat(popup.mood()).isEqualTo("sad");
        assertThat(popup.text()).containsExactly("We cannot hurry $IMPROVEMENT_WONDER_OR_UNIT0.");
        assertThat(popup.items()).isEmpty();
        assertThat(script.popup("DISORDERNEWS").orElseThrow().advisor()).isEmpty();
        assertThat(script.popup("DISORDERNEWS").orElseThrow().mood()).isEqualTo("sad");
        assertThat(script.popup("NO_SUCH")).isEmpty();
        assertThat(script.size()).isEqualTo(2);
    }

    @Test
    void choiceHasWidthItemsAndActiveItem() {
        Civ3Script script = script("""
                #CHANGEMOBILIZATION
                #xs 400
                Set mobilization level to...
                #itemlist
                Normalcy
                War-Time
                #active 1
                """);

        Civ3Script.Popup popup = script.popup("CHANGEMOBILIZATION").orElseThrow();
        assertThat(popup.width()).isEqualTo(400);
        assertThat(popup.text()).containsExactly("Set mobilization level to...");
        assertThat(popup.items()).containsExactly("Normalcy", "War-Time");
        assertThat(popup.itemIds()).containsExactly(0, 1);
        assertThat(popup.active()).isEqualTo(1);
    }

    @Test
    void caretStartsNewLineAndItemIndexRenumbersItems() {
        Civ3Script script = script("""
                #DISORDER_REPORT
                #map_center 1
                #advisor Domestic Angry
                #wave 1
                #caption Riots
                #popup_center
                #text
                $CITY1 has basically
                [Shut Down].
                ^The people are rioting!
                ^^What shall we do?
                #itemlist
                Don't worry about it.
                #itemindex 2
                Zoom to $CITY1.
                """);

        Civ3Script.Popup popup = script.popup("DISORDER_REPORT").orElseThrow();
        assertThat(popup.caption()).isEqualTo("Riots");
        assertThat(popup.centered()).isTrue();
        assertThat(popup.text()).containsExactly("$CITY1 has basically [Shut Down].", "The people are rioting!",
                "^What shall we do?");
        assertThat(popup.itemIds()).containsExactly(0, 2);
    }

    @Test
    void fillSubstitutesByNumberAndDropsLinksAndForms() {
        assertThat(Civ3Script.fill("We cannot hurry $IMPROVEMENT_WONDER_OR_UNIT0.", "Intelligence Agency"))
                .isEqualTo("We cannot hurry Intelligence Agency.");
        assertThat(Civ3Script.fill("Zoom to $CITY1, $NAME0.", "Sir", "Rome")).isEqualTo("Zoom to Rome, Sir.");
        assertThat(Civ3Script.fill("No $LINK<hurrying production=GCON_Hurry> in $CITY3.")).isEqualTo(
                "No hurrying production in $CITY3.");
        // Под одним номером — разные значения: каждое находит свой заполнитель; число выбирает форму слова.
        assertThat(Civ3Script.fill("$RULER_TITLE0, there $<#0:is:are> $NUM0 $<#0:resister:resisters> in $CITY1.",
                "RULER_TITLE0=Sire", "NUM0=2", "CITY1=Guam")).isEqualTo("Sire, there are 2 resisters in Guam.");
        assertThat(Civ3Script.fill("There $<#0:is:are> $NUM0 $<#0:resister:resisters>.", "NUM0=1"))
                .isEqualTo("There is 1 resister.");
        assertThat(Civ3Script.fill("The $FACTION0 $<0:has:have> $NUM1 gold.", "Romans", "5"))
                .isEqualTo("The Romans has 5 gold.");
        assertThat(Civ3Script.plain("{Bold} and [italic]")).isEqualTo("Bold and italic");
    }

    @Test
    void readsFirstFileFoundWhateverItsCase() throws IOException {
        Path file = root.resolve("text/Script.txt");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "#A\r\nFirst\r\n#A\r\nSecond\r\n");

        Civ3Script script = Civ3Script.read(List.of(root.resolve("missing"), root));

        assertThat(script.popup("A").orElseThrow().text()).containsExactly("First");
        assertThat(Civ3Script.read(List.of(root.resolve("missing"))).size()).isZero();
    }
}
