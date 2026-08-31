package io.github.scoriumlang.scorium;

/**
 * The shared diagnostic type raised at every stage (lex/parse/eval). {@link #code()} is the stable,
 * matchable contract (scorium-spec §5); the message is informative only and may change between
 * releases.
 *
 * <p>Unlike scorium-js (which extracts the code from a {@code "scorium::stage::name: message"}
 * convention via regex -- a workaround for its message-string constructor convention), the code is
 * set directly at each raise site here, the way scorium-go does with {@code newBareError}.
 *
 * <p>This is an unchecked exception: checked exceptions interact badly with lambdas/streams (host
 * functions, schema custom-type validators), and Kotlin has no checked-exception concept at all, so
 * a checked design would force ugly wrapping at the {@code kotlin-ext} boundary.
 */
public class ScoriumException extends RuntimeException {

  private final String code;
  private String sourceName;
  private String sourceText;
  private SourceSpan span;
  private SourceLocation location;
  private SourceLocation endLocation;

  public ScoriumException(String code, String message) {
    super(message);
    this.code = code;
  }

  public ScoriumException(String code, String message, SourceFile source, SourceSpan span) {
    super(message);
    this.code = code;
    attachContext(source, span);
  }

  public final String code() {
    return code;
  }

  public final String sourceName() {
    return sourceName;
  }

  public final String sourceText() {
    return sourceText;
  }

  public final SourceSpan span() {
    return span;
  }

  public final SourceLocation location() {
    return location;
  }

  public final SourceLocation endLocation() {
    return endLocation;
  }

  /**
   * Adds source context at the layer that knows it, without overwriting a more precise inner
   * diagnostic already set -- mirrors scorium-go's {@code AttachSpan}/scorium-js's {@code
   * attachContext}: an error raised deeper with its own explicit context is never clobbered by an
   * outer wrapper's item span.
   */
  public final ScoriumException attachContext(SourceFile source, SourceSpan newSpan) {
    if (this.span != null || newSpan == null) {
      return this;
    }
    if (source == null) {
      this.span = newSpan;
      return this;
    }
    int textLen = source.text().length();
    int start = clamp(newSpan.start(), 0, textLen);
    int end = clamp(newSpan.end(), start, textLen);
    this.sourceName = source.name();
    this.sourceText = source.text();
    this.span = new SourceSpan(start, end);
    this.location = Sources.locationAt(source.text(), start);
    this.endLocation = Sources.locationAt(source.text(), end);
    return this;
  }

  /**
   * A ready-to-print {@code path:line:column} diagnostic with a source excerpt and an underline.
   */
  public final String format() {
    if (sourceText == null || span == null || location == null) {
      return getMessage();
    }
    String[] lines = sourceText.replace("\r\n", "\n").split("\n", -1);
    int lineIndex = location.line() - 1;
    String lineText = (lineIndex >= 0 && lineIndex < lines.length) ? lines[lineIndex] : "";
    int width = Math.max(1, span.end() - span.start());
    int maxWidth = Math.max(1, lineText.length() - location.column() + 1);
    width = Math.min(width, maxWidth);
    int pad = Math.max(0, location.column() - 1);
    String marker = " ".repeat(pad) + "^".repeat(width);
    String name = (sourceName == null || sourceName.isEmpty()) ? "<input>" : sourceName;
    return "%s:%d:%d\n%s\n%s\n%s"
        .formatted(name, location.line(), location.column(), getMessage(), lineText, marker);
  }

  private static int clamp(int value, int min, int max) {
    return Math.max(min, Math.min(value, max));
  }
}
