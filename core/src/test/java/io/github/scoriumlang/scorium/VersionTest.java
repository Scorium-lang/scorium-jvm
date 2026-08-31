package io.github.scoriumlang.scorium;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

class VersionTest {

  @Test
  void languageVersionAndPackageVersionAreIndependent() {
    assertEquals("0.2.1", Version.SCORIUM_LANGUAGE_VERSION);
    assertEquals("0.1.0", Version.PACKAGE_VERSION);
    assertNotEquals(Version.SCORIUM_LANGUAGE_VERSION, Version.PACKAGE_VERSION);
  }
}
