package com.snidel.store.review.api;

import java.util.Collection;
import java.util.Map;

public interface ReviewApi {

    /**
     * Compact Vietnamese review/fit summary keyed by product slug, only for products that
     * currently have published reviews. Used to ground AI Stylist size advice in real feedback.
     */
    Map<String, String> buildSummaryTexts(Collection<String> slugs);
}
