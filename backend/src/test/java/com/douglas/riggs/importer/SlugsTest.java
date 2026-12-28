package com.douglas.riggs.importer;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SlugsTest {

    @Test
    void lowercasesAndHyphenates() {
        assertThat(Slugs.slugify("Grandma's Chicken & Rice!", 100)).isEqualTo("grandma-s-chicken-rice");
    }

    @Test
    void stripsAccents() {
        assertThat(Slugs.slugify("Crème Brûlée", 100)).isEqualTo("creme-brulee");
    }

    @Test
    void neverReturnsEmpty() {
        assertThat(Slugs.slugify("!!!", 100)).isEqualTo("recipe");
        assertThat(Slugs.slugify(null, 100)).isEqualTo("recipe");
    }

    @Test
    void truncatesWithoutTrailingHyphen() {
        String slug = Slugs.slugify("aaaa bbbb cccc", 10);
        assertThat(slug).hasSizeLessThanOrEqualTo(10).doesNotEndWith("-");
    }
}
