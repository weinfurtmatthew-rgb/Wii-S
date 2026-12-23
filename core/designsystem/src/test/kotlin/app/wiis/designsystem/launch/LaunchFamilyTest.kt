package app.wiis.designsystem.launch

import app.wiis.designsystem.LaunchTokens
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LaunchFamilyTest {
    private val tokens = LaunchTokens()

    @Test fun `every system in the emulator registry has a shape`() {
        val root = Json.parseToJsonElement(File("../../emulator/src/main/assets/emulators.json").readText()).jsonObject
        val ids = root.getValue("systems").jsonArray.map { it.jsonObject.getValue("id").jsonPrimitive.content }
        assertTrue(ids.size >= 18)
        for (id in ids) {
            assertTrue("$id is in the map", tokens.systems.containsKey(id))
            assertTrue("$id has a known shape", tokens.systems.getValue(id) in LaunchFamily.entries.map { it.key })
        }
    }

    @Test fun `the plan's families`() {
        fun f(id: String) = LaunchFamily.forSystem(id, tokens)
        assertEquals(LaunchFamily.Card, f("nds")); assertEquals(LaunchFamily.Card, f("n3ds"))
        assertEquals(LaunchFamily.HandheldTall, f("gb")); assertEquals(LaunchFamily.HandheldTall, f("gbc")); assertEquals(LaunchFamily.HandheldWide, f("gba"))
        for (id in listOf("nes", "snes", "n64", "genesis")) assertEquals(LaunchFamily.Cart, f(id))
        for (id in listOf("psx", "ps2", "gc", "wii", "wiiu", "xbox360")) assertEquals(LaunchFamily.Disc, f(id))
        assertEquals(LaunchFamily.Umd, f("psp"))
        assertEquals(LaunchFamily.Generic, f("switch")); assertEquals(LaunchFamily.Generic, f("steam"))
    }

    @Test fun `unknown ids and empty maps are generic`() {
        assertEquals(LaunchFamily.Generic, LaunchFamily.forSystem("dreamcast", tokens))
        assertEquals(LaunchFamily.Generic, LaunchFamily.forSystem("", tokens))
        assertEquals(LaunchFamily.Generic, LaunchFamily.fromKey("nonsense"))
        assertEquals(LaunchFamily.Cart, LaunchFamily.forSystem("nes", tokens.copy(systems = emptyMap())))
        assertEquals(LaunchFamily.Disc, LaunchFamily.forSystem("nes", tokens.copy(systems = mapOf("nes" to "disc"))))
    }

    @Test fun `a bad size falls back to the default`() {
        assertEquals(listOf(132f, 112f, 22f), LaunchFamily.Cart.size(tokens))
        assertEquals(listOf(132f, 112f, 22f), LaunchFamily.Cart.size(tokens.copy(sizes = mapOf("cart" to listOf(0f, 1f)))))
        assertEquals(listOf(10f, 20f, 3f), LaunchFamily.Cart.size(tokens.copy(sizes = mapOf("cart" to listOf(10f, 20f, 3f)))))
    }

    @Test fun `shapes and slots map to mesh files`() {
        assertEquals("launch/cart.glb", LaunchFamily.Cart.meshAsset)
        assertEquals("launch/slot_handheld.glb", LaunchFamily.HandheldWide.slotAsset)
        assertEquals(6, LaunchFamily.slots.size)
    }
}
