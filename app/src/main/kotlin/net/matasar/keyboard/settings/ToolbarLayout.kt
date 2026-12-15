package net.matasar.keyboard.settings

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** Every button that can sit on the keyboard's top toolbar. */
@Serializable
enum class ToolbarButtonId {
    SETTINGS,
    PASSWORDS,
    MACROS,
    VOICE,
    PASTE,
    HIDE,
    EMOJI,
    EMOTICONS,
}

/** Which end of the top toolbar a group of buttons belongs to. */
enum class ToolbarSide { LEFT, RIGHT }

/**
 * Which buttons sit on the left and right sides of the top toolbar, in order.
 *
 * Invariants enforced by [sanitized] and every edit helper:
 * - No button appears more than once across both sides.
 * - Neither side holds more than [MAX_PER_SIDE] buttons.
 * - [ToolbarButtonId.SETTINGS] is always present and cannot be removed.
 */
@Serializable
data class ToolbarLayout(
    @Serializable(with = ToolbarButtonListSerializer::class)
    val left: List<ToolbarButtonId> = DEFAULT_LEFT,
    @Serializable(with = ToolbarButtonListSerializer::class)
    val right: List<ToolbarButtonId> = DEFAULT_RIGHT,
) {
    operator fun contains(id: ToolbarButtonId): Boolean = id in left || id in right

    fun side(side: ToolbarSide): List<ToolbarButtonId> = when (side) {
        ToolbarSide.LEFT -> left
        ToolbarSide.RIGHT -> right
    }

    /** Buttons not currently placed on either side, in enum order. */
    fun available(): List<ToolbarButtonId> = ToolbarButtonId.entries.filterNot { it in this }

    /**
     * Brings any deserialized or hand-edited layout within the toolbar's rules: duplicates are
     * dropped (left wins over right), each side is capped at [MAX_PER_SIDE], and
     * [ToolbarButtonId.SETTINGS] is restored at the front of the left side if missing.
     */
    fun sanitized(): ToolbarLayout {
        val cleanLeft = left.distinct().take(MAX_PER_SIDE).toMutableList()
        val cleanRight = right.filterNot { it in cleanLeft }.distinct().take(MAX_PER_SIDE)
        if (ToolbarButtonId.SETTINGS !in cleanLeft && ToolbarButtonId.SETTINGS !in cleanRight) {
            if (cleanLeft.size >= MAX_PER_SIDE) cleanLeft.removeAt(cleanLeft.lastIndex)
            cleanLeft.add(0, ToolbarButtonId.SETTINGS)
        }
        return ToolbarLayout(cleanLeft, cleanRight)
    }

    fun canAdd(side: ToolbarSide, id: ToolbarButtonId): Boolean =
        id !in this && side(side).size < MAX_PER_SIDE

    fun add(side: ToolbarSide, id: ToolbarButtonId): ToolbarLayout {
        if (!canAdd(side, id)) return this
        return when (side) {
            ToolbarSide.LEFT -> copy(left = left + id)
            ToolbarSide.RIGHT -> copy(right = right + id)
        }
    }

    fun canRemove(id: ToolbarButtonId): Boolean =
        id != ToolbarButtonId.SETTINGS && id in this

    fun remove(id: ToolbarButtonId): ToolbarLayout {
        if (!canRemove(id)) return this
        return copy(left = left - id, right = right - id)
    }

    /** Moves the button at [index] on [side] by [delta] (-1 or +1) within that side. */
    fun move(side: ToolbarSide, index: Int, delta: Int): ToolbarLayout {
        val items = side(side)
        val target = index + delta
        if (index !in items.indices || target !in items.indices || index == target) return this
        val next = items.toMutableList()
        val item = next.removeAt(index)
        next.add(target, item)
        return when (side) {
            ToolbarSide.LEFT -> copy(left = next)
            ToolbarSide.RIGHT -> copy(right = next)
        }
    }

    fun canMoveToOtherSide(id: ToolbarButtonId): Boolean = when (id) {
        in left -> right.size < MAX_PER_SIDE
        in right -> left.size < MAX_PER_SIDE
        else -> false
    }

    /** Moves [id] from its current side to the end of the opposite side, if there is room. */
    fun moveToOtherSide(id: ToolbarButtonId): ToolbarLayout = when (id) {
        in left -> if (right.size < MAX_PER_SIDE) copy(left = left - id, right = right + id) else this
        in right -> if (left.size < MAX_PER_SIDE) copy(left = left + id, right = right - id) else this
        else -> this
    }

    companion object {
        const val MAX_PER_SIDE = 4
        val DEFAULT_LEFT = listOf(ToolbarButtonId.SETTINGS, ToolbarButtonId.PASSWORDS, ToolbarButtonId.MACROS)
        val DEFAULT_RIGHT = listOf(ToolbarButtonId.VOICE, ToolbarButtonId.PASTE, ToolbarButtonId.HIDE)
        val DEFAULT = ToolbarLayout(DEFAULT_LEFT, DEFAULT_RIGHT)

        /** Encodes one side for Preferences DataStore as comma-separated enum names. */
        fun encodeSide(items: List<ToolbarButtonId>): String = items.joinToString(",") { it.name }

        /** Decodes a DataStore string; unknown names are ignored for forward compatibility. */
        fun decodeSide(raw: String): List<ToolbarButtonId> {
            if (raw.isBlank()) return emptyList()
            return raw.split(",").mapNotNull { token ->
                runCatching { ToolbarButtonId.valueOf(token.trim()) }.getOrNull()
            }
        }
    }
}

/**
 * Which side of a collapsible phone toolbar folds behind a chevron: the side with more visible
 * buttons (left on a tie), or null when neither side has more than one visible button.
 */
fun foldSide(visibleLeft: List<ToolbarButtonId>, visibleRight: List<ToolbarButtonId>): ToolbarSide? = when {
    visibleLeft.size >= visibleRight.size -> ToolbarSide.LEFT.takeIf { visibleLeft.size > 1 }
    else -> ToolbarSide.RIGHT.takeIf { visibleRight.size > 1 }
}

/**
 * Serializes a side's button list as enum names, dropping unknown names on decode so a backup from
 * a newer version that adds a toolbar button still imports cleanly.
 */
internal object ToolbarButtonListSerializer : KSerializer<List<ToolbarButtonId>> {
    private val delegate = ListSerializer(String.serializer())
    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun serialize(encoder: Encoder, value: List<ToolbarButtonId>) {
        delegate.serialize(encoder, value.map { it.name })
    }

    override fun deserialize(decoder: Decoder): List<ToolbarButtonId> =
        delegate.deserialize(decoder).mapNotNull { name ->
            runCatching { ToolbarButtonId.valueOf(name) }.getOrNull()
        }
}
