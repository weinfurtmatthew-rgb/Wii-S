package app.wiis.designsystem.launch

import app.wiis.designsystem.LaunchTokens

/**
 * The shapes a game can fly in, one per mesh in `assets/launch/`: six families, the handheld cart
 * in a tall and a wide form. All are original designs with no text, logos or maker marks.
 * [slot] names the slot plate drawn on the bottom screen (handheld shares one).
 */
enum class LaunchFamily(val key: String, val slot: String, val isDisc: Boolean = false) {
    Card("card", "card"),
    HandheldTall("handheld_tall", "handheld"),
    HandheldWide("handheld_wide", "handheld"),
    Cart("cart", "cart"),
    Disc("disc", "disc", isDisc = true),
    Umd("umd", "umd"),
    Generic("generic", "generic"),
    ;

    /** The mesh file under `assets/launch/`. */
    val meshAsset: String get() = "launch/$key.glb"
    val slotAsset: String get() = "launch/slot_$slot.glb"

    /** Rest width, height and thickness in dp (the theme's, or this shape's default). */
    fun size(tokens: LaunchTokens): List<Float> =
        tokens.sizes[key]?.takeIf { it.size >= 3 && it.all { v -> v.isFinite() && v > 0f } } ?: DEFAULT_SIZES.getValue(key)

    companion object {
        private val DEFAULT_SIZES = app.wiis.designsystem.DEFAULT_LAUNCH_SIZES

        val slots: List<String> = entries.map { it.slot }.distinct()

        fun fromKey(key: String?): LaunchFamily = entries.firstOrNull { it.key == key } ?: Generic

        /** The shape for a system id: the theme's map, then the default map; unknown ids are generic. */
        fun forSystem(systemId: String, tokens: LaunchTokens): LaunchFamily =
            fromKey(tokens.systems[systemId] ?: app.wiis.designsystem.DEFAULT_LAUNCH_SYSTEMS[systemId])
    }
}
