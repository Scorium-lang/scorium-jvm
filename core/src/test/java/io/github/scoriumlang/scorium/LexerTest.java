package io.github.scoriumlang.scorium;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class LexerTest {

  private static List<Token> lex(String src) {
    return new Lexer(src, "<test>").tokenize();
  }

  @Test
  void identifiersKeywordsAndPunctuationAreRecognized() {
    List<Token> tokens = lex("port = 8080\n");
    assertEquals(TokenKind.IDENT, tokens.get(0).kind());
    assertEquals("port", tokens.get(0).text());
    assertEquals(TokenKind.EQ, tokens.get(1).kind());
    assertEquals(TokenKind.INT, tokens.get(2).kind());
    assertEquals(8080L, tokens.get(2).intValue());
    assertEquals(TokenKind.NEWLINE, tokens.get(3).kind());
    assertEquals(TokenKind.EOF, tokens.get(4).kind());
  }

  @Test
  void floatKeepsItsExactValue() {
    Token tok = lex("x = 1.5\n").get(2);
    assertEquals(TokenKind.FLOAT, tok.kind());
    assertEquals(1.5, tok.floatValue());
  }

  @Test
  void colorLiteralNormalizesToUppercaseHex() {
    Token tok = lex("c = #ff00aa\n").get(2);
    assertEquals(TokenKind.COLOR, tok.kind());
    assertEquals("FF00AA", tok.colorHex());
  }

  @Test
  void durationLiteralCapturesAmountAndUnit() {
    Token tok = lex("d = 600ms\n").get(2);
    assertEquals(TokenKind.DURATION, tok.kind());
    assertEquals(600.0, tok.durationAmount());
    assertEquals("ms", tok.durationUnit());
  }

  @Test
  void quotedStringDecodesEscapes() {
    Token tok = lex("s = \"a\\nb\\tc\\\"d\"\n").get(2);
    assertEquals(TokenKind.STRING, tok.kind());
    assertEquals("a\nb\tc\"d", tok.stringValue());
  }

  @Test
  void bareRunWithInterpolationProducesBarestrParts() {
    Token tok = lex("binding = $mod+Return\n").get(2);
    assertEquals(TokenKind.BARESTR, tok.kind());
    assertEquals(
        List.of(new BarePart.Interp("mod"), new BarePart.Literal("+Return")), tok.bareParts());
  }

  @Test
  void bareRunWithoutDollarIsPlainIdent() {
    Token tok = lex("binding = SUPER+Return\n").get(2);
    assertEquals(TokenKind.IDENT, tok.kind());
    assertEquals("SUPER+Return", tok.text());
  }

  @Test
  void lineCommentTextExcludesThePrefix() {
    Token tok = lex("# a comment\n").get(0);
    assertEquals(TokenKind.COMMENT, tok.kind());
    assertEquals(" a comment", tok.commentText());
    assertTrue(!tok.commentBlock());
  }

  @Test
  void blockCommentIsMarkedAsBlock() {
    Token tok = lex("--[[ block ]]\n").get(0);
    assertEquals(TokenKind.COMMENT, tok.kind());
    assertEquals(" block ", tok.commentText());
    assertTrue(tok.commentBlock());
  }

  @Test
  void scriptBodyIsCapturedVerbatimByBraceDepth() {
    List<Token> tokens = lex("script { if x { y } }\n");
    assertEquals(TokenKind.SCRIPT, tokens.get(0).kind());
    assertEquals(TokenKind.RAWSCRIPT, tokens.get(1).kind());
    assertEquals(" if x { y } ", tokens.get(1).scriptRaw());
  }

  @Test
  void invalidStringEscapeReportsUnexpectedChar() {
    LexException e = assertThrows(LexException.class, () -> lex("value = \"bad\\q\"\n"));
    assertEquals("scorium::lex::unexpected_char", e.code());
  }

  @Test
  void unterminatedBlockCommentIsExplicit() {
    LexException e = assertThrows(LexException.class, () -> lex("--[[ never closed"));
    assertEquals("scorium::lex::unterminated_comment", e.code());
  }

  @Test
  void unterminatedQuotedStringIsExplicit() {
    LexException e = assertThrows(LexException.class, () -> lex("value = \"never closed\n"));
    assertEquals("scorium::lex::unterminated_string", e.code());
  }

  @Test
  void squeezedOperatorIsALexErrorNotABareString() {
    LexException e = assertThrows(LexException.class, () -> lex("size = base*2"));
    assertEquals("scorium::lex::squeezed_operator", e.code());
  }

  @Test
  void plusMinusNeverTriggerSqueezedOperator() {
    // Embeddable unspaced inside a bare word/number context -- must not throw.
    assertEquals(TokenKind.IDENT, lex("x = a-1\n").get(2).kind());
  }

  @Test
  void digitLedWordsThatAreNotNumbersAreBareWords() {
    for (String word :
        List.of(
            "1920x1080",
            "10.0.0.1",
            "2024-01-15",
            "3270Medium",
            "1st",
            "1h",
            "1.5e3",
            "1e5",
            "5.",
            "5.s",
            "1.2.3s",
            "1+2",
            "1-2")) {
      List<Token> tokens = lex("x = " + word + "\n");
      assertEquals(TokenKind.IDENT, tokens.get(2).kind(), word);
      assertEquals(word, tokens.get(2).text(), word);
      assertEquals(TokenKind.NEWLINE, tokens.get(3).kind(), word);
    }
  }

  @Test
  void spacedArithmeticStillLexesAsOperators() {
    for (String src : List.of("x = 1 - 2\n", "x = 1 -2\n", "x = 1- 2\n")) {
      List<Token> tokens = lex(src);
      assertEquals(TokenKind.INT, tokens.get(2).kind(), src);
      assertEquals(TokenKind.MINUS, tokens.get(3).kind(), src);
      assertEquals(TokenKind.INT, tokens.get(4).kind(), src);
    }
  }

  @Test
  void squeezedNonAdditiveOperatorsAfterADigitWordAreErrors() {
    for (String src : List.of("x = 1*2", "x = 1<2", "x = 1==2", "x = 1~=2", "x = 1920x1080/2")) {
      LexException e = assertThrows(LexException.class, () -> lex(src), src);
      assertEquals("scorium::lex::squeezed_operator", e.code(), src);
    }
  }

  @Test
  void leadingDotNumbersAreFloatsAndDurations() {
    Token f = lex("x = .5\n").get(2);
    assertEquals(TokenKind.FLOAT, f.kind());
    assertEquals(0.5, f.floatValue());
    Token d = lex("x = .5s\n").get(2);
    assertEquals(TokenKind.DURATION, d.kind());
    assertEquals(0.5, d.durationAmount());
    assertEquals("s", d.durationUnit());
    assertEquals(TokenKind.FLOAT, lex("x = [.25, -.5]\n").get(3).kind());
  }

  @Test
  void hugeDurationAmountsAreNotRangeChecked() {
    Token d = lex("x = 10000000000000000000ms\n").get(2);
    assertEquals(TokenKind.DURATION, d.kind());
    assertEquals(1e19, d.durationAmount());
  }

  @Test
  void integerLiteralOutsideI64IsAnErrorNotClamped() {
    for (String src :
        List.of(
            "x = 9223372036854775808",
            "x = -9223372036854775808",
            "x = 99999999999999999999",
            "n 99999999999999999999 {\n}",
            "x = [1, 99999999999999999999]")) {
      LexException e = assertThrows(LexException.class, () -> lex(src), src);
      assertEquals("scorium::lex::integer_out_of_range", e.code(), src);
    }
    assertEquals(Long.MAX_VALUE, lex("x = 9223372036854775807\n").get(2).intValue());
  }

  @Test
  void scriptBodyScanningSkipsLuaStringsAndComments() {
    String body =
        "\n  local s = \"}\"\n  local q = '{'\n  local e = \"\\\"}\"\n  -- }\n"
            + "  local t = [[}]]\n  --[==[ } ]==]\n  local u = [=[ ]] } ]=]\n";
    List<Token> tokens = lex("script {" + body + "}\nx = 1\n");
    assertEquals(TokenKind.RAWSCRIPT, tokens.get(1).kind());
    assertEquals(body, tokens.get(1).scriptRaw());
    assertEquals("x", tokens.get(3).text());
  }

  @Test
  void unterminatedLuaLongBracketInAScriptIsUnexpectedEof() {
    ScoriumException e =
        assertThrows(ScoriumException.class, () -> lex("script {\n  local t = [[ }\n}\n"));
    assertEquals("scorium::parse::unexpected_eof", e.code());
  }
}
