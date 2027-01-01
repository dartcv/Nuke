package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.QueryGroup

/** The status that people set on their profile. Anchored on tags of the server's messages and on log texts. */
@QueryGroup("status")
object StatusQueries {
    /** Takes over what the server tells of the status of somebody, as the texts of its message by their paths. No id or no content means deleted. */
    object ApplyNotice : MethodQuery(version = 1, {
        matcher {
            usingEqStrings(".sysmsg.modtextstatus.UserName", ".sysmsg.modtextstatus.TextStatusID", ".sysmsg.modtextstatus.TextStatusExtInfo")
            paramTypes("java.util.Map")
        }
    })

    /**
     * Does the same with such a message that WeChat's library in C++ has read, which changes nothing by itself. The argument may be null,
     * and is a message whose field 5 is the status, with the user as field 2, and whose only enum tells what to do.
     */
    object ApplyParsedNotice : MethodQuery(version = 1, {
        matcher {
            usingStrings("handleStatusXmlParseResponse: ", "StatusXmlUpdateExtInfo: result=")
            paramCount = 1
        }
    })
}
