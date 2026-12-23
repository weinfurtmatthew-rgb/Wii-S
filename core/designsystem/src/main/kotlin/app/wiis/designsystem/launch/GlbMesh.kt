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
import kotlinx.serialization.json.longOrNull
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

        /** The most vertices or indices one mesh may hold; far more than any launch shape, far fewer than memory. */
        private const val MAX_ELEMENTS = 1_000_000L

        /**
         * Reads a mesh. Every length, count, offset and index is checked before anything is allocated;
         * a file that does not hold together throws an [IllegalArgumentException] and nothing else.
         */
        fun parse(bytes: ByteArray): GlbMesh = try {
            parseChecked(bytes)
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (e: Exception) {
            throw IllegalArgumentException("Not a usable mesh: ${e.message?.take(80)}", e)
        }

        private fun parseChecked(bytes: ByteArray): GlbMesh {
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            require(bytes.size >= 20 && b.getInt(0) == 0x46546C67 && b.getInt(4) == 2) { "Not a glTF 2 binary" }
            require(b.getInt(8) == bytes.size) { "Wrong length" }
            var offset = 12L
            var json: JsonObject? = null
            var bin: ByteBuffer? = null
            while (offset + 8 <= bytes.size) {
                val at = offset.toInt()
                val length = b.getInt(at).toLong() and 0xFFFFFFFFL
                val type = b.getInt(at + 4)
                val start = offset + 8
                require(start + length <= bytes.size) { "Bad chunk" }
                when (type) {
                    0x4E4F534A -> {
                        val text = String(bytes, start.toInt(), length.toInt(), Charsets.UTF_8)
                        requireShallow(text)
                        json = Json.parseToJsonElement(text).jsonObject
                    }
                    0x004E4942 -> bin = ByteBuffer.wrap(bytes, start.toInt(), length.toInt()).slice().order(ByteOrder.LITTLE_ENDIAN)
                }
                offset = start + length
            }
            val root = requireNotNull(json) { "No JSON chunk" }
            val data = requireNotNull(bin) { "No BIN chunk" }
            val binSize = data.capacity().toLong()
            val accessors = root.getValue("accessors").jsonArray
            val views = root.getValue("bufferViews").jsonArray
            val materials = root["materials"]?.jsonArray
            val mesh = root.getValue("meshes").jsonArray[0].jsonObject

            fun long(o: JsonObject, key: String, default: Long?): Long {
                val v = o[key] ?: return requireNotNull(default) { "Missing $key" }
                return requireNotNull(v.jsonPrimitive.longOrNull) { "$key is not a whole number" }
            }

            /** The byte offset of an accessor's first element, after checking it and all its [count] elements of [elementBytes] lie inside the view and the BIN chunk. */
            fun place(accessor: Int, elementBytes: Int, wantType: String?): Pair<Long, Int> {
                require(accessor in 0 until accessors.size) { "No such accessor" }
                val a = accessors[accessor].jsonObject
                val count = long(a, "count", null)
                require(count in 0..MAX_ELEMENTS) { "Bad count" }
                if (wantType != null) require(a["type"]?.jsonPrimitive?.contentOrNull == wantType) { "Wrong accessor type" }
                val viewIndex = long(a, "bufferView", null)
                require(viewIndex in 0 until views.size) { "No such view" }
                val view = views[viewIndex.toInt()].jsonObject
                val viewStart = long(view, "byteOffset", 0)
                val viewLength = long(view, "byteLength", null)
                require(viewStart >= 0 && viewLength >= 0 && viewStart + viewLength <= binSize) { "View outside the data" }
                val stride = long(view, "byteStride", 0)
                require(stride == 0L || stride == elementBytes.toLong()) { "Strided data is not supported" }
                val within = long(a, "byteOffset", 0)
                require(within >= 0 && within + count * elementBytes <= viewLength) { "Accessor outside its view" }
                return (viewStart + within) to count.toInt()
            }

            fun floats(accessor: Int, components: Int): FloatArray {
                val a = accessors[accessor].jsonObject
                require(long(a, "componentType", null) == 5126L) { "Floats only" }
                val (base, count) = place(accessor, components * 4, if (components == 3) "VEC3" else "VEC2")
                val out = FloatArray(count * components)
                for (n in out.indices) out[n] = data.getFloat((base + n * 4L).toInt()).also { require(it.isFinite()) { "Vertex data is not a number" } }
                return out
            }
            fun ints(accessor: Int, vertexCount: Int): IntArray {
                require(accessor in 0 until accessors.size) { "No such accessor" }
                val type = long(accessors[accessor].jsonObject, "componentType", null)
                val size = when (type) { 5123L -> 2; 5125L -> 4; else -> throw IllegalArgumentException("Indices must be 16 or 32 bit") }
                val (base, count) = place(accessor, size, "SCALAR")
                require(count % 3 == 0) { "Not whole triangles" }
                val out = if (size == 2) IntArray(count) { data.getShort((base + it * 2L).toInt()).toInt() and 0xFFFF }
                else IntArray(count) { data.getInt((base + it * 4L).toInt()) }
                for (x in out) require(x in 0 until vertexCount) { "Index outside the vertices" }
                return out
            }

            val prims = mesh.getValue("primitives").jsonArray.map { element ->
                val p = element.jsonObject
                val attrs = p.getValue("attributes").jsonObject
                val materialIndex = p["material"]?.jsonPrimitive?.intOrNull
                val name = materialIndex?.let { materials?.getOrNull(it)?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull } ?: "plastic"
                val positions = floats(attrs.getValue("POSITION").jsonPrimitive.int(), 3)
                val vertexCount = positions.size / 3
                val normals = floats(attrs.getValue("NORMAL").jsonPrimitive.int(), 3)
                val uvs = floats(attrs.getValue("TEXCOORD_0").jsonPrimitive.int(), 2)
                require(normals.size / 3 == vertexCount && uvs.size / 2 == vertexCount) { "Attributes disagree on the vertex count" }
                GlbPrimitive(name, positions, normals, uvs, ints(p.getValue("indices").jsonPrimitive.int(), vertexCount))
            }
            require(prims.isNotEmpty()) { "No primitives" }
            val extras = mesh["extras"] as? JsonObject
            val aspect = extras?.get("labelAspect")?.jsonPrimitive?.doubleOrNull ?: 1.0
            require(aspect.isFinite() && aspect in 1e-3..1e3) { "labelAspect out of range" }
            return GlbMesh(prims, aspect, extras)
        }

        /** A glTF header nests a handful of levels; a file deeper than this would overflow the parser's stack. */
        private const val MAX_JSON_DEPTH = 64

        private fun requireShallow(text: String) {
            var depth = 0; var inString = false; var escaped = false
            for (c in text) {
                if (inString) { if (escaped) escaped = false else if (c == '\\') escaped = true else if (c == '"') inString = false; continue }
                when (c) {
                    '"' -> inString = true
                    '[', '{' -> require(++depth <= MAX_JSON_DEPTH) { "JSON nested too deep" }
                    ']', '}' -> depth--
                }
            }
        }

        private fun JsonPrimitive.int(): Int = intOrNull ?: error("Expected an integer")
    }
}
