package io.github.scoriumlang.scorium.kt

import io.github.scoriumlang.scorium.Document
import io.github.scoriumlang.scorium.Entry
import io.github.scoriumlang.scorium.Eval
import io.github.scoriumlang.scorium.EvalOptions
import io.github.scoriumlang.scorium.Load
import io.github.scoriumlang.scorium.LoadedScorium
import io.github.scoriumlang.scorium.ParseOptions
import io.github.scoriumlang.scorium.Parser
import java.nio.file.Path

/** Parses this string as a Scorium document. */
fun String.parseScorium(sourceName: String? = null): Document = Parser.parse(this, ParseOptions(sourceName))

/** Evaluates this document, defaulting to [EvalOptions.DEFAULT] like the Java API does. */
fun Document.evaluate(options: EvalOptions = EvalOptions.DEFAULT): List<Entry> = Eval.evaluate(this, options)

/** Reads, parses, and evaluates the Scorium file at this path. See [Load.file]. */
fun Path.loadScorium(options: EvalOptions? = null): LoadedScorium = Load.file(toString(), options)

/** Parses and evaluates this string as in-memory Scorium source. See [Load.source]. */
fun String.loadScoriumSource(
    sourceName: String? = null,
    options: EvalOptions = EvalOptions.DEFAULT,
): LoadedScorium = Load.source(this, sourceName, options)
