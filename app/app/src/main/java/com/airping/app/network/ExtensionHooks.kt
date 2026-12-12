package com.airping.app.network

/**
 * What the app supplies to the location, group and meeting features. Every field has
 * a harmless default, so NetworkController works exactly as before without them.
 */
class ExtensionHooks(
    /** This phone's LocationFix text when another phone asks for its coordinates, or null. */
    val locationProvider: (() -> String?)? = null
)
