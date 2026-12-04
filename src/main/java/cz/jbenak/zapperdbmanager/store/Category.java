package cz.jbenak.zapperdbmanager.store;

/**
 * Category of a named row (virus, bacterium, ...). Categories are kept in the database of the program.
 *
 * @param id       identifier in the database
 * @param name     name shown to the user
 * @param color    colour of the mark as a web colour, e.g. {@code #E5484D}
 * @param position order in lists and menus
 */
public record Category(long id, String name, String color, int position) {

    public Category withName(String newName) {
        return new Category(id, newName, color, position);
    }

    public Category withColor(String newColor) {
        return new Category(id, name, newColor, position);
    }

    public Category withPosition(int newPosition) {
        return new Category(id, name, color, newPosition);
    }
}
