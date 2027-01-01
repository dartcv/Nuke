package me.dartcv.nuke.query.scan

import me.dartcv.nuke.query.Query
import me.dartcv.nuke.query.QueryContext

/** Searches the host's code. Never asked for what reflection finds. */
interface Scanner : AutoCloseable {
    /** The dex descriptors of every match. */
    fun find(query: Query, context: QueryContext): List<String>
}
