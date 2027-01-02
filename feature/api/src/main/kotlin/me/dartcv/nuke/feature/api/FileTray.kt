package me.dartcv.nuke.feature.api

/**
 * Files that the user has put aside for a chat, in packs. The page draws them at the lower edge and works with them until the user closes it
 * (docs/10 section 12). All of it is called on worker threads and may wait for the disk; an IOException says that the user cannot have it.
 *
 * Files and packs are known by ids. The pack [FIRST] is always there and has no name of its own.
 */
interface FileTray {
    enum class Kind { STICKERS, VOICES }

    /** The newest file first. */
    class Pack(val id: String, val files: List<Item>)
    class Item(val id: String, val name: String)

    val kind: Kind

    /** The pack that the user looked at last. */
    var shown: String

    /** [FIRST] is the first. */
    fun packs(): List<Pack>

    /** The feature's switches that the tray has too, by the keys of their options. */
    fun switches(): Map<String, Boolean>
    fun switch(key: String, on: Boolean)

    /** Data URLs by the ids of the files, as far as there are any. */
    fun pictures(files: List<String>): Map<String, String>

    /** How long the files are in ms, as far as that is known. */
    fun lengths(files: List<String>): Map<String, Int>

    /** The chat gets it; what goes wrong then, the user hears from the feature. */
    fun send(file: String)

    /** Plays it here alone, in the place of what played before. Gives its length in ms. */
    fun play(file: String): Int
    fun stop()

    /** Lets the user choose files for [pack]; the page hears of them by [OpenDialog.refresh]. */
    fun add(pack: String)
    fun move(files: List<String>, pack: String)
    fun remove(files: List<String>)
    fun rename(file: String, name: String)

    /** These give the id of the pack, which may differ from [name]. */
    fun addPack(name: String): String
    fun renamePack(pack: String, name: String): String

    /** With its files. */
    fun removePack(pack: String)

    companion object {
        const val FIRST = ""
    }
}
