package ca.carletonu.models.repositories;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Keeps docs/schema.md in step with the schema Hibernate generates.
 * <p>
 * The diagram is drawn from the tables Hibernate actually created, read back
 * through JDBC metadata, not from the entity classes or by hand. If the file
 * is missing or out of date this test rewrites it and fails, so the change
 * shows up in your working tree: commit docs/schema.md and run it again.
 */
@RepositoryTest
class SchemaDiagramTests {

    /**
     * H2's default schema, where Hibernate creates the tables. This test is pinned to
     * H2 by {@link RepositoryTest}; another database names its schema differently
     * (Postgres uses lowercase "public"), which is why an empty schema fails below
     * instead of producing an empty diagram.
     */
    static final String SCHEMA = "PUBLIC";

    static final Path DIAGRAM = projectRoot().resolve(Path.of("docs", "schema.md"));

    @Autowired
    private DataSource dataSource;

    @Test
    void committedDiagramMatchesTheGeneratedSchema() throws Exception {
        Schema schema = readSchema();
        assertThat(schema.tables())
                .as("no tables found in schema %s, so the diagram would be empty and docs/schema.md is left alone. "
                        + "Is this running against something other than H2?", SCHEMA)
                .isNotEmpty();

        String generated = render(schema);
        String committed = Files.exists(DIAGRAM)
                ? Files.readString(DIAGRAM, StandardCharsets.UTF_8).replace("\r\n", "\n")
                : null;

        if (!generated.equals(committed)) {
            write(generated);
        }

        assertThat(committed)
                .as("%s was out of date and has been regenerated. Review it, commit it and rerun the tests.",
                        DIAGRAM)
                .isEqualTo(generated);
    }

    /**
     * The folder holding pom.xml. Maven runs tests from there, but an IDE run
     * configuration may start somewhere else, so look upwards rather than trust
     * the working directory.
     */
    private static Path projectRoot() {
        for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
            if (Files.exists(dir.resolve("pom.xml"))) {
                return dir;
            }
        }
        throw new IllegalStateException("no pom.xml above " + Path.of("").toAbsolutePath());
    }

    private static void write(String content) throws IOException {
        Files.createDirectories(DIAGRAM.getParent());
        Files.writeString(DIAGRAM, content, StandardCharsets.UTF_8);
    }

    // --- Reading the schema ------------------------------------------------

    /** unique: a unique index on this column alone. identifies: no two rows share a value (a one-column primary key or unique). */
    record Column(String name, String type, boolean nullable, boolean primaryKey, boolean unique, boolean identifies) {}

    record ForeignKey(String table, String column, String targetTable, boolean nullable, boolean unique) {}

    record Schema(TreeMap<String, List<Column>> tables, List<ForeignKey> foreignKeys) {}

    private Schema readSchema() throws SQLException {
        TreeMap<String, List<Column>> tables = new TreeMap<>();
        List<ForeignKey> foreignKeys = new ArrayList<>();

        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData meta = connection.getMetaData();

            for (String table : tableNames(meta)) {
                Set<String> primaryKey = primaryKey(meta, table);
                Set<String> unique = singleColumnUniqueKeys(meta, table);
                Set<String> foreignKeyColumns = new HashSet<>();

                try (ResultSet rs = meta.getImportedKeys(null, SCHEMA, table)) {
                    while (rs.next()) {
                        foreignKeyColumns.add(rs.getString("FKCOLUMN_NAME"));
                        foreignKeys.add(new ForeignKey(table, rs.getString("FKCOLUMN_NAME"),
                                rs.getString("PKTABLE_NAME"), false, false));
                    }
                }

                List<Column> columns = new ArrayList<>();
                try (ResultSet rs = meta.getColumns(null, SCHEMA, table, null)) {
                    while (rs.next()) {
                        String name = rs.getString("COLUMN_NAME");
                        columns.add(new Column(
                                name,
                                shortType(rs.getString("TYPE_NAME")),
                                "YES".equals(rs.getString("IS_NULLABLE")),
                                primaryKey.contains(name),
                                unique.contains(name) && !primaryKey.contains(name),
                                unique.contains(name) || primaryKey.equals(Set.of(name))));
                    }
                }
                // Primary key first, then alphabetical, rather than Hibernate's storage order
                columns.sort(Comparator.comparing((Column c) -> !c.primaryKey()).thenComparing(Column::name));
                tables.put(table, columns);
            }
        }

        // Fill in nullability and uniqueness now that every table's columns are known
        List<ForeignKey> resolved = foreignKeys.stream()
                .map(fk -> {
                    Column column = tables.get(fk.table()).stream()
                            .filter(c -> c.name().equals(fk.column()))
                            .findFirst().orElseThrow();
                    return new ForeignKey(fk.table(), fk.column(), fk.targetTable(),
                            column.nullable(), column.identifies());
                })
                .sorted((a, b) -> (a.table() + "." + a.column()).compareTo(b.table() + "." + b.column()))
                .toList();

        return new Schema(tables, resolved);
    }

    private static List<String> tableNames(DatabaseMetaData meta) throws SQLException {
        List<String> names = new ArrayList<>();
        try (ResultSet rs = meta.getTables(null, SCHEMA, "%", new String[]{"TABLE", "BASE TABLE"})) {
            while (rs.next()) {
                names.add(rs.getString("TABLE_NAME"));
            }
        }
        return names;
    }

    private static Set<String> primaryKey(DatabaseMetaData meta, String table) throws SQLException {
        Set<String> columns = new HashSet<>();
        try (ResultSet rs = meta.getPrimaryKeys(null, SCHEMA, table)) {
            while (rs.next()) {
                columns.add(rs.getString("COLUMN_NAME"));
            }
        }
        return columns;
    }

    /** Columns that are unique on their own. A composite unique index makes none of its columns unique. */
    private static Set<String> singleColumnUniqueKeys(DatabaseMetaData meta, String table) throws SQLException {
        TreeMap<String, List<String>> indexes = new TreeMap<>();
        try (ResultSet rs = meta.getIndexInfo(null, SCHEMA, table, true, false)) {
            while (rs.next()) {
                if (rs.getString("COLUMN_NAME") != null) {
                    indexes.computeIfAbsent(rs.getString("INDEX_NAME"), k -> new ArrayList<>())
                            .add(rs.getString("COLUMN_NAME"));
                }
            }
        }
        Set<String> unique = new HashSet<>();
        indexes.values().stream().filter(cols -> cols.size() == 1).forEach(cols -> unique.add(cols.get(0)));
        return unique;
    }

    private static String shortType(String type) {
        String t = type.toLowerCase(Locale.ROOT);
        return switch (t) {
            case "character varying" -> "varchar";
            case "double precision" -> "double";
            case "timestamp without time zone", "timestamp(6)" -> "timestamp";
            default -> t.replaceAll("\\(.*\\)", "").trim().replace(' ', '_');
        };
    }

    // --- Rendering ---------------------------------------------------------

    private static String render(Schema schema) {
        StringBuilder out = new StringBuilder();
        out.append("""
                # Database schema

                <!-- Generated by SchemaDiagramTests. Do not edit by hand: change the entities and run the tests. -->

                Drawn from the tables Hibernate generates from the `@Entity` classes, read back from the
                database, so it cannot drift from the code. `SchemaDiagramTests` regenerates this file and fails
                the build when it is out of date. What each column means is described in the
                [README](../README.md#database-schema).

                - **PK** primary key, **FK** foreign key, **UK** unique
                - `}o--||` many rows point at exactly one row, `}o--o|` at zero or one (the foreign key is nullable),
                  `|o--||` at most one row per target (the foreign key is also unique)
                - The read-model tables (`SHOP_SUMMARY*`) have no foreign keys into the write model on purpose

                ```mermaid
                erDiagram
                """);

        schema.tables().forEach((table, columns) -> {
            out.append("    ").append(table).append(" {\n");
            for (Column c : columns) {
                out.append("        ").append(c.type()).append(' ').append(c.name().toLowerCase(Locale.ROOT));
                List<String> keys = new ArrayList<>();
                if (c.primaryKey()) keys.add("PK");
                if (isForeignKey(schema, table, c.name())) keys.add("FK");
                if (c.unique()) keys.add("UK");
                if (!keys.isEmpty()) out.append(' ').append(String.join(", ", keys));
                if (!c.nullable() && !c.primaryKey()) out.append(" \"not null\"");
                out.append('\n');
            }
            out.append("    }\n");
        });

        for (ForeignKey fk : schema.foreignKeys()) {
            String left = fk.unique() ? "|o" : "}o";
            String right = fk.nullable() ? "o|" : "||";
            out.append("    ").append(fk.table()).append(' ').append(left).append("--").append(right)
                    .append(' ').append(fk.targetTable())
                    .append(" : \"").append(fk.column().toLowerCase(Locale.ROOT)).append("\"\n");
        }

        out.append("```\n");
        return out.toString();
    }

    private static boolean isForeignKey(Schema schema, String table, String column) {
        return schema.foreignKeys().stream().anyMatch(fk -> fk.table().equals(table) && fk.column().equals(column));
    }
}
