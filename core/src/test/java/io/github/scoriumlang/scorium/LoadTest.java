package io.github.scoriumlang.scorium;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LoadTest {

  @Test
  void loadFileResolvesIncludesRelativeToFile(@TempDir Path dir) throws IOException {
    Files.writeString(dir.resolve("child.scor"), "child = 2\n");
    Path main = dir.resolve("main.scor");
    Files.writeString(main, "root = 1\ninclude \"child.scor\"\n");

    LoadedScorium loaded = Load.file(main.toString(), null);

    assertEquals(main.toString(), loaded.document().source().name());
    assertEquals(3, loaded.entries().size());
  }

  @Test
  void loadSourceKeepsDiagnosticName() {
    EvalException e =
        assertThrows(
            EvalException.class,
            () -> Load.source("bad = 1s + 1s\n", "settings.scor", EvalOptions.DEFAULT));
    assertEquals("settings.scor", e.sourceName());
  }
}
