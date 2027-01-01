package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.HostClass
import me.dartcv.nuke.query.HostMethod
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.query.MethodsQuery
import me.dartcv.nuke.runtime.annotation.QueryGroup
import org.luckypray.dexkit.query.matchers.MethodMatcher

/**
 * Moments: the posts that WeChat keeps, and the timeline that shows them. Much of this code names itself: a method tells WeChat's
 * profiler its own name and that of its class as they are in WeChat's sources, and so do these queries.
 */
@QueryGroup("moments")
object MomentsQueries {
    /** Gives the posts of one page of the timeline from the database, with the ads that belong between them; known by a line it logs. */
    object TimelinePage : MethodQuery(version = 1, {
        matcher {
            returnType = "java.util.List"
            paramCount = 1
            usingStrings("getPageList key:")
        }
    })

    /** The two ways to store ads, one of which comes with the posts. WeChat has a switch for its testers that makes both do nothing, and they log it. */
    object StoreAds : MethodsQuery(version = 1, 2..2, {
        matcher {
            returnType = "void"
            usingEqStrings("insert, forbid ad")
        }
    })

    /** The page on which the user writes a post; its intent says what the post begins with. */
    object Editor : HostClass("$SNS.ui.SnsUploadUI")

    /** Takes a post, the receiver, out of the lists whose bits it gets. */
    object Unlist : HostMethod("$SNS.storage.SnsInfo", "void removeSourceFlag(int)")

    /**
     * Stores the posts of one answer of the server: whose list, its bit, the posts and where the answer starts. Then it takes the posts
     * out of the list that lie between the first and the last one and are not in the answer: they are deleted.
     */
    object StoreAnswer : MethodQuery(version = 1, { matcher { named("insertSnsList", "model.SnsInfoStorageLogic") } })

    /** Stores one post of an answer: the post as it was, what the server says of it now, whose list, and its bit. */
    object StorePost : MethodQuery(version = 1, {
        matcher {
            named("replace", "model.SnsInfoStorageLogic")
            returnType = "long"
            paramCount = 4
        }
    })

    /** Removes a comment, its second argument, from a post, whose id is the first: the server told of it. */
    object RemoveComment : MethodQuery(version = 1, {
        matcher {
            named("removeComment", "model.SnsInfoStorageLogic")
            // The method that does so for the user's own comments has a third one.
            paramCount = 2
        }
    })

    /** Takes posts out of the timeline or out of a friend's album. The last argument is the rest of the SQL statement, from WHERE on. */
    object UnlistFromTimeline : MethodQuery(version = 1, { matcher { named("updateFilterTimeLine", "storage.SnsInfoStorage") } })
    object UnlistFromAlbum : MethodQuery(version = 1, { matcher { named("updateFilterUserName", "storage.SnsInfoStorage") } })

    /** Do so with all that is newer than an answer's first post, and so was deleted. */
    object UnlistNewer : MethodQuery(version = 1, { matcher { named("updateFilterTimeLineAbove", "storage.SnsInfoStorage") } })
    object UnlistNewerFromAlbum : MethodQuery(version = 1, { matcher { named("updateFilterUserNameAbove", "storage.SnsInfoStorage") } })

    /**
     * Reads the posts of one album: first something unknown, the author, at most how many or 0, whether it is the user's own, the
     * sequence of the oldest post to show or "", and two times that are equal when they do not matter.
     */
    object ReadAlbum : MethodQuery(version = 1, {
        matcher {
            named("getCursorByUserName", "storage.SnsInfoStorage")
            returnType = "android.database.Cursor"
            paramCount = 7
        }
    })

    /** Gives the condition for it, from WHERE on: the author first, then the list that the post must be in. */
    object AlbumCondition : MethodQuery(version = 1, {
        matcher {
            named("conUserWhere", "storage.SnsInfoStorage")
            returnType = "java.lang.String"
            paramTypes("java.lang.String", "boolean")
        }
    })

    /** Deletes the post with this id of the server. */
    object Delete : MethodQuery(version = 1, {
        matcher {
            named("delete", "storage.SnsInfoStorage")
            paramTypes("long")
        }
    })

    /** Gives the post with this id of the server, or null. */
    object Get : MethodQuery(version = 1, {
        matcher {
            named("get", "storage.SnsInfoStorage")
            paramTypes("long")
        }
    })

    /** Stores a post that has changed, by its id of the server, and tells the timeline. */
    object Update : MethodQuery(version = 1, {
        matcher {
            named("update", "storage.SnsInfoStorage")
            paramTypes("long", "$SNS.storage.SnsInfo")
        }
    })

    /** The wxid of who is logged in. */
    object OwnId : MethodQuery(version = 1, { matcher { named("getSelfName", "model.SnsCore") } })

    /** The post as it is stored, from the form that the timeline has for it, the receiver. */
    object OfRow : MethodQuery(version = 1, { matcher { named("getSnsInfo", "ui.improve.model.ImproveSnsInfo") } })

    /** Makes the names of those who liked a post for its row, once for each form that the timeline has for it. */
    object LikesOfRow : MethodQuery(version = 1, { matcher { named("invoke", "ui.improve.model.ImproveSnsInfo\$likeUserList\$2") } })

    /** The likes and comments of a post, a message of the type SnsObject, which others get, too; the receiver as with [OfRow]. */
    object StateOfRow : MethodQuery(version = 1, { matcher { named("getSnsObject", "ui.improve.model.ImproveSnsInfo") } })

    /** Whether a row of the timeline, the receiver, looks as the one in the argument does, and so is not drawn anew. */
    object IsSameRow : MethodQuery(version = 1, { matcher { named("isSameContent", "ui.improve.repository.ImproveListItem") } })

    /** Draws who liked a post on the post's own page: a list of entries as SnsObject has them, and whether there are no comments. */
    object LikesOfPage : MethodQuery(version = 1, {
        matcher {
            named("setLikedHeader", "ui.SnsCommentDetailUI")
            paramTypes("java.util.List", "boolean")
        }
    })

    /** The post that such a page shows, or null. */
    object OfPage : HostMethod("$SNS.ui.SnsCommentDetailUI", "$SNS.storage.SnsInfo *(boolean)")

    /** The time as the timeline shows it below a post; the receiver as with [OfRow]. */
    object TimeText : MethodQuery(version = 1, { matcher { named("getTimeString", "ui.improve.model.ImproveSnsInfo") } })

    /** What a part of a post in the timeline does when touched; its method gives the form that the timeline has for the post. */
    object PostOfTouch : MethodQuery(version = 1, { matcher { named("getInfo", "$TOUCH.BaseImproveClick") } })

    /** Fills the menu that a long press on a post opens. The only field of the receiver is what declares [PostOfTouch]. */
    object Menu : MethodQuery(version = 1, { matcher { named("onCreateContextMenu", "$TOUCH.BaseImproveClick\$register\$menuListener\$1") } })

    /** The same for a press on one of several pictures. */
    object PicturesMenu : MethodQuery(version = 1, {
        matcher { named("onCreateContextMenu", "$TOUCH.ImproveMultiPhotoClick\$register\$wrappedMenuListener\$1") }
    })

    /** Called with the item that the user chose in such a menu. One for each of the three ways in which WeChat opens it. */
    object MenuTaps : MethodsQuery(version = 1, 3..3, {
        matcher { usingStrings("onMMMenuItemSelected", "$SNS.$TOUCH.BaseImproveClick\$") }
    })
    object PicturesMenuTap : MethodQuery(version = 1, {
        matcher { named("onMMMenuItemSelected", "$TOUCH.ImproveMultiPhotoClick\$register\$1\$1\$1") }
    })

    /**
     * Fills a row of the timeline: its item, the holder of the view, what the row shows and its place, and two more. What it shows has
     * the form that the timeline has for the post in a field. WeChat calls it once more without these when it had to wait. Of the
     * classes that do a part of it, each for the one below it, this is the last that all kinds of rows have.
     */
    object BindRow : MethodQuery(version = 1, { matcher { named("onBindViewHolder\$suspendImpl", "ui.improve.item.ImproveTimelineItemExpose") } })

    /** Starts the videos that are in the middle of the timeline when it stops moving. */
    object AutoPlay : MethodQuery(version = 1, { matcher { named("onScrollStateChanged", "ui.improve.util.ImproveAutoPlayManager") } })

    /**
     * Hides the line above the timeline that tells of new likes and comments, when there are none. WeChat looks for them whenever the
     * screen comes to the front. The receiver has the object of the class that declares the two below in its one field of that type.
     */
    object HideInteractions : MethodQuery(version = 1, {
        matcher { named("invokeSuspend", "ui.improve.component.header.ImproveHeaderUIC\$onNotifyChange\$1\$4") }
    })

    /** Give that line and its text. */
    object Interactions : HostMethod("$SNS.ui.improve.component.header.ImproveHeaderUIC", "android.widget.LinearLayout getMsgNotifyLayout()")
    object InteractionsText : HostMethod("$SNS.ui.improve.component.header.ImproveHeaderUIC", "android.widget.TextView getMsgNotifyContent()")

    private const val TOUCH = "ui.improve.item.click"
}

private const val SNS = "com.tencent.mm.plugin.sns"

/** Nearly each method of Moments tells its own timing by its original name and the one of its class, which this finds it by. */
internal fun MethodMatcher.named(name: String, type: String) = usingEqStrings(name, "$SNS.$type")
