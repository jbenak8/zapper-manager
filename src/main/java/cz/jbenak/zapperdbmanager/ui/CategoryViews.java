package cz.jbenak.zapperdbmanager.ui;

import cz.jbenak.zapperdbmanager.store.Category;
import javafx.scene.control.Labeled;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Small pieces of the user interface showing categories: the coloured dot, the chip and the menu items.
 */
final class CategoryViews {

    /** Text of the choice which clears the category. */
    static final String NONE = "Bez kategorie";

    private CategoryViews() {
    }

    /**
     * @return small circle in the colour of the category; an empty outline for {@code null}.
     */
    static Region dot(Category category) {
        Region dot = new Region();
        dot.getStyleClass().add("category-dot");
        paint(dot, category);
        return dot;
    }

    /**
     * Gives the dot the colour of the category.
     */
    static void paint(Region dot, Category category) {
        dot.getStyleClass().remove("category-dot-empty");
        if (category == null) {
            dot.setStyle(null);
            dot.getStyleClass().add("category-dot-empty");
        } else {
            dot.setStyle("-fx-background-color: " + safeColor(category.color()) + ";");
        }
    }

    /**
     * Shows the category in a label as a coloured dot followed by its name; nothing for {@code null}.
     */
    static void show(Labeled label, Category category) {
        if (category == null) {
            label.setText(null);
            label.setGraphic(null);
        } else {
            label.setText(category.name());
            label.setGraphic(dot(category));
        }
    }

    /**
     * Fills a menu with one item per category, an item clearing the category and an item opening the
     * management of categories.
     *
     * @param assign called with the chosen category, {@code null} for "no category"
     * @param manage called when the user wants to edit the list of categories
     */
    static void fill(List<MenuItem> items, List<Category> categories, Consumer<Category> assign, Runnable manage) {
        items.clear();
        for (Category category : categories) {
            MenuItem item = new MenuItem(category.name(), dot(category));
            item.setOnAction(event -> assign.accept(category));
            items.add(item);
        }
        MenuItem none = new MenuItem(NONE, dot(null));
        none.setOnAction(event -> assign.accept(null));
        MenuItem edit = new MenuItem("Spravovat kategorie…");
        edit.setOnAction(event -> manage.run());
        items.add(none);
        items.add(new SeparatorMenuItem());
        items.add(edit);
    }

    static void fill(Menu menu, List<Category> categories, Consumer<Category> assign, Runnable manage) {
        if (menu != null) {
            fill(menu.getItems(), categories, assign, manage);
        }
    }

    /**
     * @return the colour when it is a valid web colour, a neutral grey otherwise (the value goes to CSS).
     */
    static String safeColor(String color) {
        try {
            return toWeb(Color.web(color));
        } catch (IllegalArgumentException | NullPointerException e) {
            return "#8B8D98";
        }
    }

    /**
     * @return colour in the form {@code #RRGGBB}.
     */
    static String toWeb(Color color) {
        return String.format(Locale.ROOT, "#%02X%02X%02X", (int) Math.round(color.getRed() * 255),
                (int) Math.round(color.getGreen() * 255), (int) Math.round(color.getBlue() * 255));
    }
}
