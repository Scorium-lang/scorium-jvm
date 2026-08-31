package io.github.scoriumlang.scorium;

import java.util.HashMap;
import java.util.Map;

/**
 * Configures {@link Eval#evaluate}. A builder, the idiomatic Java shape for scorium-go's
 * nil-pointer-means-default struct / scorium-js's {@code Partial<T>} options -- {@code kotlin-ext}
 * may later add named-default-argument sugar on top without a second implementation.
 */
public final class EvalOptions {

  public static final EvalOptions DEFAULT = builder().build();

  /**
   * Directory relative {@code include "..."} paths resolve from. Defaults to the current working
   * directory.
   */
  private final String baseDir;

  private final IncludePolicy includePolicy;

  /**
   * Overrides filesystem-backed {@code include} resolution when set. See {@link IncludeResolver}.
   */
  private final IncludeResolver includeResolver;

  private final SandboxOptions sandbox;

  /**
   * Reachable via {@code f(args)} calls -- identifier-resolution step 4 is host *values*, not
   * functions; see {@link #hostValues}.
   */
  private final Map<String, HostFunction> hostFunctions;

  /**
   * Identifier resolution step 4 (scorium-spec §1): reachable as a plain identifier in expressions.
   */
  private final Map<String, Value> hostValues;

  private EvalOptions(Builder builder) {
    this.baseDir = builder.baseDir;
    this.includePolicy = builder.includePolicy;
    this.includeResolver = builder.includeResolver;
    this.sandbox = builder.sandbox;
    this.hostFunctions = Map.copyOf(builder.hostFunctions);
    this.hostValues = Map.copyOf(builder.hostValues);
  }

  public static Builder builder() {
    return new Builder();
  }

  /**
   * A builder pre-populated with this instance's values, e.g. to override just {@link #baseDir}.
   */
  public Builder toBuilder() {
    Builder b =
        builder()
            .baseDir(baseDir)
            .includePolicy(includePolicy)
            .includeResolver(includeResolver)
            .sandbox(sandbox);
    hostFunctions.forEach(b::hostFunction);
    hostValues.forEach(b::hostValue);
    return b;
  }

  public String baseDir() {
    return baseDir;
  }

  public IncludePolicy includePolicy() {
    return includePolicy;
  }

  public IncludeResolver includeResolver() {
    return includeResolver;
  }

  public SandboxOptions sandbox() {
    return sandbox;
  }

  public Map<String, HostFunction> hostFunctions() {
    return hostFunctions;
  }

  public Map<String, Value> hostValues() {
    return hostValues;
  }

  public static final class Builder {
    private String baseDir;
    private IncludePolicy includePolicy = IncludePolicy.DEFAULT;
    private IncludeResolver includeResolver;
    private SandboxOptions sandbox = SandboxOptions.DEFAULT;
    private final Map<String, HostFunction> hostFunctions = new HashMap<>();
    private final Map<String, Value> hostValues = new HashMap<>();

    private Builder() {}

    public Builder baseDir(String baseDir) {
      this.baseDir = baseDir;
      return this;
    }

    public Builder includePolicy(IncludePolicy includePolicy) {
      this.includePolicy = includePolicy;
      return this;
    }

    public Builder includeResolver(IncludeResolver includeResolver) {
      this.includeResolver = includeResolver;
      return this;
    }

    public Builder sandbox(SandboxOptions sandbox) {
      this.sandbox = sandbox;
      return this;
    }

    public Builder hostFunction(String name, HostFunction function) {
      this.hostFunctions.put(name, function);
      return this;
    }

    public Builder hostValue(String name, Value value) {
      this.hostValues.put(name, value);
      return this;
    }

    public EvalOptions build() {
      return new EvalOptions(this);
    }
  }
}
