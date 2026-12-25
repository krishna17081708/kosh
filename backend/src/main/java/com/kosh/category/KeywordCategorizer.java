package com.kosh.category;

import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Whole-word keyword match on the note, case-insensitive. Deterministic and explainable: the same note always
 * gets the same category, and anyone can see why.
 *
 * Whole words, not substrings: "parents" must not become RENT, "automatic" must not become TRAVEL ("auto").
 * Cost: plurals and typos ("rents", "lunchh") are missed; the note is free text, so some OTHER is expected.
 *
 * Order matters when a note matches two categories ("rent and electricity bill"): the first category in this
 * map wins. RENT first, because it is usually the biggest and most specific payment.
 */
@Component
public class KeywordCategorizer implements Categorizer {

    private static final Map<Category, Set<String>> KEYWORDS = new LinkedHashMap<>();

    static {
        KEYWORDS.put(Category.RENT, words("rent", "landlord", "deposit", "pg", "hostel"));
        KEYWORDS.put(Category.BILLS, words("bill", "bills", "electricity", "water", "internet", "wifi", "broadband",
                "recharge", "mobile", "phone", "gas", "emi"));
        KEYWORDS.put(Category.FOOD, words("food", "lunch", "dinner", "breakfast", "snacks", "tea", "coffee", "chai",
                "pizza", "biryani", "restaurant", "canteen", "mess", "groceries", "grocery"));
        KEYWORDS.put(Category.TRAVEL, words("travel", "trip", "cab", "taxi", "auto", "uber", "ola", "bus", "train",
                "metro", "flight", "petrol", "fuel", "ticket", "tickets"));
        KEYWORDS.put(Category.SHOPPING, words("shopping", "clothes", "shoes", "gift", "gifts", "amazon", "flipkart",
                "books", "electronics"));
    }

    private static Set<String> words(String... w) {
        return Set.of(w);
    }

    @Override
    public Category categorize(String note) {
        if (note == null || note.isBlank()) return Category.OTHER;
        // Locale.ROOT: lower-casing must not depend on the server's language (Turkish "I" → "ı" is the classic bug).
        Set<String> tokens = Arrays.stream(note.toLowerCase(Locale.ROOT).split("[^a-z0-9]+"))
                .filter(t -> !t.isEmpty())
                .collect(Collectors.toSet());
        for (Map.Entry<Category, Set<String>> entry : KEYWORDS.entrySet()) {
            if (entry.getValue().stream().anyMatch(tokens::contains)) return entry.getKey();
        }
        return Category.OTHER;
    }
}
