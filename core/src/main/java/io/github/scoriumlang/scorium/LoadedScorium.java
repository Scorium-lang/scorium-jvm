package io.github.scoriumlang.scorium;

import java.util.List;

/** The parsed document and its evaluated entry tree, as returned by {@link Load}. */
public record LoadedScorium(Document document, List<Entry> entries) {}
