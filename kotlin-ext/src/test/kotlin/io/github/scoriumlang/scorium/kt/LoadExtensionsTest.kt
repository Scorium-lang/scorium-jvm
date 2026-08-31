package io.github.scoriumlang.scorium.kt

import io.github.scoriumlang.scorium.Entry
import io.github.scoriumlang.scorium.Value
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class LoadExtensionsTest {
    @Test
    fun parseScoriumThenEvaluateRoundTrips() {
        val entries = "port = 8080\n".parseScorium().evaluate()
        val leaf = entries.single() as Entry.LeafEntry
        assertEquals("port", leaf.key())
        assertEquals(Value.IntValue(8080), leaf.value())
    }

    @Test
    fun loadScoriumSourceKeepsDiagnosticName() {
        val loaded = "value = 1\n".loadScoriumSource(sourceName = "inline.scor")
        assertEquals("inline.scor", loaded.document().source().name())
    }

    @Test
    fun pathLoadScoriumReadsAndEvaluatesAFile(
        @TempDir dir: Path,
    ) {
        val file = dir.resolve("main.scor")
        Files.writeString(file, "answer = 42\n")

        val loaded = file.loadScorium()

        val leaf = loaded.entries().single() as Entry.LeafEntry
        assertEquals(Value.IntValue(42), leaf.value())
    }
}
