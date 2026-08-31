# Changelog

All notable changes to Scorium are recorded here.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html)
once it reaches 1.0. Until then, the public API may change between minor
versions.

## [Unreleased]

### Added

- Initial `scorium-jvm` scaffold: a Gradle multi-module layout (`core`,
  `schema`, `cli`, `kotlin-ext`) targeting Java 21, with google-java-format
  and ktlint enforced via Spotless in CI (Linux/macOS/Windows), and
  `PACKAGE_VERSION`/`SCORIUM_LANGUAGE_VERSION` version constants
  distinguished from day one. No language core (lexer, parser, evaluator,
  formatter) yet -- see `docs/ROADMAP.md`.
