package io.github.scoriumlang.scorium;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * Mirrors scorium-spec's vendored {@code formatter/} conformance fixtures one-for-one, plus a few
 * extra structural cases.
 */
class FormatterTest {

  private static String format(String src) {
    return Format.format(Parser.parse(src, ParseOptions.DEFAULT), FormatOptions.DEFAULT);
  }

  @Test
  void nodeLeafSpacingAndBracePlacement() {
    assertEquals(
        "server {\n    port = 8080\n    enabled = true\n}\n",
        format("server{port=8080\nenabled=true}"));
  }

  @Test
  void multipleConsecutiveBlankLinesCollapseToAtMostOne() {
    assertEquals("a = 1\n\nb = 2\n", format("a = 1\n\n\n\nb = 2"));
  }

  @Test
  void dashDashLineCommentsNormalizeToHash() {
    assertEquals("# a comment\nport = 8080\n", format("-- a comment\nport = 8080"));
  }

  @Test
  void wholeNumberFloatKeepsAnExplicitDecimalPoint() {
    assertEquals("x = 1.0\n", format("x = 1.0"));
  }

  @Test
  void groupingParensAreKeptWhenTheyChangeMeaning() {
    assertEquals("value = 1 - (2 - 3)\n", format("value = 1 - (2 - 3)"));
  }

  @Test
  void redundantParensAreRemovedWhenPrecedenceAlreadyImpliesThem() {
    assertEquals("value = 1 + 2 * 3\n", format("value = 1 + (2 * 3)"));
  }

  @Test
  void formattingIsIdempotent() {
    String once = format("server{port=8080\nenabled=true}");
    assertEquals(once, format(once));
  }

  @Test
  void blockCommentRoundTrips() {
    assertEquals("--[[ block ]]\nx = 1\n", format("--[[ block ]]\nx = 1"));
  }

  @Test
  void quotedNodeHeaderIsPreservedAndEscaped() {
    assertEquals("server \"a \\\"b\\\"\" {\n}\n", format("server \"a \\\"b\\\"\" {\n}"));
  }

  @Test
  void bareNodeHeaderIsPrintedUnquoted() {
    assertEquals("output eDP-1 {\n}\n", format("output eDP-1 {\n}"));
  }

  @Test
  void listRendersCommaSpaceSeparated() {
    assertEquals("items = [1, 2, 3]\n", format("items = [1,2,3]"));
  }

  @Test
  void bareStringInterpolationRoundTrips() {
    assertEquals("binding = $mod+Return\n", format("binding = $mod+Return"));
  }

  @Test
  void ifElseifElseFormatsWithProperIndentation() {
    assertEquals(
        "if a then\n    x = 1\nelseif b then\n    x = 2\nelse\n    x = 3\nend\n",
        format("if a then\nx=1\nelseif b then\nx=2\nelse\nx=3\nend"));
  }

  @Test
  void forLoopWithStepFormatsAllThreeExpressions() {
    assertEquals("for i = 1, 10, 2 do\nend\n", format("for i=1,10,2 do\nend"));
  }

  @Test
  void functionDefinitionFormatsParamsCommaSpaceSeparated() {
    assertEquals("fn service(name, port) {\n}\n", format("fn service(name,port) {\n}"));
  }

  @Test
  void scriptBlockIsPrintedByteForByteNeverReformatted() {
    assertEquals("script {  if   x{y}  }\n", format("script {  if   x{y}  }"));
  }

  @Test
  void trailingCommentStaysOnTheSameLine() {
    assertEquals("port = 8080 # trailing\n", format("port = 8080 # trailing"));
  }

  @Test
  void memberCallChainFormatsWithDots() {
    assertEquals("c = accent.darken(0.2)\n", format("c=accent.darken(0.2)"));
  }

  @Test
  void nestedUnaryOperandsKeepParentheses() {
    assertEquals("a = -(-1)\nb = not (not true)\n", format("a = -(-1)\nb = not (not true)\n"));
    assertEquals("x = -(-y)\n", format("x = - -y\n"));
    assertEquals("x = not (not y)\n", format("x = not not y\n"));
  }

  @Test
  void comparisonOperandsKeepParenthesesOnBothSides() {
    String src = "x = (1 == 1) == true\ny = 1 == (1 == true)\n";
    assertEquals(src, format(src));
    assertEquals("z = (a < b) == (c < d)\n", format("z = (a < b) == (c < d)\n"));
  }

  @Test
  void commentsInsideExpressionsAreDropped() {
    assertEquals("x = 1 + 2\ny = [1, 2]\n", format("x = 1 + --[[ c ]] 2\ny = [1, -- c\n2]\n"));
    assertEquals("x = 1 # ffffff\n", format("x = 1 #ffffff\n"));
    assertEquals("f(1, 2)\n", format("f(--[[ a ]] 1, 2 --[[ b ]])\n"));
  }

  @Test
  void blankLineRightAfterAnOpeningBraceIsDropped() {
    assertEquals("n {\n    x = 1\n}\n", format("n {\n\n    x = 1\n}\n"));
    assertEquals("x = 1\n", format("\n\nx = 1"));
    assertEquals("# c\nx = 1\n", format("\n\n# c\nx = 1"));
  }

  @Test
  void commentsBeforeAClosingBraceOrEndAreKept() {
    String node = "n {\n    x = 1\n    # closing\n}\n";
    assertEquals(node, format(node));
    String empty = "n {\n    # only a comment\n}\n";
    assertEquals(empty, format(empty));
    String ifs =
        "if a then\n    x = 1\n    # then\nelseif b then\n    # elseif\nelse\n    y = 2\n"
            + "    # else\nend\n";
    assertEquals(ifs, format(ifs));
    String loops =
        "for i = 1, 2 do\n    # for\nend\nwhile false do\n    # while\nend\n"
            + "fn f() {\n    return 1\n    # fn\n}\n";
    assertEquals(loops, format(loops));
  }

  @Test
  void formattingIsIdempotentForTheReviewedCases() {
    for (String src :
        java.util.List.of(
            "\n\nx = 1",
            "n {\n\n    x = 1\n    # c\n}\n",
            "a = - -1\n",
            "x = 0.0000001\ny = 100000000000000000000000.0\nd = 10000000000000000000ms\n")) {
      String once = format(src);
      assertEquals(once, format(once), src);
    }
  }

  @Test
  void floatsUseShortestPlainDigitsAndDurationsNeverClamp() {
    assertEquals(
        "x = 0.0000001\ny = 100000000000000000000000.0\n",
        format("x = 0.0000001\ny = 100000000000000000000000.0\n"));
    assertEquals("d = 10000000000000000000ms\n", format("d = 10000000000000000000ms\n"));
    assertEquals("c = #ABCDEF\n", format("c = #abcdef\n"));
  }

  @Test
  void leadingDotNumbersFormatWithALeadingZero() {
    assertEquals("x = 0.5\nd = 0.5s\n", format("x = .5\nd = .5s\n"));
  }
}
