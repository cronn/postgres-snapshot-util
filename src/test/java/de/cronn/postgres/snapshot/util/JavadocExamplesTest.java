package de.cronn.postgres.snapshot.util;

import static org.assertj.core.api.Assertions.*;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The code examples of the Javadoc, included via {@code {@snippet}}, so that they are compiled and
 * executed against a real database.
 */
class JavadocExamplesTest extends BaseTest {

  @BeforeAll
  static void startPostgresContainer() {
    postgresContainer.start();
    jdbcUrl = postgresContainer.getJdbcUrl();
    createSomeTableAndInsertData();
  }

  @AfterAll
  static void stopPostgresContainer() {
    postgresContainer.stop();
  }

  @Test
  void dumpToString() {
    String schemaDump = dumpSchema(jdbcUrl, USERNAME, PASSWORD);

    assertThat(schemaDump).contains("CREATE TABLE public.employees").doesNotContain("INSERT INTO");
  }

  private static String dumpSchema(String jdbcUrl, String user, String password) {
    // @start region=dumpToString
    String schemaDump =
        PostgresDump.dumpToString(
            jdbcUrl,
            user,
            password,
            PostgresDumpOption.NO_COMMENTS,
            PostgresDumpOption.SCHEMA_ONLY);
    // @end region=dumpToString
    return schemaDump;
  }

  @Test
  void dumpToStringWithSchemasAndExcludedTableData() {
    String dump = dumpWithoutTableData(jdbcUrl, USERNAME, PASSWORD);

    assertThat(dump)
        .contains("CREATE TABLE public.employees")
        .doesNotContain("COPY public.employees");
  }

  private static String dumpWithoutTableData(String jdbcUrl, String user, String password) {
    // @start region=dumpToStringWithSchemas
    String dump =
        PostgresDump.dumpToString(
            jdbcUrl,
            user,
            password,
            List.of(Schema.include("public")), // only this schema
            List.of("public.employees"), // keep the table, but leave out its rows
            PostgresDumpOption.NO_COMMENTS);
    // @end region=dumpToStringWithSchemas
    return dump;
  }

  @Test
  void dumpAndRestore(@TempDir Path tempDir) {
    Path dumpFile = tempDir.resolve("dump.tar");

    dumpAndRestore(dumpFile, jdbcUrl, USERNAME, PASSWORD);

    assertThat(dumpFile).isNotEmptyFile();
  }

  private static void dumpAndRestore(Path dumpFile, String jdbcUrl, String user, String password) {
    // @start region=dumpAndRestore
    PostgresDump.dumpToFile(dumpFile, jdbcUrl, user, password, PostgresDumpFormat.TAR);

    PostgresRestore.restoreFromFile(
        dumpFile,
        jdbcUrl,
        user,
        password,
        PostgresRestoreOption.CLEAN,
        PostgresRestoreOption.EXIT_ON_ERROR,
        PostgresRestoreOption.SINGLE_TRANSACTION);
    // @end region=dumpAndRestore
  }
}
