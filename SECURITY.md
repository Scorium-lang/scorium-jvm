# Security Policy

## Reporting a vulnerability

If you believe you have found a security vulnerability in `scorium-jvm`,
**do not open a public issue**. Report it privately to me at @fi3w0 --
open a private GitHub Security Advisory on the repository, or reach me
directly on GitHub (https://github.com/Fi3w0).

Please include:

- A description of the issue and its impact.
- The smallest reproduction you can manage.
- The `scorium-jvm` version or commit you tested against.
- Any fix you have considered.

We will acknowledge receipt as soon as we can and aim to keep reporters
informed through to a fix.

## Scope

`scorium-jvm` has no `script { }` execution planned yet -- it embeds no
Lua VM, so there is no Lua sandbox surface to secure. The threat model is
the native language core's own resource limits and `include` path
containment:

- Loop iterations are bounded by a configurable limit.
- Function call depth is bounded by a configurable limit.
- Includes obey the host's include policy, including cycle detection and
  a default ban on `..` parent traversal and absolute paths, enforced on
  canonical, symlink-resolved paths -- unless the host has installed a
  custom `IncludeResolver`, which deliberately owns its own path-safety
  policy instead (cycle detection still applies).

In scope for this policy:

- Any way a `.scor` file can escape these bounds -- unbounded resource
  use, include path-traversal or containment bypass, cycle-detection
  bypass.
- Crashes reachable from parsing, evaluating, formatting, or validating
  untrusted input (a `.scor` file should never be able to crash this
  library with an uncaught exception a caller could not have anticipated).
- Bypass of the loop or call-depth budgets.

Out of scope:

- Issues that require the host application to have already registered a
  dangerous host function. The host owns what it exposes; that is the
  host's security decision, not Scorium's.
- Denial of service that requires running a `.scor` file the operator
  already trusts.

## Supported versions

Scorium is pre-1.0. Security fixes go onto the latest `main`. There are
no backport branches yet.

## Hardening guidance for hosts

- Start from the documented default sandbox options and tighten, not
  from open limits.
- Register host functions that are themselves side-effect-free or
  clearly safe; treat every registered function as a capability you are
  granting the config file.
- If you accept untrusted configuration, keep the default include policy
  (cycle detection on, parent traversal off) and consider disabling
  includes entirely.
- Evaluate untrusted input in a process you would be willing to crash.

---

**Legal notice.** This policy states initial project terms and
operational guidance. It has not been reviewed by a lawyer and is not a
warranty of any level of security.
