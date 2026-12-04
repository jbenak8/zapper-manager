package cz.jbenak.zapperdbmanager.service;

/**
 * Restriction of lists and search results to one category.
 *
 * @param kind       what is let through
 * @param categoryId identifier of the category for {@link Kind#CATEGORY}, otherwise {@code null}
 */
public record CategoryFilter(Kind kind, Long categoryId) {

    /** Kinds of the filter. */
    public enum Kind {
        /** No restriction. */
        ALL,
        /** Only rows which have no category yet. */
        UNCATEGORIZED,
        /** Only rows of one category. */
        CATEGORY
    }

    public static final CategoryFilter ALL = new CategoryFilter(Kind.ALL, null);
    public static final CategoryFilter UNCATEGORIZED = new CategoryFilter(Kind.UNCATEGORIZED, null);

    public static CategoryFilter of(long categoryId) {
        return new CategoryFilter(Kind.CATEGORY, categoryId);
    }

    public boolean isAll() {
        return kind == Kind.ALL;
    }

    public boolean isCategory() {
        return kind == Kind.CATEGORY;
    }

    /**
     * @param elementCategoryId category of a row or {@code null} when it has none
     * @return true when a row with that category passes the filter
     */
    public boolean matches(Long elementCategoryId) {
        return switch (kind) {
            case ALL -> true;
            case UNCATEGORIZED -> elementCategoryId == null;
            case CATEGORY -> categoryId.equals(elementCategoryId);
        };
    }
}
