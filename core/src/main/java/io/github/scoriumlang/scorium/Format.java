package io.github.scoriumlang.scorium;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Renders a {@link Document} as canonical source (scorium-spec §4). Output is declared
 * byte-identical across every conforming implementation for the same input and options -- not
 * merely idempotent within one -- so this mirrors scorium-go's/scorium-rust's own printer exactly,
 * not "a" tidy rendering.
 */
public final class Format {

  private Format() {}

  private static final int PREC_OR = 1;
  private static final int PREC_AND = 3;
  private static final int PREC_COMPARE = 5;
  private static final int PREC_ADD = 7;
  private static final int PREC_MUL = 9;
  private static final int PREC_UNARY = 11;
  private static final int PREC_POSTFIX = 13;
  private static final int PREC_PRIMARY = 15;

  private static final Map<BinOp, Integer> BIN_OP_PRECEDENCE = new EnumMap<>(BinOp.class);
  private static final Map<BinOp, String> BIN_OP_SYMBOL = new EnumMap<>(BinOp.class);

  static {
    BIN_OP_PRECEDENCE.put(BinOp.OR, PREC_OR);
    BIN_OP_PRECEDENCE.put(BinOp.AND, PREC_AND);
    for (BinOp op : List.of(BinOp.EQ, BinOp.NOT_EQ, BinOp.LT, BinOp.GT, BinOp.LTE, BinOp.GTE)) {
      BIN_OP_PRECEDENCE.put(op, PREC_COMPARE);
    }
    BIN_OP_PRECEDENCE.put(BinOp.ADD, PREC_ADD);
    BIN_OP_PRECEDENCE.put(BinOp.SUB, PREC_ADD);
    BIN_OP_PRECEDENCE.put(BinOp.MUL, PREC_MUL);
    BIN_OP_PRECEDENCE.put(BinOp.DIV, PREC_MUL);
    BIN_OP_PRECEDENCE.put(BinOp.MOD, PREC_MUL);

    BIN_OP_SYMBOL.put(BinOp.ADD, "+");
    BIN_OP_SYMBOL.put(BinOp.SUB, "-");
    BIN_OP_SYMBOL.put(BinOp.MUL, "*");
    BIN_OP_SYMBOL.put(BinOp.DIV, "/");
    BIN_OP_SYMBOL.put(BinOp.MOD, "%");
    BIN_OP_SYMBOL.put(BinOp.EQ, "==");
    BIN_OP_SYMBOL.put(BinOp.NOT_EQ, "~=");
    BIN_OP_SYMBOL.put(BinOp.LT, "<");
    BIN_OP_SYMBOL.put(BinOp.GT, ">");
    BIN_OP_SYMBOL.put(BinOp.LTE, "<=");
    BIN_OP_SYMBOL.put(BinOp.GTE, ">=");
    BIN_OP_SYMBOL.put(BinOp.AND, "and");
    BIN_OP_SYMBOL.put(BinOp.OR, "or");
  }

  public static String format(Document doc, FormatOptions options) {
    FormatOptions opts =
        (options == null || options.indentWidth() <= 0) ? FormatOptions.DEFAULT : options;
    Printer p = new Printer(opts);
    p.printItems(doc.items(), 0);
    p.printComments(doc.trailing(), 0);
    return p.finish();
  }

  private static final class Printer {
    private final FormatOptions opts;
    private final StringBuilder out = new StringBuilder();

    Printer(FormatOptions opts) {
      this.opts = opts;
    }

    String finish() {
      String s = out.toString();
      while (s.endsWith("\n\n")) {
        s = s.substring(0, s.length() - 1);
      }
      if (!s.isEmpty() && !s.endsWith("\n")) {
        s += "\n";
      }
      return s;
    }

    void indent(int depth) {
      out.append(" ".repeat(depth * opts.indentWidth()));
    }

    /**
     * Prints a body's items. A blank line is never printed before the first item, so a blank line
     * right after {@code {} (or at the start of the file) is dropped and formatting is idempotent.
     */
    void printItems(List<Item> items, int depth) {
      boolean first = true;
      for (Item item : items) {
        Trivia trivia = item.trivia();
        if (trivia.blankLineBefore() && !first) {
          out.append("\n");
        }
        first = false;
        printComments(trivia.leading(), depth);
        indent(depth);
        printItemKind(item, trivia, depth);
        if (trivia.trailing() != null) {
          out.append(" ").append(renderComment(trivia.trailing()));
        }
        out.append("\n");
      }
    }

    void printComments(List<Comment> comments, int depth) {
      for (Comment c : comments) {
        indent(depth);
        out.append(renderComment(c));
        out.append("\n");
      }
    }

    /** Prints body {@code index} of an item: its items, then the comments that closed it. */
    void printBody(List<Item> body, Trivia trivia, int index, int depth) {
      printItems(body, depth + 1);
      printComments(trivia.closing(index), depth + 1);
    }

    void printItemKind(Item item, Trivia trivia, int depth) {
      switch (item.kind()) {
        case ItemKind.LeafDecl(String key, Expr value) -> {
          out.append(key).append(" = ");
          printExprPrec(value, 0);
        }
        case ItemKind.NodeDecl(String name, HeaderValue header, List<Item> body) -> {
          out.append(name);
          if (header != null) {
            out.append(" ");
            printHeader(header);
          }
          out.append(" {\n");
          printBody(body, trivia, 0, depth);
          indent(depth);
          out.append("}");
        }
        case ItemKind.VarDef(String name, Expr value) -> {
          out.append("@").append(name).append(" = ");
          printExprPrec(value, 0);
        }
        case ItemKind.IncludeStmt(Expr path) -> {
          out.append("include ");
          printExprPrec(path, 0);
        }
        case ItemKind.IfStmt(
                Expr cond,
                List<Item> thenBody,
                List<IfBranch> elifs,
                List<Item> elseBody,
                boolean hasElse) -> {
          out.append("if ");
          printExprPrec(cond, 0);
          out.append(" then\n");
          printBody(thenBody, trivia, 0, depth);
          int bodyIndex = 1;
          for (IfBranch elif : elifs) {
            indent(depth);
            out.append("elseif ");
            printExprPrec(elif.cond(), 0);
            out.append(" then\n");
            printBody(elif.body(), trivia, bodyIndex++, depth);
          }
          if (hasElse) {
            indent(depth);
            out.append("else\n");
            printBody(elseBody, trivia, bodyIndex, depth);
          }
          indent(depth);
          out.append("end");
        }
        case ItemKind.ForStmt(
                String varName,
                Expr start,
                Expr stop,
                Expr step,
                List<Item> body) -> {
          out.append("for ").append(varName).append(" = ");
          printExprPrec(start, 0);
          out.append(", ");
          printExprPrec(stop, 0);
          if (step != null) {
            out.append(", ");
            printExprPrec(step, 0);
          }
          out.append(" do\n");
          printBody(body, trivia, 0, depth);
          indent(depth);
          out.append("end");
        }
        case ItemKind.WhileStmt(Expr cond, List<Item> body) -> {
          out.append("while ");
          printExprPrec(cond, 0);
          out.append(" do\n");
          printBody(body, trivia, 0, depth);
          indent(depth);
          out.append("end");
        }
        case ItemKind.LocalStmt(String name, Expr value) -> {
          out.append("local ").append(name).append(" = ");
          printExprPrec(value, 0);
        }
        case ItemKind.ReturnStmt(Expr value) -> {
          out.append("return");
          if (value != null) {
            out.append(" ");
            printExprPrec(value, 0);
          }
        }
        case ItemKind.FnDef(String name, List<String> params, List<Item> body) -> {
          out.append("fn ")
              .append(name)
              .append("(")
              .append(String.join(", ", params))
              .append(") {\n");
          printBody(body, trivia, 0, depth);
          indent(depth);
          out.append("}");
        }
        case ItemKind.ExprStmt(Expr expr) -> printExprPrec(expr, 0);
        // Never reformatted -- printed byte-for-byte (scorium-spec §1/§4).
        case ItemKind.ScriptBlock(String raw) -> out.append("script {").append(raw).append("}");
      }
    }

    void printHeader(HeaderValue h) {
      if (!h.quoted()) {
        out.append(h.text());
        return;
      }
      out.append("\"").append(escapeStr(h.text())).append("\"");
    }

    void printStrLit(StrLit lit) {
      switch (lit) {
        case StrLit.Quoted(String text) -> out.append("\"").append(escapeStr(text)).append("\"");
        case StrLit.Bare(List<BarePart> parts) -> {
          for (BarePart part : parts) {
            switch (part) {
              case BarePart.Literal(String text) -> out.append(text);
              case BarePart.Interp(String name) -> out.append("$").append(name);
            }
          }
        }
      }
    }

    void printExprPrec(Expr expr, int minPrec) {
      int prec = exprPrecedence(expr);
      boolean parenthesize = prec < minPrec;
      if (parenthesize) {
        out.append("(");
      }
      switch (expr) {
        case Expr.IntLit(long v) -> out.append(v);
        case Expr.FloatLit(double v) -> out.append(formatFloat(v));
        case Expr.BoolLit(boolean v) -> out.append(v ? "true" : "false");
        case Expr.NilLit ignored -> out.append("nil");
        case Expr.ColorLit(String hex) -> out.append("#").append(hex);
        case Expr.DurationLit(double amount, String unit) ->
            out.append(Values.formatFloatPlain(amount)).append(unit);
        case Expr.StrLitExpr(StrLit lit) -> printStrLit(lit);
        case Expr.ListLit(List<Expr> items) -> {
          out.append("[");
          for (int i = 0; i < items.size(); i++) {
            if (i > 0) {
              out.append(", ");
            }
            printExprPrec(items.get(i), 0);
          }
          out.append("]");
        }
        case Expr.Ident(String name) -> out.append(name);
        case Expr.Unary(UnOp op, Expr operand) -> {
          out.append(op == UnOp.NEG ? "-" : "not ");
          // A unary operand that is itself unary is parenthesized: `-(-1)`, `not (not x)`.
          // Without parens `- -1` would print as `--1`, a comment.
          printExprPrec(operand, PREC_UNARY + 1);
        }
        case Expr.Binary(BinOp op, Expr left, Expr right) -> {
          int opPrec = BIN_OP_PRECEDENCE.get(op);
          // Comparisons are non-associative (scorium-spec §1), so a comparison operand on either
          // side keeps its parentheses: `(1 == 1) == true`.
          printExprPrec(left, opPrec == PREC_COMPARE ? opPrec + 1 : opPrec);
          out.append(" ").append(BIN_OP_SYMBOL.get(op)).append(" ");
          // Left-associative: the right operand needs strictly higher
          // precedence to preserve an explicitly grouped right-associated
          // expression like `a - (b - c)`, which is not `a - b - c`.
          printExprPrec(right, opPrec + 1);
        }
        case Expr.Member(Expr base, String field) -> {
          printExprPrec(base, PREC_POSTFIX);
          out.append(".").append(field);
        }
        case Expr.Call(Expr callee, List<Expr> args) -> {
          printExprPrec(callee, PREC_POSTFIX);
          out.append("(");
          for (int i = 0; i < args.size(); i++) {
            if (i > 0) {
              out.append(", ");
            }
            printExprPrec(args.get(i), 0);
          }
          out.append(")");
        }
      }
      if (parenthesize) {
        out.append(")");
      }
    }
  }

  private static int exprPrecedence(Expr expr) {
    return switch (expr) {
      case Expr.Binary(BinOp op, Expr ignoredL, Expr ignoredR) -> BIN_OP_PRECEDENCE.get(op);
      case Expr.Unary ignored -> PREC_UNARY;
      case Expr.Call ignored -> PREC_POSTFIX;
      case Expr.Member ignored -> PREC_POSTFIX;
      default -> PREC_PRIMARY;
    };
  }

  private static String renderComment(Comment c) {
    if (c.block()) {
      return "--[[" + c.text() + "]]";
    }
    return "# " + c.text().strip();
  }

  private static String escapeStr(String s) {
    StringBuilder out = new StringBuilder();
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      switch (c) {
        case '"' -> out.append("\\\"");
        case '\\' -> out.append("\\\\");
        case '\n' -> out.append("\\n");
        case '\t' -> out.append("\\t");
        case '\r' -> out.append("\\r");
        default -> out.append(c);
      }
    }
    return out.toString();
  }

  private static boolean isWholeFloat(double f) {
    return !Double.isNaN(f) && !Double.isInfinite(f) && f == Math.floor(f);
  }

  /**
   * Renders a float for source output. Whole-number floats always print with an explicit decimal
   * point ({@code 1.0}, never {@code 1}) so re-lexing produces a Float again, not an Int --
   * printing {@code 1} would silently change the value's type.
   */
  private static String formatFloat(double f) {
    if (isWholeFloat(f)) {
      return Values.formatFloatPlain(f) + ".0";
    }
    return Values.formatFloatPlain(f);
  }
}
