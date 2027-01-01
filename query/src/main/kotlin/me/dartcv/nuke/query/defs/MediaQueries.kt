package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.FieldQuery
import me.dartcv.nuke.query.HostMethod
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.DependsOn
import me.dartcv.nuke.runtime.annotation.QueryGroup
import org.luckypray.dexkit.query.enums.StringMatchType
import java.lang.reflect.Modifier

/** The pages on which the user chooses media to send and looks at those of a chat, and what voices become as text. */
@QueryGroup("media")
object MediaQueries {
    /** Opens the album of older versions, which is still there for some phones. Its intent says whether to send originals. */
    object OpenAlbum : HostMethod("com.tencent.mm.plugin.gallery.ui.AlbumPreviewUI", "void onCreate(android.os.Bundle)")

    /** Whether the switch for originals is on at first in the newer page to choose media, as the chat that opens it says. */
    object StartsWithOriginals : HostMethod(
        "com.tencent.mm.plugin.picker.scene.chatting.ChattingLocalMediaPickerFeatureArguments",
        "boolean getInitialSendOriginal()",
    )

    /** Opens that page. Its intent says who it is for, in "local_media_picker_feature_provider", and how many may be chosen. */
    object OpenPicker : HostMethod("com.tencent.mm.plugin.picker.LocalMediaPickerUI", "void onCreate(android.os.Bundle)")

    /**
     * Makes the next state of that page while a chat uses it, as Kotlin copies a data class: the state before, then the chosen, their
     * keys, whether originals are sent, how many could go as a group, whether that is offered, whether it is on, and four more; bits for
     * those of them that stay, and null. Anchored on the text that the state has for a log.
     */
    object ChangePicker : MethodQuery(version = 1, {
        matcher {
            declaredClass { usingStrings("ChattingLocalMediaPickerState(selection=") }
            modifiers = Modifier.STATIC
            paramCount = 14
        }
    })

    /** The bytes up to which a video is sent as one, of what WeChat's server sets. Above, it is a file or refused. */
    object VideoLimit : MethodQuery(version = 1, {
        matcher {
            returnType = "long"
            paramCount = 0
            addUsingString("InputLimitVideoSize", StringMatchType.Equals)
        }
    })

    /** What the origin of a message says about the risk of its file: 1 when WeChat has found it dangerous. The only number of its kind in the class for it. */
    object FileRisk : MethodQuery(version = 1, {
        matcher {
            declaredClass { usingStrings("risk-file-flag", "risk-warning-url") }
            returnType = "java.lang.Integer"
            paramCount = 0
        }
    })

    /** Shows the button for the original of a picture when there is one to load. Known by the name that WeChat's own watching of its views has for it. */
    object OfferPicture : MethodQuery(version = 1, {
        matcher {
            declaredClass = GALLERY
            usingStrings("setHdImageActionDownloadable")
        }
    })

    /** The same for a video. Anchored on what it logs. */
    object OfferVideo : MethodQuery(version = 1, {
        matcher {
            declaredClass = GALLERY
            usingStrings("checkNeedShowOriginVideoBtn: msg is expired")
        }
    })

    /** The button of a picture, the only one that [OfferPicture] shows. */
    @DependsOn(OfferPicture::class)
    object PictureButton : FieldQuery(version = 1, { context ->
        matcher {
            declaredClass = GALLERY
            type = BUTTON
            addReadMethod { descriptor = context.descriptor(OfferPicture) }
        }
    })

    /** That of a video, which is hidden with the other tools for it. */
    @DependsOn(OfferVideo::class)
    object VideoButton : FieldQuery(version = 1, { context ->
        matcher {
            declaredClass = GALLERY
            type = BUTTON
            addReadMethod { descriptor = context.descriptor(OfferVideo) }
            addReadMethod { usingStrings("hide video tool bar") }
        }
    })

    /** The message that the page shows. Of what gives it its pages. */
    @DependsOn(MessageQueries.Insert::class)
    object ShownMessage : MethodQuery(version = 1, { context ->
        matcher {
            declaredClass { usingStrings("MicroMsg.ImageGalleryAdapter", "getCurResourceState, msgInfo is null") }
            returnType = context.parametersOf(MessageQueries.Insert)[0]
            paramCount = 0
        }
    })

    /**
     * Puts a voice among those that a chat turns into text, or hides its text when it has one: the message, whether the user asked for it,
     * the row, what for, and another number. Anchored on what it logs.
     */
    object Transcribe : MethodQuery(version = 1, { matcher { usingStrings("go VoiceTransformText insert transformQueue") } })

    /** Bits about a message, of which 64 says that a voice shows its text. The only number of a message that [Transcribe] reads by itself. */
    @DependsOn(Transcribe::class)
    object MessageBits : FieldQuery(version = 1, { context ->
        matcher {
            declaredClass { addFieldForName("field_msgSvrId") }
            type = "int"
            addReadMethod { descriptor = context.descriptor(Transcribe) }
        }
    })

    /** Something has come near the phone while a chat plays voices (false), or has gone. Anchored on what it logs. */
    object NearTheEar : MethodQuery(version = 1, {
        matcher {
            paramTypes("boolean")
            usingStrings("MicroMsg.AutoPlay", "onSensorEvent, isON:")
        }
    })

    /**
     * Loads the document of a message as a tap would, on a thread of WeChat's own: something that the method does not use, and the message.
     * WeChat does this by itself for some senders. Anchored on what it logs.
     */
    object LoadDocument : MethodQuery(version = 1, { matcher { usingStrings("MicroMsg.AppMessageExtension", "autoDownloadFile1 %s %s") } })

    private const val GALLERY = "com.tencent.mm.ui.chatting.gallery.ImageGalleryUI"
    private const val BUTTON = "android.widget.Button"
}
