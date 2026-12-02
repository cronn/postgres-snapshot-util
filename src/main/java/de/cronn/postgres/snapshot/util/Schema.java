package de.cronn.postgres.snapshot.util;

import java.util.ArrayList;
import java.util.List;

/**
 * Selects schemas for {@code pg_dump} or {@code pg_restore}, corresponding to the {@code -n} and
 * {@code -N} arguments.
 *
 * @param pattern schema name or pattern with {@code *} and {@code ?} wildcards, see the {@code -n}
 *     option of {@code pg_dump}
 * @param type whether matching schemas are included or excluded
 */
public record Schema(String pattern, Type type) {

  /**
   * Creates a selector that restricts the operation to matching schemas.
   *
   * @param pattern schema name or pattern
   * @return the schema selector
   */
  public static Schema include(String pattern) {
    return new Schema(pattern, Type.INCLUDE);
  }

  /**
   * Creates a selector that skips matching schemas.
   *
   * @param pattern schema name or pattern
   * @return the schema selector
   */
  public static Schema exclude(String pattern) {
    return new Schema(pattern, Type.EXCLUDE);
  }

  List<String> getCommandArguments() {
    List<String> args = new ArrayList<>();
    String parameter =
        switch (type()) {
          case INCLUDE -> "-n";
          case EXCLUDE -> "-N";
        };
    args.add(parameter);
    args.add(pattern());
    return args;
  }

  /** Whether a {@link Schema} selects or skips the matching schemas. */
  public enum Type {
    /** Only matching schemas are processed. */
    INCLUDE,
    /** Matching schemas are skipped. */
    EXCLUDE,
  }
}
