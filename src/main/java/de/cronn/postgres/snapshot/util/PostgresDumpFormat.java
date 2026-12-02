package de.cronn.postgres.snapshot.util;

/** Output format of {@code pg_dump}. */
public enum PostgresDumpFormat {
  /** Compressed custom format, restorable with {@code pg_restore}. */
  CUSTOM("c"),
  /** Directory format with one file per table. */
  DIRECTORY("d"),
  /** Tar archive, restorable with {@code pg_restore}. */
  TAR("t"),
  /** Plain-text SQL script, to be executed with {@code psql}. */
  PLAIN_TEXT("p");

  private final String commandArgument;

  PostgresDumpFormat(String commandArgument) {
    this.commandArgument = commandArgument;
  }

  /**
   * Returns the value of the {@code --format} argument of {@code pg_dump}.
   *
   * @return the format argument
   */
  public String getCommandArgument() {
    return commandArgument;
  }
}
