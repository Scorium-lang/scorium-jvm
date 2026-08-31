package io.github.scoriumlang.scorium;

/** Version constants for this implementation. */
public final class Version {

  /**
   * The Scorium language version this package implements and reports (scorium-spec §0), independent
   * of this package's own release version below.
   */
  public static final String SCORIUM_LANGUAGE_VERSION = "0.2.1";

  /**
   * This module's own release version, independent of {@link #SCORIUM_LANGUAGE_VERSION} above --
   * the same way scorium-rs's Cargo.toml version and scorium-js's package.json version are
   * independent of the language version they implement.
   */
  public static final String PACKAGE_VERSION = "0.1.0";

  private Version() {}
}
