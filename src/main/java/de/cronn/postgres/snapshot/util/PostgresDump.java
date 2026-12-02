package de.cronn.postgres.snapshot.util;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.StringWriter;
import java.io.Writer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.output.Slf4jLogConsumer;
import org.testcontainers.containers.startupcheck.OneShotStartupCheckStrategy;
import org.testcontainers.utility.ThrowingFunction;

/**
 * Runs {@code pg_dump} in a temporary Docker container, so that no local PostgreSQL client tools
 * are required. The container uses the same PostgreSQL version as the database server.
 *
 * {@snippet file="de/cronn/postgres/snapshot/util/JavadocExamplesTest.java" region="dumpToString"}
 */
public final class PostgresDump {

  private static final Logger log = LoggerFactory.getLogger(PostgresDump.class);

  /** Encoding of the dump, passed to {@code pg_dump} and used to decode plain-text dumps. */
  public static final Charset ENCODING = StandardCharsets.UTF_8;

  private static final String CONTAINER_DUMP_FILE = "/tmp/pg_dump.data";

  private PostgresDump() {}

  /**
   * Dumps the database as plain-text SQL using {@code pg_dump} in a temporary container and returns
   * it as a string. The whole dump is held in memory.
   *
   * @param jdbcUrl JDBC URL of the database, starting with {@code jdbc:}. {@code localhost} is
   *     reached from the container as {@code host.docker.internal}; a host matching a network alias
   *     of a running Docker container is reached through that container's network
   * @param username database user
   * @param password password of the database user
   * @param options additional {@code pg_dump} options
   * @return the plain-text dump
   * @throws RuntimeException if the dump fails or an I/O error occurs
   */
  public static String dumpToString(
      String jdbcUrl, String username, String password, PostgresDumpOption... options) {
    return dumpToString(jdbcUrl, username, password, List.of(), options);
  }

  /**
   * Dumps the database as plain-text SQL using {@code pg_dump} in a temporary container and returns
   * it as a string. Only the given {@code schemas} are dumped or excluded. The whole dump is held
   * in memory.
   *
   * @param jdbcUrl JDBC URL of the database, starting with {@code jdbc:}. {@code localhost} is
   *     reached from the container as {@code host.docker.internal}; a host matching a network alias
   *     of a running Docker container is reached through that container's network
   * @param username database user
   * @param password password of the database user
   * @param schemas schemas to include or exclude, empty for all
   * @param options additional {@code pg_dump} options
   * @return the plain-text dump
   * @throws RuntimeException if the dump fails or an I/O error occurs
   */
  public static String dumpToString(
      String jdbcUrl,
      String username,
      String password,
      List<Schema> schemas,
      PostgresDumpOption... options) {
    return dumpToString(jdbcUrl, username, password, schemas, List.of(), options);
  }

  /**
   * Dumps the database as plain-text SQL using {@code pg_dump} in a temporary container and returns
   * it as a string. Only the given {@code schemas} are dumped or excluded. Table data matching
   * {@code excludeTableDataPatterns} is omitted. The whole dump is held in memory.
   *
   * {@snippet
   *  file="de/cronn/postgres/snapshot/util/JavadocExamplesTest.java" region="dumpToStringWithSchemas"
   * }
   *
   * @param jdbcUrl JDBC URL of the database, starting with {@code jdbc:}. {@code localhost} is
   *     reached from the container as {@code host.docker.internal}; a host matching a network alias
   *     of a running Docker container is reached through that container's network
   * @param username database user
   * @param password password of the database user
   * @param schemas schemas to include or exclude, empty for all
   * @param excludeTableDataPatterns patterns of tables whose data is left out while their
   *     definition is kept, see {@code --exclude-table-data} of {@code pg_dump}
   * @param options additional {@code pg_dump} options
   * @return the plain-text dump
   * @throws RuntimeException if the dump fails or an I/O error occurs
   */
  public static String dumpToString(
      String jdbcUrl,
      String username,
      String password,
      List<Schema> schemas,
      List<String> excludeTableDataPatterns,
      PostgresDumpOption... options) {
    try (StringWriter writer = new StringWriter()) {
      dump(writer, jdbcUrl, username, password, schemas, excludeTableDataPatterns, options);
      return writer.toString();
    } catch (IOException e) {
      throw new RuntimeException(e);
    }
  }

  /**
   * Dumps the database in the given format to a file using {@code pg_dump} in a temporary
   * container.
   *
   * @param path file to write the dump to, an existing file is overwritten
   * @param jdbcUrl JDBC URL of the database, starting with {@code jdbc:}. {@code localhost} is
   *     reached from the container as {@code host.docker.internal}; a host matching a network alias
   *     of a running Docker container is reached through that container's network
   * @param username database user
   * @param password password of the database user
   * @param format dump format
   * @param options additional {@code pg_dump} options
   * @throws RuntimeException if the dump fails or an I/O error occurs
   */
  public static void dumpToFile(
      Path path,
      String jdbcUrl,
      String username,
      String password,
      PostgresDumpFormat format,
      PostgresDumpOption... options) {
    dumpToFile(path, jdbcUrl, username, password, format, List.of(), options);
  }

  /**
   * Dumps the database in the given format to a file using {@code pg_dump} in a temporary
   * container. Only the given {@code schemas} are dumped or excluded.
   *
   * @param path file to write the dump to, an existing file is overwritten
   * @param jdbcUrl JDBC URL of the database, starting with {@code jdbc:}. {@code localhost} is
   *     reached from the container as {@code host.docker.internal}; a host matching a network alias
   *     of a running Docker container is reached through that container's network
   * @param username database user
   * @param password password of the database user
   * @param format dump format
   * @param schemas schemas to include or exclude, empty for all
   * @param options additional {@code pg_dump} options
   * @throws RuntimeException if the dump fails or an I/O error occurs
   */
  public static void dumpToFile(
      Path path,
      String jdbcUrl,
      String username,
      String password,
      PostgresDumpFormat format,
      List<Schema> schemas,
      PostgresDumpOption... options) {
    dumpToFile(path, jdbcUrl, username, password, format, schemas, List.of(), options);
  }

  /**
   * Dumps the database in the given format to a file using {@code pg_dump} in a temporary
   * container. Only the given {@code schemas} are dumped or excluded. Table data matching {@code
   * excludeTableDataPatterns} is omitted.
   *
   * @param path file to write the dump to, an existing file is overwritten
   * @param jdbcUrl JDBC URL of the database, starting with {@code jdbc:}. {@code localhost} is
   *     reached from the container as {@code host.docker.internal}; a host matching a network alias
   *     of a running Docker container is reached through that container's network
   * @param username database user
   * @param password password of the database user
   * @param format dump format
   * @param schemas schemas to include or exclude, empty for all
   * @param excludeTableDataPatterns patterns of tables whose data is left out while their
   *     definition is kept, see {@code --exclude-table-data} of {@code pg_dump}
   * @param options additional {@code pg_dump} options
   * @throws RuntimeException if the dump fails or an I/O error occurs
   */
  public static void dumpToFile(
      Path path,
      String jdbcUrl,
      String username,
      String password,
      PostgresDumpFormat format,
      List<Schema> schemas,
      List<String> excludeTableDataPatterns,
      PostgresDumpOption... options) {
    try (OutputStream outputStream = Files.newOutputStream(path)) {
      dump(
          outputStream,
          jdbcUrl,
          username,
          password,
          format,
          schemas,
          excludeTableDataPatterns,
          options);
    } catch (IOException e) {
      throw new RuntimeException(e);
    }
  }

  /**
   * Dumps the database as plain-text SQL using {@code pg_dump} in a temporary container and writes
   * it to a {@link Writer}.
   *
   * @param writer receives the plain-text dump decoded as {@link #ENCODING}; not closed
   * @param jdbcUrl JDBC URL of the database, starting with {@code jdbc:}. {@code localhost} is
   *     reached from the container as {@code host.docker.internal}; a host matching a network alias
   *     of a running Docker container is reached through that container's network
   * @param username database user
   * @param password password of the database user
   * @param options additional {@code pg_dump} options
   * @throws RuntimeException if the dump or connecting to the database fails
   */
  public static void dump(
      Writer writer,
      String jdbcUrl,
      String username,
      String password,
      PostgresDumpOption... options) {
    dump(writer, jdbcUrl, username, password, List.of(), options);
  }

  /**
   * Dumps the database as plain-text SQL using {@code pg_dump} in a temporary container and writes
   * it to a {@link Writer}. Only the given {@code schemas} are dumped or excluded.
   *
   * @param writer receives the plain-text dump decoded as {@link #ENCODING}; not closed
   * @param jdbcUrl JDBC URL of the database, starting with {@code jdbc:}. {@code localhost} is
   *     reached from the container as {@code host.docker.internal}; a host matching a network alias
   *     of a running Docker container is reached through that container's network
   * @param username database user
   * @param password password of the database user
   * @param schemas schemas to include or exclude, empty for all
   * @param options additional {@code pg_dump} options
   * @throws RuntimeException if the dump or connecting to the database fails
   */
  public static void dump(
      Writer writer,
      String jdbcUrl,
      String username,
      String password,
      List<Schema> schemas,
      PostgresDumpOption... options) {
    dump(writer, jdbcUrl, username, password, schemas, List.of(), options);
  }

  /**
   * Dumps the database as plain-text SQL using {@code pg_dump} in a temporary container and writes
   * it to a {@link Writer}. Only the given {@code schemas} are dumped or excluded. Table data
   * matching {@code excludeTableDataPatterns} is omitted.
   *
   * @param writer receives the plain-text dump decoded as {@link #ENCODING}; not closed
   * @param jdbcUrl JDBC URL of the database, starting with {@code jdbc:}. {@code localhost} is
   *     reached from the container as {@code host.docker.internal}; a host matching a network alias
   *     of a running Docker container is reached through that container's network
   * @param username database user
   * @param password password of the database user
   * @param schemas schemas to include or exclude, empty for all
   * @param excludeTableDataPatterns patterns of tables whose data is left out while their
   *     definition is kept, see {@code --exclude-table-data} of {@code pg_dump}
   * @param options additional {@code pg_dump} options
   * @throws RuntimeException if the dump or connecting to the database fails
   */
  public static void dump(
      Writer writer,
      String jdbcUrl,
      String username,
      String password,
      List<Schema> schemas,
      List<String> excludeTableDataPatterns,
      PostgresDumpOption... options) {
    dump(
        jdbcUrl,
        username,
        password,
        PostgresDumpFormat.PLAIN_TEXT,
        schemas,
        excludeTableDataPatterns,
        inputStream -> {
          try (InputStreamReader inputStreamReader = new InputStreamReader(inputStream, ENCODING)) {
            return inputStreamReader.transferTo(writer);
          }
        },
        options);
  }

  /**
   * Dumps the database in the given format using {@code pg_dump} in a temporary container and
   * writes it to an {@link OutputStream}.
   *
   * @param outputStream receives the raw dump; not closed
   * @param jdbcUrl JDBC URL of the database, starting with {@code jdbc:}. {@code localhost} is
   *     reached from the container as {@code host.docker.internal}; a host matching a network alias
   *     of a running Docker container is reached through that container's network
   * @param username database user
   * @param password password of the database user
   * @param format dump format
   * @param options additional {@code pg_dump} options
   * @throws RuntimeException if the dump or connecting to the database fails
   */
  public static void dump(
      OutputStream outputStream,
      String jdbcUrl,
      String username,
      String password,
      PostgresDumpFormat format,
      PostgresDumpOption... options) {
    dump(outputStream, jdbcUrl, username, password, format, List.of(), options);
  }

  /**
   * Dumps the database in the given format using {@code pg_dump} in a temporary container and
   * writes it to an {@link OutputStream}. Only the given {@code schemas} are dumped or excluded.
   *
   * @param outputStream receives the raw dump; not closed
   * @param jdbcUrl JDBC URL of the database, starting with {@code jdbc:}. {@code localhost} is
   *     reached from the container as {@code host.docker.internal}; a host matching a network alias
   *     of a running Docker container is reached through that container's network
   * @param username database user
   * @param password password of the database user
   * @param format dump format
   * @param schemas schemas to include or exclude, empty for all
   * @param options additional {@code pg_dump} options
   * @throws RuntimeException if the dump or connecting to the database fails
   */
  public static void dump(
      OutputStream outputStream,
      String jdbcUrl,
      String username,
      String password,
      PostgresDumpFormat format,
      List<Schema> schemas,
      PostgresDumpOption... options) {
    dump(outputStream, jdbcUrl, username, password, format, schemas, List.of(), options);
  }

  /**
   * Dumps the database in the given format using {@code pg_dump} in a temporary container and
   * writes it to an {@link OutputStream}. Only the given {@code schemas} are dumped or excluded.
   * Table data matching {@code excludeTableDataPatterns} is omitted.
   *
   * @param outputStream receives the raw dump; not closed
   * @param jdbcUrl JDBC URL of the database, starting with {@code jdbc:}. {@code localhost} is
   *     reached from the container as {@code host.docker.internal}; a host matching a network alias
   *     of a running Docker container is reached through that container's network
   * @param username database user
   * @param password password of the database user
   * @param format dump format
   * @param schemas schemas to include or exclude, empty for all
   * @param excludeTableDataPatterns patterns of tables whose data is left out while their
   *     definition is kept, see {@code --exclude-table-data} of {@code pg_dump}
   * @param options additional {@code pg_dump} options
   * @throws RuntimeException if the dump or connecting to the database fails
   */
  public static void dump(
      OutputStream outputStream,
      String jdbcUrl,
      String username,
      String password,
      PostgresDumpFormat format,
      List<Schema> schemas,
      List<String> excludeTableDataPatterns,
      PostgresDumpOption... options) {
    dump(
        jdbcUrl,
        username,
        password,
        format,
        schemas,
        excludeTableDataPatterns,
        inputStream -> inputStream.transferTo(outputStream),
        options);
  }

  private static void dump(
      String jdbcUrl,
      String username,
      String password,
      PostgresDumpFormat format,
      List<Schema> schemas,
      List<String> excludeTableDataPatterns,
      ThrowingFunction<InputStream, Long> inputStreamProcessor,
      PostgresDumpOption... options) {
    try (GenericContainer<?> container =
        createPgDumpInContainer(
            jdbcUrl, username, password, format, schemas, excludeTableDataPatterns, options)) {
      container.start();

      container.copyFileFromContainer(CONTAINER_DUMP_FILE, inputStreamProcessor);
    }
  }

  private static GenericContainer<?> createPgDumpInContainer(
      String jdbcUrl,
      String username,
      String password,
      PostgresDumpFormat format,
      List<Schema> schemas,
      List<String> excludeTableDataPatterns,
      PostgresDumpOption... options) {
    ConnectionInformation connectionInformation =
        PostgresUtils.parseConnectionInformation(jdbcUrl, username, password);
    String[] command =
        createPgDumpCommand(
            connectionInformation, format, schemas, excludeTableDataPatterns, options);

    log.debug("Executing {}", String.join(" ", command));

    Slf4jLogConsumer logConsumer = new Slf4jLogConsumer(log).withSeparateOutputStreams();

    return PostgresUtils.createPostgresContainer(connectionInformation.postgresVersion())
        .withNetworkMode(PostgresUtils.deriveNetworkMode(connectionInformation))
        .withEnv(
            PostgresConstants.PG_PASSWORD_ENVIRONMENT_VARIABLE, connectionInformation.password())
        .withStartupCheckStrategy(new OneShotStartupCheckStrategy())
        .withCommand(command)
        .withLogConsumer(logConsumer);
  }

  private static String[] createPgDumpCommand(
      ConnectionInformation connectionInformation,
      PostgresDumpFormat format,
      List<Schema> schemas,
      List<String> excludeTableDataPatterns,
      PostgresDumpOption... options) {
    List<String> commandArgs =
        new ArrayList<>(
            List.of(
                "pg_dump",
                "--host=" + connectionInformation.host(),
                "--username=" + connectionInformation.username(),
                "--dbname=" + connectionInformation.databaseName(),
                "--format=" + format.getCommandArgument(),
                "--file=" + CONTAINER_DUMP_FILE,
                "--encoding=" + ENCODING.name()));

    if (connectionInformation.port() > 0) {
      commandArgs.add(2, "--port=" + connectionInformation.port());
    }

    for (Schema schema : schemas) {
      commandArgs.addAll(schema.getCommandArguments());
    }

    for (String excludeTableDataPattern : excludeTableDataPatterns) {
      commandArgs.add("--exclude-table-data=" + excludeTableDataPattern);
    }

    for (PostgresDumpOption option : options) {
      commandArgs.add(option.getCommandArgument());
    }

    return commandArgs.toArray(String[]::new);
  }
}
