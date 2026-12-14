package com.douglas.riggs.importer;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class IngredientNamesTest {

    @Test
    void splitsPreparationNoteFromName() {
        var n = IngredientNames.normalize("free-range egg, beaten");
        assertThat(n.name()).isEqualTo("Free-range egg");
        assertThat(n.note()).isEqualTo("beaten");
    }

    @Test
    void collapsesWhitespaceAndKeepsExistingCapitals() {
        var n = IngredientNames.normalize("  Black   Eyed Peas ");
        assertThat(n.name()).isEqualTo("Black Eyed Peas");
        assertThat(n.note()).isNull();
    }

    @Test
    void capitalizesAllLowerCaseNames() {
        assertThat(IngredientNames.normalize("jamón ibérico").name()).isEqualTo("Jamón ibérico");
    }

    @Test
    void keepsParenthesesInTheName() {
        assertThat(IngredientNames.normalize("Hispi (sweetheart) Cabbage").name()).isEqualTo("Hispi (sweetheart) Cabbage");
    }

    @Test
    void exactNameComesFirstThenSingularThenPlural() {
        assertThat(IngredientNames.lookupKeys("Chicken Breasts"))
                .startsWith("chicken breasts", "chicken breast");
        assertThat(IngredientNames.lookupKeys("Chicken Breast"))
                .startsWith("chicken breast").contains("chicken breasts");
    }

    @Test
    void handlesIesAndEsEndings() {
        assertThat(IngredientNames.lookupKeys("Cherries")).contains("cherry");
        assertThat(IngredientNames.lookupKeys("Tomatoes")).contains("tomato");
        assertThat(IngredientNames.lookupKeys("Radish")).contains("radishes");
        assertThat(IngredientNames.lookupKeys("Cherry")).contains("cherries");
    }

    @Test
    void doesNotChopWordsThatMerelyEndInSs() {
        assertThat(IngredientNames.lookupKeys("Watercress")).doesNotContain("watercres");
    }
}
