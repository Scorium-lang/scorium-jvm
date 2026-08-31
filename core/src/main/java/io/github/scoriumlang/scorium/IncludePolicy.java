package io.github.scoriumlang.scorium;

/**
 * Whether, and how strictly, {@code include "..."} is allowed. Matches
 * scorium-rs/scorium-js/scorium-go's {@code IncludePolicy} defaults: enabled, parent traversal
 * denied.
 *
 * @param allowParentTraversal if {@code false} (the default), include paths with a {@code ..}
 *     component are rejected rather than allowed to walk above the including file's directory.
 *     Absolute paths and symlink escapes are rejected too.
 */
public record IncludePolicy(boolean enabled, boolean allowParentTraversal) {

  public static final IncludePolicy DEFAULT = new IncludePolicy(true, false);
}
