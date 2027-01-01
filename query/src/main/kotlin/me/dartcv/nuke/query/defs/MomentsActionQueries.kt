package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.FieldQuery
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.DependsOn
import me.dartcv.nuke.runtime.annotation.QueryGroup
import java.lang.reflect.Modifier

/** With what WeChat itself likes, comments and publishes, and the table with the posts that are on this phone. */
@QueryGroup("moments_action")
object MomentsActionQueries {
    /** Gives the storage of the posts. */
    object Storage : MethodQuery(version = 1, { matcher { named("getSnsInfoStorage", "model.SnsCore") } })

    /** The database of the posts, which is another one than that of the messages. */
    @DependsOn(Storage::class, AccountQueries.Select::class)
    object Database : FieldQuery(version = 1, { context ->
        matcher {
            declaredClass = context.returnTypeOf(Storage)
            type {
                // The field has the class that wraps the database, and not the interface.
                interfaces { add(context.ownerOf(AccountQueries.Select)) }
            }
        }
    })

    /**
     * Likes or comments on a post: the post, 1 or 2, the text, the comment that it answers and who wrote that, whether to return the
     * comment, and from which screen it comes. Puts a request into the queue on the same thread.
     */
    object Comment : MethodQuery(version = 1, {
        matcher {
            named("sendComment", "model.SnsLogic\$SnsServer")
            paramTypes(null, "int", "java.lang.String", "long", "java.lang.String", "boolean", "int")
        }
    })

    /** Takes back a like, by the id of a post as WeChat's tables have it. */
    object Unlike : MethodQuery(version = 1, { matcher { named("cancelLiked", "model.SnsLogic\$SnsServer") } })

    /** Called with the server's answer to a request that changes something about a post. Then it does the same to the post on this phone. */
    object ChangeEnd : MethodQuery(version = 1, { matcher { named("onGYNetEnd", "model.NetSceneSnsObjectOp") } })

    /** Makes such a request from the id of the post and what to do, where 1 deletes the post. */
    @DependsOn(ChangeEnd::class)
    object Change : MethodQuery(version = 1, { context ->
        matcher {
            declaredClass = context.ownerOf(ChangeEnd)
            name = "<init>"
            paramTypes("long", "int")
        }
    })

    /** Stores a new post of the user, which then waits to be sent; gives its number on this phone, 0 when it was not stored. */
    object Publish : MethodQuery(version = 1, {
        matcher {
            named("commit", "model.UploadPackHelper")
            paramCount = 0
        }
    })

    /** Starts a new post with what kind it is, 1 pictures or 2 a text, and the screen it is made on, which may be null. */
    @DependsOn(Publish::class)
    object NewPost : MethodQuery(version = 1, { context ->
        matcher {
            declaredClass = context.ownerOf(Publish)
            name = "<init>"
            paramTypes("int", "android.content.Context")
        }
    })

    /** Sets the text of a new post. */
    object SetText : MethodQuery(version = 1, { matcher { named("setContentDes", "model.UploadPackHelper") } })

    /** Set the app that a new post says it comes from: its id on WeChat's open platform, and its name. */
    object SetAppId : MethodQuery(version = 1, { matcher { named("setSdkId", "model.UploadPackHelper") } })
    object SetAppName : MethodQuery(version = 1, { matcher { named("setSdkAppName", "model.UploadPackHelper") } })

    /** Adds the picture in a file, which WeChat copies, and a description of it. False when it could not. */
    object AddPicture : MethodQuery(version = 1, { matcher { named("addImageMediaObjByPath", "model.UploadPackHelper") } })

    /** Gives what sends the posts that wait, and has it look for them a second later. */
    object Uploads : MethodQuery(version = 1, { matcher { named("getSnsUploadManager", "model.SnsCore") } })
    object Upload : MethodQuery(version = 1, { matcher { named("checkPostInUI", "model.UploadManager") } })

    /** Makes the request for the first posts of the timeline that WeChat itself sends ahead of time. It takes nothing. */
    @DependsOn(RefreshEnd::class)
    object Refresh : MethodQuery(version = 1, { context ->
        matcher {
            declaredClass = context.ownerOf(RefreshEnd)
            name = "<init>"
            paramCount = 0
        }
    })

    /** Called with the server's answer to that request. */
    object RefreshEnd : MethodQuery(version = 1, { matcher { named("onGYNetEnd", "model.NetSceneSnsPreTimeLine") } })

    /**
     * Mark a list, by its name, as one that is being loaded, which gives false when it is already, and take the mark away. The end of a
     * request does the latter, too.
     */
    object BeginLoading : MethodQuery(version = 1, { matcher { named("addTimeLineReq", "model.NetSceneSnsTimeLine") } })
    object EndLoading : MethodQuery(version = 1, { matcher { named("removeTimeLineReq", "model.NetSceneSnsTimeLine") } })

    /**
     * Shows a question with two answers and returns its dialog: the screen, the ids of the text, the title and both answers, whether back
     * closes it, what the answers do and a color. The editor of a post asks with it whether to keep what was written.
     */
    object AskInEditor : MethodQuery(version = 1, {
        matcher {
            modifiers = Modifier.STATIC
            paramTypes(
                "android.content.Context", "int", "int", "int", "int", "boolean", "android.content.DialogInterface\$OnClickListener",
                "android.content.DialogInterface\$OnClickListener", "int",
            )
            addCaller { named("exitAndSave", "ui.SnsUploadUI") }
        }
    })
}
