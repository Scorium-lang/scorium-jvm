package io.github.scoriumlang.scorium;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Convenience entry points combining {@link Parser#parse} and {@link Eval#evaluate}. */
public final class Load {

  private Load() {}

  /**
   * Reads, parses, and evaluates a Scorium file. Relative {@code include}s resolve from the file's
   * directory unless {@code options} already sets {@link EvalOptions#baseDir}.
   */
  public static LoadedScorium file(String path, EvalOptions options) throws IOException {
    EvalOptions opts = options == null ? EvalOptions.DEFAULT : options;
    String content = Files.readString(Path.of(path));
    if (opts.baseDir() == null) {
      Path parent = Path.of(path).toAbsolutePath().getParent();
      opts = opts.toBuilder().baseDir(parent != null ? parent.toString() : ".").build();
    }
    return source(content, path, opts);
  }

  /** Parses and evaluates in-memory source while retaining a useful diagnostic name. */
  public static LoadedScorium source(String content, String sourceName, EvalOptions options) {
    String name = sourceName == null || sourceName.isBlank() ? "<inline>" : sourceName;
    Document document = Parser.parse(content, new ParseOptions(name));
    return new LoadedScorium(document, Eval.evaluate(document, options));
  }
}
