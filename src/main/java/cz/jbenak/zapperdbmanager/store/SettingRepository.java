package cz.jbenak.zapperdbmanager.store;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;

/**
 * Reads and writes the settings of the program kept in its database.
 */
public final class SettingRepository {

    private final AppDatabase database;

    public SettingRepository(AppDatabase database) {
        this.database = database;
    }

    public Optional<String> find(String name) throws SQLException {
        return database.transaction(connection -> {
            try (PreparedStatement select = connection.prepareStatement(
                    "SELECT value FROM setting WHERE name = ?")) {
                select.setString(1, name);
                try (ResultSet result = select.executeQuery()) {
                    return result.next() ? Optional.of(result.getString(1)) : Optional.empty();
                }
            }
        });
    }

    /**
     * Stores the value; {@code null} or a blank value removes the setting.
     */
    public void store(String name, String value) throws SQLException {
        database.transaction(connection -> {
            try (PreparedStatement delete = connection.prepareStatement("DELETE FROM setting WHERE name = ?")) {
                delete.setString(1, name);
                delete.executeUpdate();
            }
            if (value != null && !value.isBlank()) {
                try (PreparedStatement insert = connection.prepareStatement(
                        "INSERT INTO setting (name, value) VALUES (?, ?)")) {
                    insert.setString(1, name);
                    insert.setString(2, value.strip());
                    insert.executeUpdate();
                }
            }
            return null;
        });
    }
}
