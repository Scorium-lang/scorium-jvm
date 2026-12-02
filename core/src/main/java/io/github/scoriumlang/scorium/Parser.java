package io.github.scoriumlang.scorium;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Recursive-descent parser producing a {@link Document} from a token stream. Every failure throws
 * an unchecked {@link ParseException} rather than returning a Go-style {@code (T, error)} pair --
 * no behavioral difference, just less call-site boilerplate.
 *
 * <p>Go patches an item's span onto the node after {@code parseItemInner} returns ({@code
 * SetItemSpan}), which {@link Item} being a record can't support. Instead, {@link
 * #parseItemInner()} returns a span-free {@link ItemKind}, and the span (and, separately,
 * leading/trailing trivia) are combined into the final immutable {@link Item} exactly once, in
 * {@link #parseItemsAndTrailing}, only after every piece is known.
 */
public final class Parser {

  private static final Map<TokenKind, BinOp> CMP_OPS = new EnumMap<>(TokenKind.class);
  private static final Map<TokenKind, BinOp> ADD_OPS = new EnumMap<>(TokenKind.class);
  private static final Map<TokenKind, BinOp> MUL_OPS = new EnumMap<>(TokenKind.class);
  private static final Set<TokenKind> RESERVED_WORDS =
      EnumSet.of(
          TokenKind.BOOL,
          TokenKind.NIL,
          TokenKind.AND,
          TokenKind.OR,
          TokenKind.NOT,
          TokenKind.IF,
          TokenKind.THEN,
          TokenKind.ELSEIF,
          TokenKind.ELSE,
          TokenKind.END,
          TokenKind.FOR,
          TokenKind.DO,
          TokenKind.WHILE,
          TokenKind.LOCAL,
          TokenKind.RETURN,
          TokenKind.FN,
          TokenKind.INCLUDE,
          TokenKind.SCRIPT);

  /** Tokens that can directly follow a complete item on its line. */
  private static final Set<TokenKind> ITEM_ENDS =
      EnumSet.of(
          TokenKind.NEWLINE,
          TokenKind.EOF,
          TokenKind.RBRACE,
          TokenKind.END,
          TokenKind.ELSE,
          TokenKind.ELSEIF);

  static {
    CMP_OPS.put(TokenKind.EQEQ, BinOp.EQ);
    CMP_OPS.put(TokenKind.NOTEQ, BinOp.NOT_EQ);
    CMP_OPS.put(TokenKind.LT, BinOp.LT);
    CMP_OPS.put(TokenKind.GT, BinOp.GT);
    CMP_OPS.put(TokenKind.LTE, BinOp.LTE);
    CMP_OPS.put(TokenKind.GTE, BinOp.GTE);
    ADD_OPS.put(TokenKind.PLUS, BinOp.ADD);
    ADD_OPS.put(TokenKind.MINUS, BinOp.SUB);
    MUL_OPS.put(TokenKind.STAR, BinOp.MUL);
    MUL_OPS.put(TokenKind.SLASH, BinOp.DIV);
    MUL_OPS.put(TokenKind.PERCENT, BinOp.MOD);
  }

  /**
   * Lexes and parses {@code src} into a {@link Document}, throwing the first lex/parse error
   * encountered.
   */
  public static Document parse(String src, ParseOptions options) {
    String name =
        (options == null || options.sourceName() == null || options.sourceName().isEmpty())
            ? "<input>"
            : options.sourceName();
    if (src == null) {
      throw new NullPointerException("Parser.parse: source text must not be null");
    }
    SourceFile source = new SourceFile(name, src);
    List<Token> tokens = new Lexer(src, name).tokenize();
    int maxDepth =
        options == null ? ParseOptions.DEFAULT_MAX_NESTING_DEPTH : options.maxNestingDepth();
    Parser parser = new Parser(tokens, source, maxDepth);
    try {
      return parser.parseDocument();
    } catch (StackOverflowError e) {
      // A large configured limit on a small thread stack: still a diagnostic, never a crash.
      throw parser.fail(
          "scorium::parse::nesting_too_deep",
          "nesting is too deep for the available stack (limit " + maxDepth + " levels)",
          parser.tokens.get(Math.min(parser.i, parser.tokens.size() - 1)));
    }
  }

  private final List<Token> tokens;
  private final SourceFile source;
  private final int maxDepth;
  private int i;
  private int depth;
  // Nesting levels the expression most recently returned by a parse method opens below its own
  // root (0 for an atom). See binaryHeight().
  private int lastHeight;
  // > 0 while inside an expression / inside `(...)`, `[...]` or call arguments; see peek().
  private int exprDepth;
  private int groupDepth;
  // Closing comments of the bodies of the item currently being parsed; see parseBodyUntil().
  private List<List<Comment>> closing = new ArrayList<>();

  private Parser(List<Token> tokens, SourceFile source, int maxDepth) {
    this.tokens = tokens;
    this.source = source;
    this.maxDepth = maxDepth;
  }

  /**
   * Enters one level of syntactic nesting (scorium-spec §6): a parenthesized group, list, call
   * argument list, block body, or unary operator. Recursion depth is bounded by this counter, so
   * hostile input fails with a diagnostic instead of a {@link StackOverflowError}. Pair with {@link
   * #leave()}; an error abandons the whole parse, so no unwinding is needed on failure.
   */
  private void enter(Token at) {
    depth++;
    if (depth > maxDepth) {
      throw fail(
          "scorium::parse::nesting_too_deep",
          "nesting is deeper than the limit of " + maxDepth + " levels",
          at);
    }
  }

  private void leave() {
    depth--;
  }

  /**
   * The height of a binary expression whose operands have heights {@code left} and {@code right}.
   * Binary operands count toward the nesting limit (scorium-spec §6: {@code 1 + 2 + 3} is two
   * levels). A loop-built operator chain never recurses, so the levels it adds are checked here,
   * against the depth at which the expression sits, instead of in {@link #enter}.
   */
  private int binaryHeight(int left, int right, Token op) {
    int height = 1 + Math.max(left, right);
    if (depth + height > maxDepth) {
      throw fail(
          "scorium::parse::nesting_too_deep",
          "nesting is deeper than the limit of " + maxDepth + " levels",
          op);
    }
    return height;
  }

  private ParseException fail(String code, String message, Token tok) {
    int end = Math.max(tok.pos() + 1, tok.pos() + tok.text().length());
    return new ParseException(code, message, source, new SourceSpan(tok.pos(), end));
  }

  /** Fails when a {@code $}-interpolated bare string is used as an expression operand. */
  private void rejectDollarBare(Expr expr, Token at) {
    if (!(expr instanceof Expr.StrLitExpr(StrLit lit))
        || !(lit instanceof StrLit.Bare(List<BarePart> parts))) {
      return;
    }
    for (BarePart part : parts) {
      if (part instanceof BarePart.Interp) {
        throw fail(
            "scorium::parse::dollar_in_expression",
            "`$name` cannot be used in an expression; use `name` for an expression value",
            at);
      }
    }
  }

  /**
   * The next token. Inside an expression, comments are skipped (scorium-spec §4: a comment inside
   * an expression or list is accepted and dropped by the formatter), except a comment that ends the
   * item's line: that one is the item's trailing comment and must stay visible to {@link
   * #parseItemsAndTrailing}.
   */
  private Token peek() {
    if ((exprDepth > 0 || groupDepth > 0) && tokens.get(i).kind() == TokenKind.COMMENT) {
      int j = i;
      while (tokens.get(j).kind() == TokenKind.COMMENT) {
        j++;
      }
      if (groupDepth > 0 || !ITEM_ENDS.contains(tokens.get(j).kind())) {
        i = j;
      }
    }
    return tokens.get(i);
  }

  private Token advance() {
    return tokens.get(i++);
  }

  private Token expect(TokenKind kind) {
    Token tok = peek();
    if (tok.kind() != kind) {
      throw fail(
          "scorium::parse::unexpected_token",
          "expected "
              + name(kind)
              + ", found "
              + name(tok.kind())
              + " (\""
              + tok.text()
              + "\") at offset "
              + tok.pos(),
          tok);
    }
    return advance();
  }

  private Token expectName(String context) {
    Token tok = peek();
    if (tok.kind() == TokenKind.IDENT) {
      return advance();
    }
    if (RESERVED_WORDS.contains(tok.kind())) {
      throw fail(
          "scorium::parse::reserved_word",
          "`" + tok.text() + "` is a reserved word, not " + context,
          tok);
    }
    throw fail(
        "scorium::parse::unexpected_token",
        "expected "
            + context
            + ", found "
            + name(tok.kind())
            + " (\""
            + tok.text()
            + "\") at offset "
            + tok.pos(),
        tok);
  }

  private Document parseDocument() {
    ParsedBody body = parseItemsAndTrailing(EnumSet.of(TokenKind.EOF));
    return new Document(body.items(), body.trailing(), source);
  }

  /**
   * Parses items until one of {@code stops} is next, requiring a newline between consecutive items
   * (matches {@link #parseDocument()}'s own top-level rule). Comments dangling right before the
   * stop token (e.g. just before {@code end}) are recorded as the current item's closing comments
   * ({@link Trivia#closing()}), in body order.
   */
  private List<Item> parseBodyUntil(Set<TokenKind> stops) {
    enter(tokens.get(Math.max(0, i - 1))); // every body opens one nesting level (scorium-spec §6)
    ParsedBody body = parseItemsAndTrailing(stops);
    leave();
    closing.add(body.trailing());
    return body.items();
  }

  private record ParsedBody(List<Item> items, List<Comment> trailing) {}

  private record LeadingTrivia(List<Comment> comments, boolean blankLineBefore) {}

  private record SpannedKind(SourceSpan span, ItemKind kind) {}

  /**
   * Collects leading comments and a blank-line flag before each item, and a trailing same-line
   * comment after it, attaching both as {@code item.trivia()} (scorium-spec §4) -- purely for the
   * formatter; evaluation ignores it.
   */
  private ParsedBody parseItemsAndTrailing(Set<TokenKind> stops) {
    List<Item> items = new ArrayList<>();
    while (true) {
      LeadingTrivia leading = collectLeadingTrivia();
      TokenKind kind = peek().kind();
      if (stops.contains(kind)) {
        return new ParsedBody(items, leading.comments());
      }
      if (kind == TokenKind.EOF) {
        throw fail(
            "scorium::parse::unexpected_eof", "unexpected end of file inside a block", peek());
      }
      List<List<Comment>> outerClosing = closing;
      closing = new ArrayList<>();
      SpannedKind parsed = parseItem();
      List<List<Comment>> itemClosing = closing;
      closing = outerClosing;
      Comment trailing = null;
      if (peek().kind() == TokenKind.COMMENT) {
        Token t = advance();
        trailing = new Comment(t.commentText(), t.commentBlock());
      }
      items.add(
          new Item(
              parsed.span(),
              new Trivia(
                  leading.comments(),
                  trailing,
                  leading.blankLineBefore(),
                  List.copyOf(itemClosing)),
              parsed.kind()));
      // Require a separator, but don't consume it here -- the next
      // loop's collectLeadingTrivia must see and count it, or a blank
      // line right after this item would be lost (consuming exactly
      // one newline here, before that count runs, undercounts a
      // following "\n\n" down to a single newline every time).
      TokenKind after = peek().kind();
      if (!stops.contains(after) && after != TokenKind.EOF && after != TokenKind.NEWLINE) {
        throw fail(
            "scorium::parse::unexpected_token",
            "expected newline, found "
                + name(after)
                + " (\""
                + peek().text()
                + "\") at offset "
                + peek().pos(),
            peek());
      }
    }
  }

  /**
   * Consumes any run of newlines/comments before the next item, returning the comments as leading
   * trivia and whether at least one blank line (2+ consecutive newlines) appeared anywhere in that
   * run.
   */
  private LeadingTrivia collectLeadingTrivia() {
    List<Comment> leading = new ArrayList<>();
    boolean blankLineBefore = false;
    int run = 0;
    while (true) {
      TokenKind kind = peek().kind();
      if (kind == TokenKind.NEWLINE) {
        run++;
        if (run >= 2) {
          blankLineBefore = true;
        }
        advance();
        continue;
      }
      if (kind == TokenKind.COMMENT) {
        Token t = advance();
        leading.add(new Comment(t.commentText(), t.commentBlock()));
        run = 0;
        continue;
      }
      break;
    }
    return new LeadingTrivia(leading, blankLineBefore);
  }

  private SpannedKind parseItem() {
    int start = peek().pos();
    ItemKind kind = parseItemInner();
    Token previous = tokens.get(Math.max(0, i - 1));
    return new SpannedKind(new SourceSpan(start, previous.pos() + previous.text().length()), kind);
  }

  private ItemKind parseItemInner() {
    switch (peek().kind()) {
      case AT -> {
        advance();
        Token nameTok = expectName("a variable name");
        expect(TokenKind.EQ);
        return new ItemKind.VarDef(nameTok.text(), parseExpr());
      }
      case IF -> {
        return parseIf();
      }
      case FOR -> {
        return parseFor();
      }
      case WHILE -> {
        return parseWhile();
      }
      case LOCAL -> {
        advance();
        Token nameTok = expectName("a local name");
        expect(TokenKind.EQ);
        return new ItemKind.LocalStmt(nameTok.text(), parseExpr());
      }
      case RETURN -> {
        advance();
        TokenKind k = peek().kind();
        if (k == TokenKind.NEWLINE
            || k == TokenKind.EOF
            || k == TokenKind.END
            || k == TokenKind.RBRACE
            || k == TokenKind.COMMENT) {
          return new ItemKind.ReturnStmt(null);
        }
        return new ItemKind.ReturnStmt(parseExpr());
      }
      case FN -> {
        return parseFnDef();
      }
      case INCLUDE -> {
        advance();
        return new ItemKind.IncludeStmt(parsePrimary());
      }
      case SCRIPT -> {
        advance();
        Token bodyTok = expect(TokenKind.RAWSCRIPT);
        return new ItemKind.ScriptBlock(bodyTok.scriptRaw());
      }
      default -> {
        // fall through below
      }
    }

    Token nameTok = expectName("a key or node name");
    Token next = peek();

    if (next.kind() == TokenKind.EQ) {
      advance();
      return new ItemKind.LeafDecl(nameTok.text(), parseExpr());
    }
    if (next.kind() == TokenKind.LPAREN) {
      Expr call = parseCallArgs(new Expr.Ident(nameTok.text()));
      return new ItemKind.ExprStmt(call);
    }

    HeaderValue header = null;
    if (next.kind() != TokenKind.LBRACE
        && next.kind() != TokenKind.NEWLINE
        && next.kind() != TokenKind.EOF) {
      header = parseHeader();
    }
    expect(TokenKind.LBRACE);
    List<Item> body = parseBodyUntil(EnumSet.of(TokenKind.RBRACE));
    expect(TokenKind.RBRACE);
    return new ItemKind.NodeDecl(nameTok.text(), header, body);
  }

  private ItemKind parseIf() {
    expect(TokenKind.IF);
    Expr cond = parseExpr();
    expect(TokenKind.THEN);
    List<Item> thenBody =
        parseBodyUntil(EnumSet.of(TokenKind.ELSEIF, TokenKind.ELSE, TokenKind.END));
    List<IfBranch> elifs = new ArrayList<>();
    while (peek().kind() == TokenKind.ELSEIF) {
      advance();
      Expr c = parseExpr();
      expect(TokenKind.THEN);
      List<Item> body = parseBodyUntil(EnumSet.of(TokenKind.ELSEIF, TokenKind.ELSE, TokenKind.END));
      elifs.add(new IfBranch(c, body));
    }
    List<Item> elseBody = List.of();
    boolean hasElse = false;
    if (peek().kind() == TokenKind.ELSE) {
      advance();
      hasElse = true;
      elseBody = parseBodyUntil(EnumSet.of(TokenKind.END));
    }
    expect(TokenKind.END);
    return new ItemKind.IfStmt(cond, thenBody, elifs, elseBody, hasElse);
  }

  private ItemKind parseFor() {
    expect(TokenKind.FOR);
    Token varTok = expectName("a loop variable");
    expect(TokenKind.EQ);
    Expr start = parseExpr();
    expect(TokenKind.COMMA);
    Expr stop = parseExpr();
    Expr step = null;
    if (peek().kind() == TokenKind.COMMA) {
      advance();
      step = parseExpr();
    }
    expect(TokenKind.DO);
    List<Item> body = parseBodyUntil(EnumSet.of(TokenKind.END));
    expect(TokenKind.END);
    return new ItemKind.ForStmt(varTok.text(), start, stop, step, body);
  }

  private ItemKind parseWhile() {
    expect(TokenKind.WHILE);
    Expr cond = parseExpr();
    expect(TokenKind.DO);
    List<Item> body = parseBodyUntil(EnumSet.of(TokenKind.END));
    expect(TokenKind.END);
    return new ItemKind.WhileStmt(cond, body);
  }

  private ItemKind parseFnDef() {
    expect(TokenKind.FN);
    Token nameTok = expectName("a function name");
    expect(TokenKind.LPAREN);
    List<String> params = new ArrayList<>();
    if (peek().kind() != TokenKind.RPAREN) {
      params.add(expectName("a function parameter").text());
      while (peek().kind() == TokenKind.COMMA) {
        advance();
        params.add(expectName("a function parameter").text());
      }
    }
    expect(TokenKind.RPAREN);
    expect(TokenKind.LBRACE);
    List<Item> body = parseBodyUntil(EnumSet.of(TokenKind.RBRACE));
    expect(TokenKind.RBRACE);
    return new ItemKind.FnDef(nameTok.text(), params, body);
  }

  /** Assumes {@code (} is the next token (the callee has already been parsed). */
  private Expr parseCallArgs(Expr callee) {
    enter(expect(TokenKind.LPAREN));
    groupDepth++;
    List<Expr> args = new ArrayList<>();
    int argHeight = 0;
    if (peek().kind() != TokenKind.RPAREN) {
      args.add(parseExpr());
      argHeight = lastHeight;
      while (peek().kind() == TokenKind.COMMA) {
        advance();
        args.add(parseExpr());
        argHeight = Math.max(argHeight, lastHeight);
      }
    }
    groupDepth--;
    expect(TokenKind.RPAREN);
    leave();
    lastHeight = 1 + argHeight;
    return new Expr.Call(callee, args);
  }

  private HeaderValue parseHeader() {
    Token tok = peek();
    if (tok.kind() == TokenKind.STRING) {
      advance();
      return new HeaderValue(true, tok.stringValue());
    }
    advance();
    return new HeaderValue(false, tok.text());
  }

  private Expr parseExpr() {
    exprDepth++;
    try {
      return parseOr();
    } finally {
      exprDepth--;
    }
  }

  private Expr parseOr() {
    Expr left = parseAnd();
    int height = lastHeight;
    while (peek().kind() == TokenKind.OR) {
      Token opTok = advance();
      rejectDollarBare(left, opTok);
      Expr right = parseAnd();
      rejectDollarBare(right, opTok);
      left = new Expr.Binary(BinOp.OR, left, right);
      height = binaryHeight(height, lastHeight, opTok);
    }
    lastHeight = height;
    return left;
  }

  private Expr parseAnd() {
    Expr left = parseCmp();
    int height = lastHeight;
    while (peek().kind() == TokenKind.AND) {
      Token opTok = advance();
      rejectDollarBare(left, opTok);
      Expr right = parseCmp();
      rejectDollarBare(right, opTok);
      left = new Expr.Binary(BinOp.AND, left, right);
      height = binaryHeight(height, lastHeight, opTok);
    }
    lastHeight = height;
    return left;
  }

  private Expr parseCmp() {
    Expr left = parseAdd();
    int height = lastHeight;
    BinOp op = CMP_OPS.get(peek().kind());
    if (op != null) {
      Token opTok = advance();
      rejectDollarBare(left, opTok);
      Expr right = parseAdd();
      rejectDollarBare(right, opTok);
      left = new Expr.Binary(op, left, right);
      height = binaryHeight(height, lastHeight, opTok);
    }
    lastHeight = height;
    return left;
  }

  private Expr parseAdd() {
    Expr left = parseMul();
    int height = lastHeight;
    while (true) {
      BinOp op = ADD_OPS.get(peek().kind());
      if (op == null) {
        break;
      }
      Token opTok = advance();
      rejectDollarBare(left, opTok);
      Expr right = parseMul();
      rejectDollarBare(right, opTok);
      left = new Expr.Binary(op, left, right);
      height = binaryHeight(height, lastHeight, opTok);
    }
    lastHeight = height;
    return left;
  }

  private Expr parseMul() {
    Expr left = parseUnary();
    int height = lastHeight;
    while (true) {
      BinOp op = MUL_OPS.get(peek().kind());
      if (op == null) {
        break;
      }
      Token opTok = advance();
      rejectDollarBare(left, opTok);
      Expr right = parseUnary();
      rejectDollarBare(right, opTok);
      left = new Expr.Binary(op, left, right);
      height = binaryHeight(height, lastHeight, opTok);
    }
    lastHeight = height;
    return left;
  }

  private Expr parseUnary() {
    if (peek().kind() == TokenKind.MINUS || peek().kind() == TokenKind.NOT) {
      Token opTok = advance();
      enter(opTok);
      Expr operand = parseUnary();
      leave();
      lastHeight++;
      rejectDollarBare(operand, opTok);
      return new Expr.Unary(opTok.kind() == TokenKind.MINUS ? UnOp.NEG : UnOp.NOT, operand);
    }
    return parsePrimary();
  }

  /** {@code primary { call_suffix | member_suffix }} -- a postfix chain on top of one atom. */
  private Expr parsePrimary() {
    Expr expr = parseAtom();
    int height = lastHeight;
    while (true) {
      if (peek().kind() == TokenKind.DOT) {
        advance();
        Token fieldTok = expectName("a member name");
        expr = new Expr.Member(expr, fieldTok.text());
        continue;
      }
      if (peek().kind() == TokenKind.LPAREN) {
        expr = parseCallArgs(expr);
        height = Math.max(height, lastHeight);
        continue;
      }
      break;
    }
    lastHeight = height;
    return expr;
  }

  private Expr parseAtom() {
    Token tok = peek();
    lastHeight = 0; // atoms; the grouping cases below overwrite it
    return switch (tok.kind()) {
      case INT -> {
        advance();
        yield new Expr.IntLit(tok.intValue());
      }
      case FLOAT -> {
        advance();
        yield new Expr.FloatLit(tok.floatValue());
      }
      case BOOL -> {
        advance();
        yield new Expr.BoolLit(tok.boolValue());
      }
      case NIL -> {
        advance();
        yield new Expr.NilLit();
      }
      case COLOR -> {
        advance();
        yield new Expr.ColorLit(tok.colorHex());
      }
      case DURATION -> {
        advance();
        yield new Expr.DurationLit(tok.durationAmount(), tok.durationUnit());
      }
      case STRING -> {
        advance();
        yield new Expr.StrLitExpr(new StrLit.Quoted(tok.stringValue()));
      }
      case BARESTR -> {
        advance();
        yield new Expr.StrLitExpr(new StrLit.Bare(tok.bareParts()));
      }
      case IDENT -> {
        advance();
        yield new Expr.Ident(tok.text());
      }
      case LBRACKET -> parseList();
      case LPAREN -> {
        enter(advance());
        groupDepth++;
        Expr inner = parseExpr();
        groupDepth--;
        expect(TokenKind.RPAREN);
        leave();
        lastHeight++;
        yield inner;
      }
      case AT -> {
        String nextText = (i + 1 < tokens.size()) ? tokens.get(i + 1).text() : "";
        throw fail(
            "scorium::parse::at_in_expression",
            "`@"
                + nextText
                + "` only defines a variable on its own line; in an expression use the plain name",
            tok);
      }
      default ->
          throw fail(
              "scorium::parse::unexpected_token",
              "expected a value, found " + name(tok.kind()) + " at offset " + tok.pos(),
              tok);
    };
  }

  private Expr parseList() {
    enter(expect(TokenKind.LBRACKET));
    groupDepth++;
    List<Expr> items = new ArrayList<>();
    int itemHeight = 0;
    if (peek().kind() != TokenKind.RBRACKET) {
      items.add(parseExpr());
      itemHeight = lastHeight;
      while (peek().kind() == TokenKind.COMMA) {
        advance();
        items.add(parseExpr());
        itemHeight = Math.max(itemHeight, lastHeight);
      }
    }
    groupDepth--;
    expect(TokenKind.RBRACKET);
    leave();
    lastHeight = 1 + itemHeight;
    return new Expr.ListLit(items);
  }

  private static String name(TokenKind kind) {
    return kind.name().toLowerCase(java.util.Locale.ROOT);
  }
}
