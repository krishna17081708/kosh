package com.kosh.category;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class KeywordCategorizerTest {

    private final Categorizer categorizer = new KeywordCategorizer();

    @Test
    void matchesWholeWordsCaseInsensitively() {
        assertEquals(Category.FOOD, categorizer.categorize("Lunch at the canteen"));
        assertEquals(Category.TRAVEL, categorizer.categorize("UBER to station"));
        assertEquals(Category.BILLS, categorizer.categorize("wifi + electricity"));
        assertEquals(Category.SHOPPING, categorizer.categorize("birthday gift"));
        assertEquals(Category.RENT, categorizer.categorize("December rent"));
    }

    @Test
    void substringsDoNotCountAndUnknownOrEmptyIsOther() {
        assertEquals(Category.OTHER, categorizer.categorize("for my parents"), "'parents' contains 'rent'");
        assertEquals(Category.OTHER, categorizer.categorize("automatic payment"), "'automatic' contains 'auto'");
        assertEquals(Category.OTHER, categorizer.categorize("thanks!"));
        assertEquals(Category.OTHER, categorizer.categorize(null));
        assertEquals(Category.OTHER, categorizer.categorize("   "));
    }

    @Test
    void whenTwoCategoriesMatchTheFirstInPriorityOrderWins() {
        assertEquals(Category.RENT, categorizer.categorize("rent and electricity bill"));
        assertEquals(Category.FOOD, categorizer.categorize("dinner then cab home"));
    }
}
