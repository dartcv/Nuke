package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.QueryGroup

/** Where WeChat puts files that arrive with messages. */
@QueryGroup("download")
object DownloadQueries {
    /** The folder for attachments, from the file system strategy that logs its moves and the account salt. */
    object ResolveDownloadDirectory : MethodQuery(version = 1, {
        searchPackages("com.tencent.mm.vfs")
        matcher {
            returnType = "java.lang.String"
            paramTypes("java.lang.String")
            declaredClass {
                usingStrings("VFS.VFSStrategy", "Found wrong moving file: ", "accountSalt")
            }
        }
    })

    /** Works out where an attachment of an app message goes: its message id, its XML, the old path, and a name. Anchored on both lines it logs. */
    object InitDownloadAttach : MethodQuery(version = 1, {
        searchPackages("com.tencent.mm.pluginsdk.model.app")
        matcher {
            returnType = "java.lang.String"
            paramTypes("long", "java.lang.String", "java.lang.String", "java.lang.String")
            declaredClass {
                usingStrings("MicroMsg.AppMsgLogic")
                usingStrings("summerbig initDownloadAttach msgLocalId[%d], msgXml[%s], downloadPath[%s]")
                usingStrings("summerbig initDownloadAttach ret[%b], rowid[%d], field_totalLen[%d], type[%d], isLargeFile[%d], destFile[%s], msgLocalId[%s], stack[%s]")
            }
        }
    })

    /** Writes the path of an attachment into the database of app messages. Anchored on the same line of `AppMsgLogic`. */
    object InsertDownloadAttach : MethodQuery(version = 1, {
        searchPackages("com.tencent.mm.pluginsdk.model.app")
        matcher {
            returnType = "java.lang.String"
            paramTypes(
                "java.lang.String", "long", "java.lang.String", "int", "java.lang.String", "java.lang.String", "long", "int", "java.lang.String", "int",
            )
            declaredClass {
                usingStrings("MicroMsg.AppMsgLogic")
                usingStrings("summerbig initDownloadAttach ret[%b], rowid[%d], field_totalLen[%d], type[%d], isLargeFile[%d], destFile[%s], msgLocalId[%s], stack[%s]")
            }
        }
    })
}
