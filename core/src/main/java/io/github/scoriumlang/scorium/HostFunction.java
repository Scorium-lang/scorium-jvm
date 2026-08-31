package io.github.scoriumlang.scorium;

import java.util.List;

/**
 * A host function reachable from expressions ({@code f(a, b)}) exactly like a Scorium {@code fn} --
 * "one registry, multiple surfaces" (scorium-spec §6). A user-defined {@code fn} of the same name
 * takes priority (matches scorium-go/scorium-js: they check their own functions map before falling
 * back to the host registry). Throwing inside one is wrapped as {@code scorium::eval::type_error}.
 */
@FunctionalInterface
public interface HostFunction {
  Value call(List<Value> args);
}
