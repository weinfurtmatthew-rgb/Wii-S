package app.wiis.designsystem.launch

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** One drawable part of a mesh: its material name (plastic, label, metal, ...) and triangles. */
class GlbPrimitive(
    val material: String,
    val positions: FloatArray,
    val normals: FloatArray,
    val uvs: FloatArray,
    val indices: IntArray,
) {
    val vertexCount: Int get() = positions.size / 3
    val triangleCount: Int get() = indices.size / 3
}

/**
 * A minimal binary glTF 2.0 reader for the launch meshes: one mesh, triangles with positions,
 * normals, texture coordinates and 16- or 32-bit indices, each primitive named by its material.
 * Units are dp, with the model centred on the origin, x right, y down, z toward the viewer.
 */
class GlbMesh(val primitives: List<GlbPrimitive>, val labelAspect: Double, val extras: JsonObject?) {
    val triangleCount: Int get() = primitives.sumOf { it.triangleCount }
    fun primitive(material: String): GlbPrimitive? = primitives.firstOrNull { it.material == material }

    /**
     * One vertex buffer for the whole mesh: position (3), normal (3), uv (2) and material index (1)
     * per vertex, with indices rebased. One draw call then draws it all.
     */
    fun interleaved(): Pair<FloatArray, IntArray> {
        val vertices = primitives.sumOf { it.vertexCount }
        val data = FloatArray(vertices * FLOATS_PER_VERTEX)
        val index = IntArray(primitives.sumOf { it.indices.size })
        var v = 0; var i = 0
        for (p in primitives) {
            val material = MATERIALS.indexOf(p.material).coerceAtLeast(0).toFloat()
            for (n in 0 until p.vertexCount) {
                val o = (v + n) * FLOATS_PER_VERTEX
                for (c in 0 until 3) { data[o + c] = p.positions[n * 3 + c]; data[o + 3 + c] = p.normals[n * 3 + c] }
                data[o + 6] = p.uvs[n * 2]; data[o + 7] = p.uvs[n * 2 + 1]; data[o + 8] = material
            }
            for (x in p.indices) index[i++] = x + v
            v += p.vertexCount
        }
        return data to index
    }

    companion object {
        const val FLOATS_PER_VERTEX = 9

        /** The material names a primitive may carry, in the order the shader indexes them. */
        val MATERIALS = listOf("plastic", "label", "metal", "glass", "dark", "led", "rim", "hub", "grip", "bezel")

        fun parse(bytes: ByteArray): GlbMesh {
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            require(bytes.size >= 20 && b.getInt(0) == 0x46546C67 && b.getInt(4) == 2) { "Not a glTF 2 binary" }
            require(b.getInt(8) == bytes.size) { "Wrong length" }
            var offset = 12
            var json: JsonObject? = null
            var bin: ByteBuffer? = null
            while (offset + 8 <= bytes.size) {
                val length = b.getInt(offset)
                val type = b.getInt(offset + 4)
                val start = offset + 8
                require(length >= 0 && start + length <= bytes.size) { "Bad chunk" }
                when (type) {
                    0x4E4F534A -> json = Json.parseToJsonElement(String(bytes, start, length, Charsets.UTF_8)).jsonObject
                    0x004E4942 -> bin = ByteBuffer.wrap(bytes, start, length).slice().order(ByteOrder.LITTLE_ENDIAN)
                }
                offset = start + length
            }
            val root = requireNotNull(json) { "No JSON chunk" }
            val data = requireNotNull(bin) { "No BIN chunk" }
            val accessors = root.getValue("accessors").jsonArray
            val views = root.getValue("bufferViews").jsonArray
            val materials = root["materials"]?.jsonArray
            val mesh = root.getValue("meshes").jsonArray[0].jsonObject

            fun floats(accessor: Int, components: Int): FloatArray {
                val a = accessors[accessor].jsonObject
                require(a.getValue("componentType").jsonPrimitive.int() == 5126) { "Floats only" }
                val count = a.getValue("count").jsonPrimitive.int()
                val view = views[a.getValue("bufferView").jsonPrimitive.int()].jsonObject
                val base = (view["byteOffset"]?.jsonPrimitive?.intOrNull ?: 0) + (a["byteOffset"]?.jsonPrimitive?.intOrNull ?: 0)
                val out = FloatArray(count * components)
                for (n in out.indices) out[n] = data.getFloat(base + n * 4)
                return out
            }
            fun ints(accessor: Int): IntArray {
                val a = accessors[accessor].jsonObject
                val type = a.getValue("componentType").jsonPrimitive.int()
                val count = a.getValue("count").jsonPrimitive.int()
                val view = views[a.getValue("bufferView").jsonPrimitive.int()].jsonObject
                val base = (view["byteOffset"]?.jsonPrimitive?.intOrNull ?: 0) + (a["byteOffset"]?.jsonPrimitive?.intOrNull ?: 0)
                return when (type) {
                    5123 -> IntArray(count) { data.getShort(base + it * 2).toInt() and 0xFFFF }
                    5125 -> IntArray(count) { data.getInt(base + it * 4) }
                    else -> error("Indices must be 16 or 32 bit")
                }
            }

            val prims = mesh.getValue("primitives").jsonArray.map { element ->
                val p = element.jsonObject
                val attrs = p.getValue("attributes").jsonObject
                val materialIndex = p["material"]?.jsonPrimitive?.intOrNull
                val name = materialIndex?.let { materials?.get(it)?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull } ?: "plastic"
                GlbPrimitive(
                    name,
                    floats(attrs.getValue("POSITION").jsonPrimitive.int(), 3),
                    floats(attrs.getValue("NORMAL").jsonPrimitive.int(), 3),
                    floats(attrs.getValue("TEXCOORD_0").jsonPrimitive.int(), 2),
                    ints(p.getValue("indices").jsonPrimitive.int()),
                )
            }
            val extras = mesh["extras"] as? JsonObject
            val aspect = extras?.get("labelAspect")?.jsonPrimitive?.doubleOrNull ?: 1.0
            return GlbMesh(prims, aspect, extras)
        }

        private fun JsonPrimitive.int(): Int = intOrNull ?: error("Expected an integer")
    }
}
