package net.matasar.keyboard.settings

import kotlinx.serialization.Serializable

/**
 * Which boards show the keyboard's own globe key when two or more languages are on: both boards
 * (default), the phone board only (leaving the 60% board's slot for Meta), or neither (relying on
 * the system's keyboard switcher).
 */
@Serializable
enum class GlobeKey {
    BOTH,
    PHONE_ONLY,
    OFF,
    ;

    val onPhone: Boolean get() = this != OFF
    val onWide: Boolean get() = this == BOTH
}
