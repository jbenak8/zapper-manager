package cz.jbenak.zapperdbmanager.store;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Locale;

/**
 * Database of the program (SQLite). It lives in the profile of the user, outside of the opened frequency files,
 * and holds the list of categories and the categories and information assigned to the rows of the files.
 */
public final class AppDatabase implements AutoCloseable {

    /** System property overriding the folder of the database (used by tests). */
    public static final String DATA_DIR_PROPERTY = "zapperdbmanager.data.dir";

    private static final String FILE_NAME = "zapper-db-manager.db";
    private static final int SCHEMA_VERSION = 2;

    /** Name and colour of the categories created together with a new database. */
    private static final String[][] DEFAULT_CATEGORIES = {
            {"Vir", "#E5484D"},
            {"Bakterie", "#30A46C"},
            {"Toxin", "#8E4EC6"},
            {"Choroba", "#F76B15"},
            {"Stimulace", "#0090FF"},
            {"Regenerace", "#12A594"},
            {"Osobní", "#E93D82"},
            {"Ostatní", "#8B8D98"},
    };

    /** Work executed inside of one transaction. */
    @FunctionalInterface
    public interface Work<T> {
        T run(Connection connection) throws SQLException;
    }

    private final Connection connection;
    private final Path file;

    private AppDatabase(Connection connection, Path file) throws SQLException {
        this.connection = connection;
        this.file = file;
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
        }
        migrate();
    }

    /**
     * Opens the database in the given file; the file and its folder are created when missing.
     */
    public static AppDatabase open(Path file) throws SQLException {
        try {
            if (file.toAbsolutePath().getParent() != null) {
                Files.createDirectories(file.toAbsolutePath().getParent());
            }
        } catch (IOException e) {
            throw new SQLException("Složku databáze nelze vytvořit: " + file.toAbsolutePath().getParent(), e);
        }
        return new AppDatabase(DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath()), file);
    }

    /**
     * Opens a database which exists only in memory; used when the file cannot be opened and by tests.
     */
    public static AppDatabase inMemory() throws SQLException {
        return new AppDatabase(DriverManager.getConnection("jdbc:sqlite::memory:"), null);
    }

    /**
     * @return file of the database in the profile of the current user.
     */
    public static Path defaultFile() {
        String override = System.getProperty(DATA_DIR_PROPERTY);
        if (override != null && !override.isBlank()) {
            return Path.of(override, FILE_NAME);
        }
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        Path home = Path.of(System.getProperty("user.home", "."));
        if (os.contains("win")) {
            String appData = System.getenv("APPDATA");
            Path base = appData != null && !appData.isBlank() ? Path.of(appData) : home.resolve("AppData/Roaming");
            return base.resolve("ZapperDbManager").resolve(FILE_NAME);
        }
        if (os.contains("mac")) {
            return home.resolve("Library/Application Support/ZapperDbManager").resolve(FILE_NAME);
        }
        String dataHome = System.getenv("XDG_DATA_HOME");
        Path base = dataHome != null && !dataHome.isBlank() ? Path.of(dataHome) : home.resolve(".local/share");
        return base.resolve("zapper-db-manager").resolve(FILE_NAME);
    }

    /**
     * @return file of the database or {@code null} for a database kept in memory only.
     */
    public Path getFile() {
        return file;
    }

    /**
     * Runs the work in one transaction; the transaction is rolled back when the work fails.
     */
    public synchronized <T> T transaction(Work<T> work) throws SQLException {
        boolean autoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try {
            T result = work.run(connection);
            connection.commit();
            return result;
        } catch (SQLException | RuntimeException e) {
            connection.rollback();
            throw e;
        } finally {
            connection.setAutoCommit(autoCommit);
        }
    }

    /**
     * Brings the database to the current layout, step by step from whatever version the file has.
     */
    private void migrate() throws SQLException {
        int version;
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("PRAGMA user_version")) {
            version = result.next() ? result.getInt(1) : 0;
        }
        if (version >= SCHEMA_VERSION) {
            return;
        }
        if (version < 1) {
            transaction(AppDatabase::createCategoriesAndAnnotations);
        }
        // every older layout lacks the settings table
        transaction(AppDatabase::createSettings);
        // PRAGMA cannot run inside of a transaction
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA user_version = " + SCHEMA_VERSION);
        }
    }

    /** Version 1: the list of categories (with the default ones) and the annotations of rows. */
    private static Void createCategoriesAndAnnotations(Connection db) throws SQLException {
        try (Statement statement = db.createStatement()) {
            statement.execute("""
                    CREATE TABLE category (
                        id       INTEGER PRIMARY KEY AUTOINCREMENT,
                        name     TEXT    NOT NULL,
                        color    TEXT    NOT NULL,
                        position INTEGER NOT NULL
                    )""");
            statement.execute("""
                    CREATE TABLE annotation (
                        id          INTEGER PRIMARY KEY AUTOINCREMENT,
                        file_name   TEXT    NOT NULL COLLATE NOCASE,
                        line_number INTEGER NOT NULL,
                        name        TEXT    NOT NULL,
                        category_id INTEGER REFERENCES category (id) ON DELETE SET NULL,
                        info        TEXT,
                        info_source TEXT,
                        updated_at  TEXT    NOT NULL,
                        UNIQUE (file_name, line_number)
                    )""");
            statement.execute("CREATE INDEX annotation_name ON annotation (name COLLATE NOCASE)");
        }
        try (PreparedStatement insert = db.prepareStatement(
                "INSERT INTO category (name, color, position) VALUES (?, ?, ?)")) {
            for (int i = 0; i < DEFAULT_CATEGORIES.length; i++) {
                insert.setString(1, DEFAULT_CATEGORIES[i][0]);
                insert.setString(2, DEFAULT_CATEGORIES[i][1]);
                insert.setInt(3, i);
                insert.addBatch();
            }
            insert.executeBatch();
        }
        return null;
    }

    /** Version 2: settings of the program (e.g. the key of the online information service). */
    private static Void createSettings(Connection db) throws SQLException {
        try (Statement statement = db.createStatement()) {
            statement.execute("""
                    CREATE TABLE setting (
                        name  TEXT PRIMARY KEY,
                        value TEXT NOT NULL
                    )""");
        }
        return null;
    }

    @Override
    public synchronized void close() throws SQLException {
        connection.close();
    }
}
