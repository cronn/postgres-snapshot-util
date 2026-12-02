package de.cronn.postgres.snapshot.util;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.output.Slf4jLogConsumer;
import org.testcontainers.containers.startupcheck.OneShotStartupCheckStrategy;
import org.testcontainers.utility.MountableFile;

/**
 * Runs {@code pg_restore} in a temporary Docker container, so that no local PostgreSQL client tools
 * are required. The container uses the same PostgreSQL version as the database server.
 */
public final class PostgresRestore {

  private static final Logger log = LoggerFactory.getLogger(PostgresRestore.class);

  private static final String RESTORE_FILE = "/tmp/pg_restore.data";

  private PostgresRestore() {}

  /**
   * Restores a dump file into the database using {@code pg_restore} in a temporary container. The
   * format is detected by {@code pg_restore}; plain-text dumps are not supported, execute them with
   * {@code psql} instead.
   *
   * {@snippet
   *  file="de/cronn/postgres/snapshot/util/JavadocExamplesTest.java" region="dumpAndRestore"}
   *
   * @param fileToRestore dump file to restore, in a format {@code pg_restore} accepts (not plain
   *     text)
   * @param jdbcUrl JDBC URL of the database, starting with {@code jdbc:}. {@code localhost} is
   *     reached from the container as {@code host.docker.internal}; a host matching a network alias
   *     of a running Docker container is reached through that container's network
   * @param username database user
   * @param password password of the database user
   * @param options additional {@code pg_dump} options
   * @throws RuntimeException if the restore fails or connecting to the database fails
   */
  public static void restoreFromFile(
      Path fileToRestore,
      String jdbcUrl,
      String username,
      String password,
      PostgresRestoreOption... options) {
    restoreFromFile(fileToRestore, jdbcUrl, username, password, List.of(), options);
  }

  /**
   * Restores a dump file into the database using {@code pg_restore} in a temporary container. Only
   * the given {@code schemas} are restored or excluded. The format is detected by {@code
   * pg_restore}; plain-text dumps are not supported, execute them with {@code psql} instead.
   *
   * @param fileToRestore dump file to restore, in a format {@code pg_restore} accepts (not plain
   *     text)
   * @param jdbcUrl JDBC URL of the database, starting with {@code jdbc:}. {@code localhost} is
   *     reached from the container as {@code host.docker.internal}; a host matching a network alias
   *     of a running Docker container is reached through that container's network
   * @param username database user
   * @param password password of the database user
   * @param schemas schemas to include or exclude, empty for all
   * @param options additional {@code pg_dump} options
   * @throws RuntimeException if the restore fails or connecting to the database fails
   */
  public static void restoreFromFile(
      Path fileToRestore,
      String jdbcUrl,
      String username,
      String password,
      List<Schema> schemas,
      PostgresRestoreOption... options) {
    try (GenericContainer<?> container =
        createPgRestoreInContainer(jdbcUrl, username, password, schemas, options)
            .withCopyFileToContainer(MountableFile.forHostPath(fileToRestore), RESTORE_FILE)) {
      container.start();
    }
  }

  private static GenericContainer<?> createPgRestoreInContainer(
      String jdbcUrl,
      String username,
      String password,
      List<Schema> schemas,
      PostgresRestoreOption... options) {
    ConnectionInformation connectionInformation =
        PostgresUtils.parseConnectionInformation(jdbcUrl, username, password);
    String[] command = createPgRestoreCommand(connectionInformation, schemas, options);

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

  private static String[] createPgRestoreCommand(
      ConnectionInformation connectionInformation,
      List<Schema> schemas,
      PostgresRestoreOption... options) {
    List<String> commandArgs =
        new ArrayList<>(
            List.of(
                "pg_restore",
                "--host=" + connectionInformation.host(),
                "--username=" + connectionInformation.username(),
                "--dbname=" + connectionInformation.databaseName()));

    if (connectionInformation.port() > 0) {
      commandArgs.add(2, "--port=" + connectionInformation.port());
    }

    for (Schema schema : schemas) {
      commandArgs.addAll(schema.getCommandArguments());
    }

    for (PostgresRestoreOption option : options) {
      commandArgs.add(option.getCommandArgument());
    }

    commandArgs.add(RESTORE_FILE);

    return commandArgs.toArray(String[]::new);
  }
}
