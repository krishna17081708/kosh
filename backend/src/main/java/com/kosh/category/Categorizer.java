package com.kosh.category;

/**
 * Turns a transfer's note into a spending category (PLAN §8). An interface, so the transfer code depends on the
 * IDEA "something categorises notes", not on keyword matching (dependency inversion). A smarter implementation
 * could replace KeywordCategorizer in v2 without touching TransferFacade.
 */
public interface Categorizer {

    /** Never null: a note that matches nothing, or no note at all, is OTHER. */
    Category categorize(String note);
}
