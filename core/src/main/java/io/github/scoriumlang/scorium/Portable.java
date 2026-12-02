package io.github.scoriumlang.scorium;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds the stable, implementation-neutral syntax tree used by {@code scorium parse --json}
 * (scorium-spec's {@code tooling/README.md}, "scorium.ast/1") -- implementation-specific spans and
 * trivia are omitted. Returns a generic tree of {@link Map}/{@link List}/{@link String}/{@link
 * Boolean}/{@code null} rather than any JSON type: {@code core} has no JSON dependency, so
 * serializing this to actual JSON text is the caller's job (see the {@code cli} module).
 */
public final class Portable {

  private Portable() {}

  public static Map<String, Object> toPortable(Document document) {
    Map<String, Object> root = new LinkedHashMap<>();
    root.put("type", "document");
    root.put("language_version", Version.SCORIUM_LANGUAGE_VERSION);
    root.put("items", portableItems(document.items()));
    return root;
  }

  private static List<Object> portableItems(List<Item> items) {
    return items.stream().map(Portable::portableItem).map(Object.class::cast).toList();
  }

  private static Map<String, Object> portableItem(Item item) {
    return switch (item.kind()) {
      case ItemKind.LeafDecl(String key, Expr value) ->
          map("kind", "leaf", "key", key, "value", portableExpr(value));
      case ItemKind.NodeDecl(String name, HeaderValue header, List<Item> body) -> {
        Map<String, Object> headerJson = null;
        if (header != null) {
          headerJson = map("kind", header.quoted() ? "quoted" : "bare", "text", header.text());
        }
        yield map("kind", "node", "name", name, "header", headerJson, "body", portableItems(body));
      }
      case ItemKind.VarDef(String name, Expr value) ->
          map("kind", "var", "name", name, "value", portableExpr(value));
      case ItemKind.IncludeStmt(Expr path) -> map("kind", "include", "path", portableExpr(path));
      case ItemKind.IfStmt(
              Expr cond,
              List<Item> thenBody,
              List<IfBranch> elifs,
              List<Item> elseBody,
              boolean hasElse) -> {
        List<Object> elifsJson =
            elifs.stream()
                .map(
                    branch ->
                        (Object)
                            map(
                                "condition",
                                portableExpr(branch.cond()),
                                "body",
                                portableItems(branch.body())))
                .toList();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("kind", "if");
        result.put("condition", portableExpr(cond));
        result.put("then", portableItems(thenBody));
        result.put("else_if", elifsJson);
        result.put("else", hasElse ? portableItems(elseBody) : null);
        yield result;
      }
      case ItemKind.ForStmt(String varName, Expr start, Expr stop, Expr step, List<Item> body) -> {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("kind", "for");
        result.put("variable", varName);
        result.put("start", portableExpr(start));
        result.put("stop", portableExpr(stop));
        result.put("step", step != null ? portableExpr(step) : null);
        result.put("body", portableItems(body));
        yield result;
      }
      case ItemKind.WhileStmt(Expr cond, List<Item> body) ->
          map("kind", "while", "condition", portableExpr(cond), "body", portableItems(body));
      case ItemKind.LocalStmt(String name, Expr value) ->
          map("kind", "local", "name", name, "value", portableExpr(value));
      case ItemKind.ReturnStmt(Expr value) ->
          map("kind", "return", "value", value != null ? portableExpr(value) : null);
      case ItemKind.FnDef(String name, List<String> params, List<Item> body) ->
          map("kind", "function", "name", name, "parameters", params, "body", portableItems(body));
      case ItemKind.ExprStmt(Expr expr) -> map("kind", "call", "expression", portableExpr(expr));
      case ItemKind.ScriptBlock(String raw) -> map("kind", "script", "raw", raw);
    };
  }

  private static Map<String, Object> portableExpr(Expr expr) {
    return switch (expr) {
      case Expr.IntLit(long v) -> map("kind", "int", "value", Long.toString(v));
      case Expr.FloatLit(double v) -> map("kind", "float", "value", portableFloat(v));
      case Expr.BoolLit(boolean v) -> map("kind", "bool", "value", v);
      case Expr.NilLit ignored -> map("kind", "nil");
      case Expr.ColorLit(String hex) ->
          map("kind", "color", "value", hex.toUpperCase(java.util.Locale.ROOT));
      case Expr.DurationLit(double amount, String unit) ->
          map("kind", "duration", "amount", portableFloat(amount), "unit", unit);
      case Expr.StrLitExpr(StrLit lit) -> map("kind", "string", "value", portableString(lit));
      case Expr.ListLit(List<Expr> items) ->
          map(
              "kind",
              "list",
              "items",
              items.stream().map(Portable::portableExpr).map(Object.class::cast).toList());
      case Expr.Ident(String name) -> map("kind", "identifier", "name", name);
      case Expr.Unary(UnOp op, Expr operand) ->
          map("kind", "unary", "operator", opText(op), "operand", portableExpr(operand));
      case Expr.Binary(BinOp op, Expr left, Expr right) ->
          map(
              "kind",
              "binary",
              "operator",
              opText(op),
              "left",
              portableExpr(left),
              "right",
              portableExpr(right));
      case Expr.Member(Expr base, String field) ->
          map("kind", "member", "base", portableExpr(base), "field", field);
      case Expr.Call(Expr callee, List<Expr> args) ->
          map(
              "kind",
              "invoke",
              "callee",
              portableExpr(callee),
              "arguments",
              args.stream().map(Portable::portableExpr).map(Object.class::cast).toList());
    };
  }

  private static Map<String, Object> portableString(StrLit lit) {
    return switch (lit) {
      case StrLit.Quoted(String text) -> map("kind", "quoted", "text", text);
      case StrLit.Bare(List<BarePart> parts) ->
          map(
              "kind",
              "bare",
              "parts",
              parts.stream()
                  .map(
                      part ->
                          (Object)
                              (part instanceof BarePart.Literal(String text)
                                  ? map("kind", "literal", "text", text)
                                  : map(
                                      "kind",
                                      "interpolation",
                                      "name",
                                      ((BarePart.Interp) part).name())))
                  .toList());
    };
  }

  /**
   * Shortest round-trip plain decimal, the same spelling scorium-rs's {@code f64} display uses
   * ({@code 1}, {@code 0.0000001}, {@code 100000000000000000000}), never Java's {@code 1.0} or
   * {@code 1.0E20}.
   */
  private static String portableFloat(double value) {
    return Values.formatFloatTagged(value);
  }

  private static String opText(UnOp op) {
    return op == UnOp.NEG ? "neg" : "not";
  }

  private static String opText(BinOp op) {
    return switch (op) {
      case ADD -> "add";
      case SUB -> "sub";
      case MUL -> "mul";
      case DIV -> "div";
      case MOD -> "mod";
      case EQ -> "eq";
      case NOT_EQ -> "noteq";
      case LT -> "lt";
      case GT -> "gt";
      case LTE -> "lte";
      case GTE -> "gte";
      case AND -> "and";
      case OR -> "or";
    };
  }

  private static Map<String, Object> map(Object... kv) {
    Map<String, Object> m = new LinkedHashMap<>();
    for (int i = 0; i < kv.length; i += 2) {
      m.put((String) kv[i], kv[i + 1]);
    }
    return m;
  }
}
