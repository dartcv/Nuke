package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.QueryGroup
import java.lang.reflect.Modifier

/** The native collector with which WeChat puts its environment into reports. */
@QueryGroup("environment")
object EnvironmentQueries {
    /** The common entry of the normsg package that writes the protobuf of a report. Anchored on package, modifiers and types. */
    object Collector : MethodQuery(version = 1, {
        searchPackages("com.tencent.mm.normsg")
        matcher {
            modifiers = Modifier.PUBLIC or Modifier.STATIC or Modifier.NATIVE
            returnType = "byte[]"
            paramTypes("int", "int", "int", "byte[]")
        }
    })
}
