package com.soulreturns.soulkit.ui

/**
 * The clipboard SoulKit's text components copy to and paste from. SoulKit points it at Minecraft's (the system
 * clipboard) when the client starts; until then, and in tests, it is a plain in-memory value. Client thread.
 */
public object KitClipboard {
    /** Reads and writes the clipboard text. */
    public interface Access {
        /** The clipboard's text ("" when it holds none). */
        public fun read(): String

        /** Puts [text] on the clipboard. */
        public fun write(text: String)
    }

    private object Memory : Access {
        private var text = ""

        override fun read(): String = text

        override fun write(text: String) {
            this.text = text
        }
    }

    /** Where the clipboard lives; replace it to redirect copy and paste. */
    public var access: Access = Memory

    /** The clipboard's text. */
    public fun read(): String = access.read()

    /** Puts [text] on the clipboard. */
    public fun write(text: String): Unit = access.write(text)
}
