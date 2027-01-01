package me.dartcv.nuke.feature.common

/** A copy without what [unwanted] matches, or null when nothing does. WeChat's own list stays: others use it, or it cannot be changed. */
internal fun <T> List<T>.without(unwanted: (T) -> Boolean): ArrayList<T>? = filterNotTo(ArrayList(), unwanted).takeIf { it.size < size }
