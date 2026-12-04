package cz.jbenak.zapperdbmanager.store;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Reads and writes the categories and looked-up information of the rows of frequency files.
 * Every record refers to the name of the file and to the line of the row in it.
 */
public final class AnnotationRepository {

    private static final String COLUMNS = "file_name, line_number, name, category_id, info, info_source, updated_at";

    private final AppDatabase database;

    public AnnotationRepository(AppDatabase database) {
        this.database = database;
    }

    /**
     * @return records of the given file ordered by line.
     */
    public List<AnnotationRow> findByFile(String fileName) throws SQLException {
        return database.transaction(connection -> {
            List<AnnotationRow> rows = new ArrayList<>();
            try (PreparedStatement select = connection.prepareStatement(
                    "SELECT " + COLUMNS + " FROM annotation WHERE file_name = ? ORDER BY line_number")) {
                select.setString(1, fileName);
                try (ResultSet result = select.executeQuery()) {
                    while (result.next()) {
                        rows.add(read(result));
                    }
                }
            }
            return rows;
        });
    }

    /**
     * Replaces all records of the file by the given ones.
     */
    public void replaceFile(String fileName, List<AnnotationRow> rows) throws SQLException {
        database.transaction(connection -> {
            try (PreparedStatement delete = connection.prepareStatement(
                    "DELETE FROM annotation WHERE file_name = ?")) {
                delete.setString(1, fileName);
                delete.executeUpdate();
            }
            try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO annotation (" + COLUMNS + ") VALUES (?, ?, ?, ?, ?, ?, ?)")) {
                // the file is the same for all rows of the batch
                insert.setString(1, fileName);
                for (AnnotationRow row : rows) {
                    insert.setInt(2, row.lineNumber());
                    insert.setString(3, row.name());
                    // stores NULL for a row without a category
                    insert.setObject(4, row.categoryId(), Types.INTEGER);
                    insert.setString(5, row.info());
                    insert.setString(6, row.infoSource());
                    insert.setString(7, row.updatedAt());
                    insert.addBatch();
                }
                insert.executeBatch();
            }
            return null;
        });
    }

    /**
     * Finds what is already known about a name, in any file. Records with information are preferred,
     * then the most recently changed ones.
     */
    public Optional<AnnotationRow> findLatestByName(String name) throws SQLException {
        return database.transaction(connection -> {
            try (PreparedStatement select = connection.prepareStatement(
                    "SELECT " + COLUMNS + " FROM annotation WHERE name = ? COLLATE NOCASE"
                            + " AND (category_id IS NOT NULL OR info IS NOT NULL)"
                            + " ORDER BY (info IS NOT NULL) DESC, updated_at DESC, id DESC LIMIT 1")) {
                select.setString(1, name);
                try (ResultSet result = select.executeQuery()) {
                    return result.next() ? Optional.of(read(result)) : Optional.empty();
                }
            }
        });
    }

    /**
     * @return number of stored rows having the given category.
     */
    public int countByCategory(long categoryId) throws SQLException {
        return database.transaction(connection -> {
            try (PreparedStatement select = connection.prepareStatement(
                    "SELECT COUNT(*) FROM annotation WHERE category_id = ?")) {
                select.setLong(1, categoryId);
                try (ResultSet result = select.executeQuery()) {
                    return result.next() ? result.getInt(1) : 0;
                }
            }
        });
    }

    private static AnnotationRow read(ResultSet result) throws SQLException {
        long category = result.getLong(4);
        Long categoryId = result.wasNull() ? null : category;
        return new AnnotationRow(result.getString(1), result.getInt(2), result.getString(3), categoryId,
                result.getString(5), result.getString(6), result.getString(7));
    }
}
