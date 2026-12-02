package io.github.scoriumlang.scorium;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class ParserTest {

  private static Document parse(String src) {
    return Parser.parse(src, ParseOptions.DEFAULT);
  }

  @Test
  void leafDeclarationParsesKeyAndValue() {
    Document doc = parse("port = 8080\n");
    assertEquals(1, doc.items().size());
    ItemKind.LeafDecl leaf = assertInstanceOf(ItemKind.LeafDecl.class, doc.items().get(0).kind());
    assertEquals("port", leaf.key());
    assertEquals(new Expr.IntLit(8080L), leaf.value());
  }

  @Test
  void nodeWithQuotedHeaderAndBody() {
    Document doc = parse("server \"primary\" {\n    port = 8080\n}\n");
    ItemKind.NodeDecl node = assertInstanceOf(ItemKind.NodeDecl.class, doc.items().get(0).kind());
    assertEquals("server", node.name());
    assertEquals(new HeaderValue(true, "primary"), node.header());
    assertEquals(1, node.body().size());
  }

  @Test
  void nodeWithNoHeaderHasNullHeader() {
    Document doc = parse("server {\n}\n");
    ItemKind.NodeDecl node = assertInstanceOf(ItemKind.NodeDecl.class, doc.items().get(0).kind());
    assertNull(node.header());
  }

  @Test
  void ifElseifElseParsesAllBranches() {
    Document doc = parse("if a then\n    x = 1\nelseif b then\n    x = 2\nelse\n    x = 3\nend\n");
    ItemKind.IfStmt ifStmt = assertInstanceOf(ItemKind.IfStmt.class, doc.items().get(0).kind());
    assertEquals(1, ifStmt.elifs().size());
    assertTrue(ifStmt.hasElse());
    assertEquals(1, ifStmt.elseBody().size());
  }

  @Test
  void numericForLoopWithStep() {
    Document doc = parse("for i = 1, 10, 2 do\nend\n");
    ItemKind.ForStmt forStmt = assertInstanceOf(ItemKind.ForStmt.class, doc.items().get(0).kind());
    assertEquals("i", forStmt.varName());
    assertEquals(new Expr.IntLit(2L), forStmt.step());
  }

  @Test
  void functionDefinitionCollectsParams() {
    Document doc = parse("fn service(name, port) {\n}\n");
    ItemKind.FnDef fn = assertInstanceOf(ItemKind.FnDef.class, doc.items().get(0).kind());
    assertEquals(List.of("name", "port"), fn.params());
  }

  @Test
  void includeStatementParsesPathExpression() {
    Document doc = parse("include \"theme.scor\"\n");
    ItemKind.IncludeStmt inc =
        assertInstanceOf(ItemKind.IncludeStmt.class, doc.items().get(0).kind());
    assertEquals(new Expr.StrLitExpr(new StrLit.Quoted("theme.scor")), inc.path());
  }

  @Test
  void scriptBlockCapturesRawLuaVerbatim() {
    Document doc = parse("script {\nprint(1)\n}\n");
    ItemKind.ScriptBlock block =
        assertInstanceOf(ItemKind.ScriptBlock.class, doc.items().get(0).kind());
    assertEquals("\nprint(1)\n", block.raw());
  }

  @Test
  void operatorPrecedenceMulBindsTighterThanAdd() {
    Document doc = parse("x = 1 + 2 * 3\n");
    ItemKind.LeafDecl leaf = (ItemKind.LeafDecl) doc.items().get(0).kind();
    Expr.Binary add = assertInstanceOf(Expr.Binary.class, leaf.value());
    assertEquals(BinOp.ADD, add.op());
    assertEquals(new Expr.IntLit(1L), add.left());
    Expr.Binary mul = assertInstanceOf(Expr.Binary.class, add.right());
    assertEquals(BinOp.MUL, mul.op());
  }

  @Test
  void methodCallOnMemberExpression() {
    Document doc = parse("x = accent.darken(0.2)\n");
    ItemKind.LeafDecl leaf = (ItemKind.LeafDecl) doc.items().get(0).kind();
    Expr.Call call = assertInstanceOf(Expr.Call.class, leaf.value());
    Expr.Member member = assertInstanceOf(Expr.Member.class, call.callee());
    assertEquals("darken", member.field());
    assertEquals(new Expr.Ident("accent"), member.base());
  }

  @Test
  void itemSpanCoversTheWholeStatement() {
    Document doc = parse("port = 8080\n");
    SourceSpan span = doc.items().get(0).span();
    assertEquals(0, span.start());
    assertEquals("port = 8080".length(), span.end());
  }

  @Test
  void leadingAndTrailingCommentsBecomeTrivia() {
    Document doc = parse("# leading\nport = 8080 # trailing\n");
    Trivia trivia = doc.items().get(0).trivia();
    assertEquals(1, trivia.leading().size());
    assertEquals(" leading", trivia.leading().get(0).text());
    assertEquals(" trailing", trivia.trailing().text());
  }

  @Test
  void blankLineBeforeIsDetected() {
    Document doc = parse("a = 1\n\nb = 2\n");
    assertTrue(doc.items().get(1).trivia().blankLineBefore());
  }

  @Test
  void unterminatedNodeReportsUnexpectedEof() {
    ParseException e = assertThrows(ParseException.class, () -> parse("server {\n"));
    assertEquals("scorium::parse::unexpected_eof", e.code());
  }

  @Test
  void invalidValueTokenReportsUnexpectedToken() {
    ParseException e = assertThrows(ParseException.class, () -> parse("value = ]\n"));
    assertEquals("scorium::parse::unexpected_token", e.code());
  }

  @Test
  void dollarInterpolationIsRejectedInExpressions() {
    ParseException e = assertThrows(ParseException.class, () -> parse("result = 1 + $value\n"));
    assertEquals("scorium::parse::dollar_in_expression", e.code());
  }

  @Test
  void atNameIsRejectedInExpressions() {
    ParseException e = assertThrows(ParseException.class, () -> parse("gaps = @base * 2\n"));
    assertEquals("scorium::parse::at_in_expression", e.code());
  }

  @Test
  void reservedWordIsRejectedAsAFunctionName() {
    ParseException e = assertThrows(ParseException.class, () -> parse("fn if() {\n}\n"));
    assertEquals("scorium::parse::reserved_word", e.code());
  }

  @Test
  void deeplyNestedParenthesesAreADiagnosticNotAStackOverflow() {
    String src = "a = " + "(".repeat(5000) + "1" + ")".repeat(5000) + "\n";
    ParseException e = assertThrows(ParseException.class, () -> parse(src));
    assertEquals("scorium::parse::nesting_too_deep", e.code());
  }

  @Test
  void deeplyNestedNodesAreADiagnosticNotAStackOverflow() {
    StringBuilder src = new StringBuilder();
    for (int n = 0; n < 5000; n++) {
      src.append("n").append(n).append(" {\n");
    }
    src.append("}\n".repeat(5000));
    ParseException e = assertThrows(ParseException.class, () -> parse(src.toString()));
    assertEquals("scorium::parse::nesting_too_deep", e.code());
  }

  @Test
  void nestingLimitCountsListsUnaryChainsAndBlocksTogether() {
    assertEquals("scorium::parse::nesting_too_deep", parseError("a = " + "[".repeat(300)));
    assertEquals("scorium::parse::nesting_too_deep", parseError("a = " + "not ".repeat(300) + "x"));
    assertEquals("scorium::parse::nesting_too_deep", parseError("a = " + "f(".repeat(300)));
    String mixed = "n {\n".repeat(200) + "a = " + "(".repeat(100) + "1" + ")".repeat(100);
    assertEquals("scorium::parse::nesting_too_deep", parseError(mixed));
  }

  @Test
  void nestingUpToTheLimitStillParses() {
    String src = "a = " + "(".repeat(255) + "1" + ")".repeat(255) + "\n";
    assertEquals(1, parse(src).items().size());
    ParseOptions tight = new ParseOptions("t.scor", 3);
    assertEquals(
        "scorium::parse::nesting_too_deep",
        assertThrows(ParseException.class, () -> Parser.parse("a = ((((1))))\n", tight)).code());
    assertEquals(1, Parser.parse("a = ((1))\n", tight).items().size());
  }

  @Test
  void manyNewlinesInsideAListDoNotOverflowTheLexer() {
    String src = "a = [1," + "\n".repeat(200_000) + "2]\n";
    assertEquals(1, parse(src).items().size());
  }

  private static String parseError(String src) {
    return assertThrows(ScoriumException.class, () -> parse(src)).code();
  }

  @Test
  void binaryOperandsCountTowardTheNestingLimit() {
    ParseOptions two = new ParseOptions("t.scor", 2);
    assertEquals(1, Parser.parse("x = 1 + 2 + 3\n", two).items().size());
    assertEquals(
        "scorium::parse::nesting_too_deep",
        assertThrows(ParseException.class, () -> Parser.parse("x = 1 + 2 + 3 + 4\n", two)).code());
    assertEquals(
        "scorium::parse::nesting_too_deep",
        assertThrows(ParseException.class, () -> Parser.parse("x = ((1)) + 2\n", two)).code());
    String longSum = "x = 1" + " + 1".repeat(100_000) + "\n";
    assertEquals("scorium::parse::nesting_too_deep", parseError(longSum));
  }

  @Test
  void bodiesCountButConditionsDoNot() {
    ParseOptions two = new ParseOptions("t.scor", 2);
    assertEquals(1, Parser.parse("if (1) then\n    x = (1)\nend\n", two).items().size());
    assertEquals(
        "scorium::parse::nesting_too_deep",
        assertThrows(
                ParseException.class,
                () -> Parser.parse("n {\n    if true then\n        x = (1)\n    end\n}\n", two))
            .code());
    ParseOptions five = new ParseOptions("t.scor", 5);
    assertEquals(
        "scorium::parse::nesting_too_deep",
        assertThrows(
                ParseException.class,
                () ->
                    Parser.parse(
                        "n {\n    if true then\n        x = [(- (1))]\n    end\n}\n", five))
            .code());
  }

  @Test
  void comparisonsDoNotChain() {
    for (String src : List.of("x = 1 < 2 < 3\n", "x = 1 == 1 == true\n")) {
      assertEquals("scorium::parse::unexpected_token", parseError(src), src);
    }
  }

  @Test
  void twoItemsOnOneLineAreAnError() {
    for (String src : List.of("a = 1 b = 2\n", "fn f() {\n}\nf() f()\n")) {
      assertEquals("scorium::parse::unexpected_token", parseError(src), src);
    }
  }

  @Test
  void postfixChainsAndOneLineBodiesParse() {
    String src = "x = c.darken(0.5).lighten(0.5)\ny = (c).darken(1)\nz = [1] == [1]\nn { x = 1 }\n";
    assertEquals(4, parse(src).items().size());
  }

  @Test
  void stackExhaustionWhileParsingIsADiagnostic() throws InterruptedException {
    String src = "a = " + "(".repeat(20_000) + "1" + ")".repeat(20_000) + "\n";
    ParseOptions huge = new ParseOptions("t.scor", 1_000_000);
    Object[] outcome = new Object[1];
    Thread small =
        new Thread(
            null,
            () -> {
              try {
                outcome[0] = Parser.parse(src, huge);
              } catch (Throwable t) {
                outcome[0] = t;
              }
            },
            "small-stack",
            128 * 1024);
    small.start();
    small.join();
    ParseException e = assertInstanceOf(ParseException.class, outcome[0]);
    assertEquals("scorium::parse::nesting_too_deep", e.code());
  }
}
