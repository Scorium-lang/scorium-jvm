package io.github.scoriumlang.scorium;

/**
 * The result of resolving one {@code include "path"} against a base: a canonical {@code key}
 * identifying the target (used for cycle detection and as the include entry's resolved path) and
 * the {@code base} that nested includes found inside it should resolve against next. For the
 * built-in filesystem resolution these are the resolved file's path and its containing directory,
 * respectively -- a custom resolver is free to give both any meaning suited to its own address
 * space.
 */
public record ResolvedInclude(String key, String base) {}
