package cz.jbenak.zapperdbmanager.store;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads and writes the list of categories.
 */
public final class CategoryRepository {

    private final AppDatabase database;

    public CategoryRepository(AppDatabase database) {
        this.database = database;
    }

    /**
     * @return all categories in their order.
     */
    public List<Category> findAll() throws SQLException {
        return database.transaction(connection -> {
            List<Category> categories = new ArrayList<>();
            try (Statement statement = connection.createStatement();
                 ResultSet result = statement.executeQuery(
                         "SELECT id, name, color, position FROM category ORDER BY position, id")) {
                while (result.next()) {
                    categories.add(new Category(result.getLong(1), result.getString(2), result.getString(3),
                            result.getInt(4)));
                }
            }
            return categories;
        });
    }

    /**
     * Adds a category to the end of the list.
     */
    public Category insert(String name, String color) throws SQLException {
        return database.transaction(connection -> {
            int position;
            try (Statement statement = connection.createStatement();
                 ResultSet result = statement.executeQuery("SELECT COALESCE(MAX(position), -1) + 1 FROM category")) {
                position = result.next() ? result.getInt(1) : 0;
            }
            try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO category (name, color, position) VALUES (?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                insert.setString(1, name);
                insert.setString(2, color);
                insert.setInt(3, position);
                insert.executeUpdate();
                try (ResultSet keys = insert.getGeneratedKeys()) {
                    if (!keys.next()) {
                        throw new SQLException("Category was not stored");
                    }
                    return new Category(keys.getLong(1), name, color, position);
                }
            }
        });
    }

    /**
     * Stores the name, colour and position of the given categories.
     */
    public void update(List<Category> categories) throws SQLException {
        database.transaction(connection -> {
            try (PreparedStatement update = connection.prepareStatement(
                    "UPDATE category SET name = ?, color = ?, position = ? WHERE id = ?")) {
                for (Category category : categories) {
                    update.setString(1, category.name());
                    update.setString(2, category.color());
                    update.setInt(3, category.position());
                    update.setLong(4, category.id());
                    update.addBatch();
                }
                update.executeBatch();
            }
            return null;
        });
    }

    /**
     * Deletes the category; rows which had it stay without a category.
     */
    public void delete(long id) throws SQLException {
        database.transaction(connection -> {
            try (PreparedStatement delete = connection.prepareStatement("DELETE FROM category WHERE id = ?")) {
                delete.setLong(1, id);
                delete.executeUpdate();
            }
            return null;
        });
    }
}
