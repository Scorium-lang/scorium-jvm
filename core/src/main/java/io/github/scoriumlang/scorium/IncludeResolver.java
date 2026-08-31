package io.github.scoriumlang.scorium;

/**
 * A host-supplied alternative to filesystem-backed {@code include "..."} resolution, for content
 * that isn't (only) on local disk -- content addressed by URL, stored in a database, or held as
 * unsaved editor buffers. Overrides {@link IncludePolicy}'s containment/traversal checks entirely:
 * a custom resolver owns its own path-safety policy. Methods are free to throw any {@link
 * RuntimeException} to signal failure -- {@link #resolve} throwing raises {@code
 * scorium::eval::include_path_denied}, {@link #load} throwing raises {@code
 * scorium::eval::include_io} -- so a host implementor never needs to depend on this package's own
 * exception hierarchy just to write a resolver.
 *
 * <p>When {@link EvalOptions#includeResolver()} is unset (the default), {@code include} resolves
 * against the local filesystem exactly as it always has, honoring {@link IncludePolicy}.
 */
public interface IncludeResolver {

  /** Resolves {@code path} (as written in {@code include "path"}) against {@code base}. */
  ResolvedInclude resolve(String base, String path);

  /** Loads the content behind a {@code key} previously returned by {@link #resolve}. */
  String load(String key);
}
