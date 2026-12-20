package app.wiis.launcher.launch

import android.content.res.AssetManager
import app.wiis.designsystem.launch.GlbMesh
import app.wiis.designsystem.launch.LaunchFamily
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/**
 * The launch meshes and shaders, read from the design system's `assets/launch/` once for the process. The same files the workbench embeds,
 * so the app draws what the workbench shows. Reading any of them can throw; the renderer then marks itself unavailable.
 */
class LaunchAssets(private val assets: AssetManager) : LaunchMeshes {
    val shaders: Map<String, String> by lazy {
        SHADER_FILES.associateWith { name -> assets.open("launch/$name").bufferedReader().use { it.readText() } }
    }

    /** One mesh per family. */
    val meshes: Map<LaunchFamily, GlbMesh> by lazy { LaunchFamily.entries.associateWith { read(it.meshAsset) } }

    /** One slot plate per slot name (handheld shares one). */
    val slots: Map<String, GlbMesh> by lazy { LaunchFamily.slots.associateWith { read("launch/slot_$it.glb") } }

    private val sizes = HashMap<LaunchFamily, FloatArray>()

    private fun read(path: String): GlbMesh = GlbMesh.parse(assets.open(path).use { it.readBytes() })

    override fun size(family: LaunchFamily): FloatArray = synchronized(sizes) {
        sizes.getOrPut(family) {
            val a = meshes.getValue(family).extras?.get("size")?.jsonArray
            FloatArray(3) { i -> a?.getOrNull(i)?.jsonPrimitive?.doubleOrNull?.toFloat()?.takeIf { it > 0f } ?: 1f }
        }
    }

    override fun labelAspect(family: LaunchFamily): Double = meshes.getValue(family).labelAspect

    companion object {
        val SHADER_FILES = listOf("lit.vert", "lit.frag", "card.frag", "fx.vert", "fx.frag")
    }
}
