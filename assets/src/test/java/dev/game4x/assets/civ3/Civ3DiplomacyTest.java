package dev.game4x.assets.civ3;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class Civ3DiplomacyTest {

    private static Civ3Diplomacy parse(String text) {
        return Civ3Diplomacy.parse(text.lines().toList());
    }

    @Test
    void repliesComeInBlocksByMoodAndVariant() {
        Civ3Diplomacy text = parse("""
                ; $PLAYER0 = player's name
                #AIPROPOSALRESPONSE
                #civ 0
                #power 0
                #mood 1
                #random 2
                "Let us hear your idea..."
                "What do you suggest?"
                "I'm listening..."
                "Go ahead, $PLAYER0."
                "Hurry up."
                "Well?"
                """);

        Civ3Diplomacy.Section section = text.section("aiProposalResponse").orElseThrow();

        assertThat(section.line(5, 0, Civ3Diplomacy.FRIENDLY, 1)).contains("What do you suggest?");
        assertThat(section.line(5, 2, Civ3Diplomacy.NEUTRAL, 0)).contains("I'm listening...");
        assertThat(section.line(0, 0, Civ3Diplomacy.HOSTILE, 3)).contains("Well?");
        assertThat(Civ3Diplomacy.fill(section, section.line(0, 0, Civ3Diplomacy.NEUTRAL, 1).orElseThrow(),
                Map.of(Civ3Diplomacy.OUR_LEADER, "Lincoln"))).isEqualTo("Go ahead, Lincoln.");
    }

    @Test
    void civBlocksComeFirstAndFallBackToTheCommonOne() {
        Civ3Diplomacy text = parse("""
                ; $PLAYER0 = player's name
                ; $AI3 = AI's name
                ; $CIVNAME4 = AI's Civ
                ; $CIVADJ5 = AI's people (ADJ)
                ; $CIVADJ6 = AI's people (NOUN)
                #AIPEACEGREETINGS
                #civ 1
                #power 0
                #mood 0
                #random 2
                "Greetings."
                "Hello, $PLAYER0."
                “$AI3 of the $CIVADJ6 greets you.”
                "The $CIVADJ5 people of $CIVNAME4 greet you."
                """);

        Civ3Diplomacy.Section section = text.section("AIPEACEGREETINGS").orElseThrow();
        Map<String, String> values = Map.of(Civ3Diplomacy.OUR_LEADER, "Lincoln", Civ3Diplomacy.THEIR_LEADER, "Caesar",
                Civ3Diplomacy.THEIR_CIV, "Rome", Civ3Diplomacy.THEIR_ADJECTIVE, "Roman",
                Civ3Diplomacy.THEIR_NOUN, "Romans");

        assertThat(Civ3Diplomacy.fill(section, section.line(1, 0, 0, 0).orElseThrow(), values))
                .isEqualTo("Caesar of the Romans greets you.");
        assertThat(Civ3Diplomacy.fill(section, section.line(1, 0, 0, 1).orElseThrow(), values))
                .isEqualTo("The Roman people of Rome greet you.");
        // Цивилизации 7 в записи нет — общий блок.
        assertThat(section.line(7, 0, 0, 0)).contains("Greetings.");
    }

    @Test
    void listsAndNamelessVariables() {
        Civ3Diplomacy text = parse("""
                #USEROFFER
                #civ 0
                #power 0
                #mood 1
                #random 1
                "Will you kindly accept this deal?"
                "Will you accept this deal, $LEADER0?"
                "Will you accept this deal?"

                #GOLD
                Per Turn
                Lump Sum
                """);

        Civ3Diplomacy.Section offer = text.section("USEROFFER").orElseThrow();

        assertThat(Civ3Diplomacy.fill(offer, offer.line(0, 0, Civ3Diplomacy.NEUTRAL, 0).orElseThrow(),
                Map.of(Civ3Diplomacy.THEIR_LEADER, "Chiang Kai-shek")))
                .isEqualTo("Will you accept this deal, Chiang Kai-shek?");
        assertThat(text.list("gold")).containsExactly("Per Turn", "Lump Sum");
        assertThat(text.list("missing")).isEmpty();
        assertThat(text.size()).isEqualTo(2);
    }
}
