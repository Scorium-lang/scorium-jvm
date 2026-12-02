package io.github.scoriumlang.scorium.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MainTest {

  private record Result(int exit, String out, String err) {}

  private static Result run(String... args) {
    PrintStream originalOut = System.out;
    PrintStream originalErr = System.err;
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ByteArrayOutputStream err = new ByteArrayOutputStream();
    try {
      System.setOut(new PrintStream(out, true, StandardCharsets.UTF_8));
      System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
      int exit = Main.run(args);
      return new Result(
          exit, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
    } finally {
      System.setOut(originalOut);
      System.setErr(originalErr);
    }
  }

  @Test
  void noArgumentsPrintsUsageAndExitsWithUsageStatus() {
    Result r = run();
    assertEquals(2, r.exit());
    assertTrue(r.out().contains("scorium: check, format, parse"));
  }

  @Test
  void versionPrintsThePackageVersionNotTheLanguageVersion() {
    Result r = run("--version");
    assertEquals(0, r.exit());
    assertEquals("0.1.0\n", r.out());
  }

  @Test
  void unknownCommandIsAUsageError() {
    Result r = run("bogus", "file.scor");
    assertEquals(2, r.exit());
  }

  @Test
  void unsupportedFlagCombinationIsAUsageError() {
    Result r = run("eval", "file.scor", "--check");
    assertEquals(2, r.exit());
  }

  @Test
  void checkOnAValidFileSucceeds(@TempDir Path dir) throws IOException {
    Path file = dir.resolve("config.scor");
    Files.writeString(file, "port = 8080\n");
    Result r = run("check", file.toString());
    assertEquals(0, r.exit());
    assertTrue(r.out().contains("ok"));
  }

  @Test
  void checkJsonReportsTheSharedMachineContract(@TempDir Path dir) throws IOException {
    Path valid = dir.resolve("valid.scor");
    Path invalid = dir.resolve("invalid.scor");
    Files.writeString(valid, "port = 8080\n");
    Files.writeString(invalid, "bad = \"😀\" ?\n");

    Result okResult = run("check", valid.toString(), "--json");
    assertEquals(0, okResult.exit());
    assertTrue(okResult.out().contains("\"ok\": true"));
    assertTrue(okResult.out().contains("\"language_version\": \"0.2.1\""));
    assertTrue(okResult.out().contains("\"entries\": 1"));

    Result badResult = run("check", invalid.toString(), "--json");
    assertEquals(1, badResult.exit());
    assertTrue(badResult.out().contains("\"ok\": false"));
    assertTrue(badResult.out().contains("\"code\": \"scorium::lex::unexpected_char\""));
    assertTrue(badResult.out().contains("\"stage\": \"lex\""));
    // The emoji is a surrogate pair -- character 11 confirms UTF-16 code-unit
    // counting, not Unicode-codepoint counting (which would land on 10).
    assertTrue(badResult.out().contains("\"character\": 11"));
  }

  @Test
  void parseJsonEmitsThePortableSyntaxTree(@TempDir Path dir) throws IOException {
    Path file = dir.resolve("config.scor");
    Files.writeString(file, "port = 8080\n");
    Result r = run("parse", file.toString(), "--json");
    assertEquals(0, r.exit());
    assertTrue(r.out().contains("\"type\": \"document\""));
    assertTrue(r.out().contains("\"kind\": \"leaf\""));
  }

  @Test
  void fmtWritesTheFormattedFileInPlace(@TempDir Path dir) throws IOException {
    Path file = dir.resolve("config.scor");
    Files.writeString(file, "port=8080");
    Result r = run("fmt", file.toString());
    assertEquals(0, r.exit());
    assertEquals("port = 8080\n", Files.readString(file));
  }

  @Test
  void fmtCheckFailsOnUnformattedFileAndPrintsADiff(@TempDir Path dir) throws IOException {
    Path file = dir.resolve("config.scor");
    Files.writeString(file, "port=8080");
    Result r = run("fmt", file.toString(), "--check");
    assertEquals(1, r.exit());
    assertTrue(r.err().contains("not formatted"));
    assertTrue(r.out().contains("- port=8080"));
    assertTrue(r.out().contains("+ port = 8080"));
    // fmt --check must never write the file.
    assertEquals("port=8080", Files.readString(file));
  }

  @Test
  void fmtCheckPassesOnAlreadyFormattedFile(@TempDir Path dir) throws IOException {
    Path file = dir.resolve("config.scor");
    Files.writeString(file, "port = 8080\n");
    Result r = run("fmt", file.toString(), "--check");
    assertEquals(0, r.exit());
  }

  @Test
  void evalJsonEmitsTaggedValueEncoding(@TempDir Path dir) throws IOException {
    Path file = dir.resolve("config.scor");
    Files.writeString(file, "port = 8080\ncolor = #ff0000\n");
    Result r = run("eval", file.toString(), "--json");
    assertEquals(0, r.exit());
    assertTrue(r.out().contains("\"type\": \"entries\""));
    assertTrue(r.out().contains("\"type\": \"int\""));
    assertTrue(r.out().contains("\"value\": \"8080\""));
    assertTrue(r.out().contains("\"type\": \"color\""));
    assertTrue(r.out().contains("\"value\": \"#FF0000FF\""));
  }

  @Test
  void evalHumanOutputPrintsAnIndentedOutline(@TempDir Path dir) throws IOException {
    Path file = dir.resolve("config.scor");
    Files.writeString(file, "server {\n    port = 8080\n}\n");
    Result r = run("eval", file.toString());
    assertEquals(0, r.exit());
    assertTrue(r.out().contains("server {"));
    assertTrue(r.out().contains("  port = 8080"));
  }

  @Test
  void includeIsResolvedRelativeToTheFilesOwnDirectory(@TempDir Path dir) throws IOException {
    Files.writeString(dir.resolve("theme.scor"), "@accent = teal\n");
    Path main = dir.resolve("main.scor");
    Files.writeString(main, "include \"theme.scor\"\ncolor_name = $accent\n");
    Result r = run("eval", main.toString());
    assertEquals(0, r.exit());
    assertTrue(r.out().contains("color_name = \"teal\""));
  }

  @Test
  void missingFileIsAnIoErrorNotACrash() {
    Result r = run("check", "/no/such/file.scor");
    assertEquals(1, r.exit());
  }

  @Test
  void parseAndEvalJsonFailuresPrintExactlyOneJsonEnvelope(@TempDir Path dir) throws IOException {
    Path lexBad = dir.resolve("lex.scor");
    Files.writeString(lexBad, "x = ?\n");
    Path evalBad = dir.resolve("eval.scor");
    Files.writeString(evalBad, "x = 1 / 0\n");
    Path missing = dir.resolve("missing.scor");
    String[][] cases = {
      {"parse", lexBad.toString(), "scorium::lex::unexpected_char"},
      {"eval", lexBad.toString(), "scorium::lex::unexpected_char"},
      {"eval", evalBad.toString(), "scorium::eval::division_by_zero"},
      {"parse", missing.toString(), "scorium::cli::io"},
      {"eval", missing.toString(), "scorium::cli::io"},
    };
    for (String[] c : cases) {
      Result r = run(c[0], c[1], "--json");
      String label = String.join(" ", c);
      assertEquals(1, r.exit(), label);
      assertEquals("", r.err(), label);
      String out = r.out();
      assertTrue(out.startsWith("{\n") && out.endsWith("}\n"), label + ": " + out);
      assertEquals(1, out.split("\n\\}\n", -1).length - 1, label + ": " + out);
      assertTrue(out.contains("\"ok\": false"), label);
      assertTrue(out.contains("\"code\": \"" + c[2] + "\""), label);
    }
  }

  @Test
  void jsonKeyOrderIsDeterministic(@TempDir Path dir) throws IOException {
    Path file = dir.resolve("config.scor");
    Files.writeString(file, "a = 1\nb = nil\nc = [true, 1.5]\n");
    Result r = run("eval", file.toString(), "--json");
    assertEquals(0, r.exit());
    assertTrue(
        r.out().contains("{\n        \"type\": \"int\",\n        \"value\": \"1\"\n      }"),
        r.out());
    assertTrue(r.out().contains("{\n        \"type\": \"nil\"\n      }"), r.out());
    Path missing = dir.resolve("missing.scor");
    Result io = run("check", missing.toString(), "--json");
    assertTrue(
        io.out().contains("\"end\": {\n          \"line\": 0,\n          \"character\": 0"),
        io.out());
  }

  @Test
  void outputIsUtf8WhateverThePlatformEncoding(@TempDir Path dir)
      throws IOException, InterruptedException {
    Path file = dir.resolve("config.scor");
    Files.writeString(file, "s = \"h\u00e9 \ud83d\ude00\"\n", StandardCharsets.UTF_8);
    String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    Process p =
        new ProcessBuilder(
                java,
                "-Dstdout.encoding=US-ASCII",
                "-Dstderr.encoding=US-ASCII",
                "-Dfile.encoding=US-ASCII",
                "-cp",
                System.getProperty("java.class.path"),
                Main.class.getName(),
                "eval",
                file.toString(),
                "--json")
            .redirectErrorStream(true)
            .start();
    byte[] out = p.getInputStream().readAllBytes();
    assertEquals(0, p.waitFor());
    assertTrue(
        new String(out, StandardCharsets.UTF_8).contains("\"value\": \"h\u00e9 \ud83d\ude00\""),
        new String(out, StandardCharsets.UTF_8));
  }
}
