package com.soulreturns.features.profileviewer.gui.kit

/** Section-prefixed selections and queries persist until the viewer changes players. */
class ViewState {
    private val values = HashMap<String, String>()

    fun get(key: String): String? = values[key]
    fun text(key: String): String = values[key].orEmpty()
    fun flag(key: String): Boolean = values[key] == "1"

    fun set(key: String, value: String) {
        values[key] = value
    }

    fun toggle(key: String) {
        values[key] = if (flag(key)) "0" else "1"
    }

    fun clear() = values.clear()
}
