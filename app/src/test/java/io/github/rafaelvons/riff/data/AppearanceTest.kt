package io.github.rafaelvons.riff.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** Looks that were saved by older versions. */
class AppearanceTest {
    private val now = Appearance()

    @Test fun whoeverNeverChangedAnythingGetsTheNewLook() {
        assertEquals(now, Appearance.readOwn("""{"highlight":false,"displayFont":"sans","amoled":true}"""))
    }

    @Test fun whatWasChangedStays() {
        assertEquals(
            now.copy(accentSource = "cover", mode = "light", corners = 1.5f, bgImage = "/a.jpg"),
            Appearance.readOwn("""{"highlight":false,"displayFont":"sans","amoled":true,"accentSource":"cover","mode":"light","corners":1.5,"bgImage":"/a.jpg"}"""),
        )
    }

    /** Someone who changed one of those three had a look of their own, which stays as it was. */
    @Test fun ownLooksStayAsTheyWere() {
        val look = Appearance.readOwn("""{"highlight":true,"displayFont":"sans","amoled":true,"hue":20}""")
        assertEquals(now.copy(accentSource = "cover", hue = 20f, intensity = 0.5f, glow = 0.6f, highlight = true, amoled = true), look)
    }

    @Test fun newLooksAreReadAsTheyWereWritten() {
        val look = now.copy(highlight = false, amoled = true, refraction = 0.1f, frost = 3f, glow = 0.4f)
        assertEquals(look, Appearance.readOwn(CloudClient.json.encodeToString(Appearance.serializer(), look)))
    }

    @Test fun valuesOutOfRangeAreHeldBack() {
        assertEquals(20f, Appearance.readOwn("""{"refraction":9,"frost":99}""").frost)
        assertEquals(1f, Appearance.readOwn("""{"refraction":9,"frost":99}""").refraction)
    }
}
