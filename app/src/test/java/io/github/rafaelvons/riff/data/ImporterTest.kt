package io.github.rafaelvons.riff.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ImporterTest {
    @Test fun readsCsvExports() {
        val csv = "\uFEFF\"Track URI\",\"Track Name\",\"Album Name\",\"Artist Name(s)\",\"Track Duration (ms)\"\r\n" +
            "\"spotify:track:1\",\"Hello, \"\"World\"\"\",\"A\",\"One;Two\",\"201500\"\r\n" +
            "\"spotify:track:2\",\"Second\",\"B\",\"Three\",\"\"\r\n"
        assertEquals(
            listOf(Importer.Wanted("Hello, \"World\"", "One,Two", 201.5), Importer.Wanted("Second", "Three")),
            Importer.parseList(csv),
        )
    }

    @Test fun readsLongCsv() {
        val csv = "Track name,Artist name\n" + (1..1500).joinToString("\n") { "Song $it,Artist $it" }
        assertEquals(1500, Importer.parseList(csv).size)
    }

    @Test fun readsPlainLists() {
        assertEquals(
            listOf(Importer.Wanted("Title", "Artist"), Importer.Wanted("Hello, goodbye", "")),
            Importer.parseList("1. Artist - Title\n\n- Hello, goodbye\n"),
        )
    }
}
