package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.HostMethod
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.query.MethodsQuery
import me.dartcv.nuke.runtime.annotation.DependsOn
import me.dartcv.nuke.runtime.annotation.QueryGroup

/** The videos of Channels, and the articles and the box of official accounts. */
@QueryGroup("channels")
object ChannelsQueries {
    private const val FINDER = "com.tencent.mm.plugin.finder"
    private const val POST = "$FINDER.model.BaseFinderFeed"
    private const val COMMENT_INPUT = "$FINDER.view.FinderCommentFooter"

    /**
     * Saves what a post consists of to the album, as WeChat offers it for one's own posts: the activity, the post, and whether it
     * is a video. It loads and decrypts the file and shows the progress. Anchored on what it logs.
     */
    object Save : MethodQuery(version = 1, {
        matcher {
            paramTypes("android.content.Context", POST, "boolean")
            usingEqStrings("onSaveMediaClick enter, isVideo=")
        }
    })

    /** Called for the lower row of every menu of a post, with the post and the menu. Anchored on the number of the entry it adds. */
    @DependsOn(Save::class)
    object FillMenu : MethodQuery(version = 1, { context ->
        matcher {
            declaredClass = context.ownerOf(Save)
            returnType = "void"
            paramTypes("android.content.Context", POST, null)
            usingNumbers(216, 46)
        }
    })

    /** Get the entry of that menu which was tapped. Anchored on what they log. */
    object MenuTaps : MethodsQuery(version = 1, 3..6, {
        matcher {
            returnType = "void"
            usingStrings("getMoreMenuItemSelectedListener")
        }
    })

    /** The same on the page with the posts that the user liked. */
    object LikedMenuTap : HostMethod(
        "$FINDER.presenter.contract.FinderLikedFeedContract\$LikedTimelinePresenter\$getMoreMenuItemSelectedListener\$1",
        "void onMMMenuItemSelected(android.view.MenuItem, int)",
    )

    /** Get the answer of the server with the comments of a post: when it opens, and when more are loaded. Anchored on what they log. */
    object Comments : MethodQuery(version = 1, { matcher { usingEqStrings("FinderFeedCgi", " isNeedLoadJumperInfo: ", "[onCgiBack] errType=") } })
    object MoreComments : MethodQuery(version = 1, { matcher { usingEqStrings(" emoji_desc_comment size=", "[onCgiBack] errType=") } })

    /**
     * Takes over from WeChat's settings how long a comment may be. Anchored on the numbers: it starts to count the characters left at
     * a twentieth of the limit, but between 3 and 50.
     */
    object CommentLimits : MethodQuery(version = 1, {
        matcher {
            declaredClass = COMMENT_INPUT
            returnType = "void"
            paramCount = 0
            usingNumbers(3, 50)
            addInvoke { name = "intValue" }
        }
    })

    /** Gets what the server answers to a request of an article. Anchored on what it logs. */
    object ArticleAnswer : MethodQuery(version = 1, {
        matcher {
            returnType = "void"
            paramTypes("com.tencent.mm.plugin.brandservice.api.TransferResultInfo")
            usingEqStrings("MicroMsg.BaseTransferRequest", ", resp_json: ")
        }
    })

    /** Open the box of the official accounts, drawn by Flutter; two kinds of it. Anchored on what they log. */
    object OpenAccounts : MethodsQuery(version = 1, 1..3, {
        matcher {
            returnType = "boolean"
            paramTypes("android.content.Context", "android.content.Intent")
            usingEqStrings("openBizTimeLineWithFlutter click in 1000ms")
        }
    })

    /** Sets up the plain list of accounts that WeChat still has for those that offer a service. */
    object AccountList : HostMethod("com.tencent.mm.ui.brandservice.BrandServiceNotifyUI", "void initView()")

    /** How the list of chats shows new messages of a conversation: 0 not at all, 1 as a dot, 2 as a number. Anchored on what it logs. */
    object UnreadMark : MethodQuery(version = 1, {
        matcher {
            returnType = "int"
            paramCount = 1
            usingEqStrings("getShowUnreadCountType officialaccounts. return count mute yes.")
        }
    })
}
