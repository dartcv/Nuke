package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.FieldQuery
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.DependsOn
import me.dartcv.nuke.runtime.annotation.QueryGroup
import java.lang.reflect.Modifier

/** Messages: the table that WeChat keeps them in, the request that sends a text, and recalls. */
@QueryGroup("message")
object MessageQueries {
    /**
     * Takes a message that the server sent, whatever its type: finds who knows the type, has it stored and gives what has become of it, or
     * null for one that WeChat does not want, such as one that the user has deleted. Anchored on what it logs then.
     */
    object Receive : MethodQuery(version = 1, {
        matcher {
            modifiers = Modifier.STATIC
            usingStrings("ignore, because reSync the deleted msg perhaps the IDC has change has swtiched")
        }
    })

    /** Tells of a message that has come, for the notification. Anchored on what it logs when nobody is to know. */
    object Notify : MethodQuery(version = 1, {
        matcher {
            returnType = "void"
            usingStrings("mDummy is true, do nothing and return.")
        }
    })

    /** The message of the server, in what [Receive] gets. */
    @DependsOn(Receive::class, Notify::class)
    object Received : FieldQuery(version = 1, { context ->
        matcher {
            declaredClass = context.parametersOf(Receive)[0]
            type = context.parametersOf(Notify)[1]
        }
    })

    /** Who or which group the message of the server is from; the only one of its fields that [Notify] reads. */
    @DependsOn(Notify::class)
    object ReceivedFrom : FieldQuery(version = 1, { context ->
        matcher {
            declaredClass = context.parametersOf(Notify)[1]
            addReadMethod { usingStrings("mDummy is true, do nothing and return.") }
        }
    })

    /** The content of the message of the server; all that is read of one that tells to delete a package. */
    @DependsOn(Notify::class)
    object ReceivedContent : FieldQuery(version = 1, { context ->
        matcher {
            declaredClass = context.parametersOf(Notify)[1]
            addReadMethod { usingStrings("[oneliang]DeletePackageMsgExtension failed, invalid cmdAM") }
        }
    })

    /** The type of the message of the server, which WeChat counts. */
    @DependsOn(Notify::class)
    object ReceivedType : FieldQuery(version = 1, { context ->
        matcher {
            declaredClass = context.parametersOf(Notify)[1]
            type = "int"
            addReadMethod { usingStrings("noteAddMsgType: type=") }
        }
    })

    /**
     * Tells of a message that came while WeChat was in the background, before the message itself is fetched. The last thing it takes is
     * the message of the server, as in [Notify]. Runs in the process that waits for news. Anchored on what it logs.
     */
    object LightPush : MethodQuery(version = 1, { matcher { usingStrings("notifyForLightPush push:isShake: %B, isSound: %B ctrlFlag:%s") } })

    /**
     * Stores a new message and returns its local id, or -1. All ways to do so for one message end here, on any thread; the
     * lists of a restored backup do not. Anchored on a line it logs about the table.
     */
    object Insert : MethodQuery(version = 1, {
        matcher {
            returnType = "long"
            usingStrings("check table name from id:%d table:%s getTableNameByLocalId:%s")
        }
    })

    /** Stores what has changed in a message: its local id, the message, and whether to tell those who listen. */
    @DependsOn(Insert::class)
    object Update : MethodQuery(version = 1, { context ->
        matcher {
            declaredClass = context.ownerOf(Insert)
            returnType = "int"
            paramTypes("long", context.parametersOf(Insert)[0], "boolean")
        }
    })

    /**
     * Makes the request that sends a text: to whom, the text, its type, flags, extras for these and an XML about the origin, which
     * WeChat writes itself when it is null. The message is stored right here, as one that is still to be sent.
     */
    object NewText : MethodQuery(version = 1, {
        matcher {
            name = "<init>"
            declaredClass { usingStrings("MicroMsg.NetSceneSendMsg", "send msg fail ret = %s MsgId=%s MsgSource=%s") }
            paramTypes("java.lang.String", "java.lang.String", "int", "int", "java.lang.Object", "java.lang.String")
        }
    })

    /** The local id of the message that the request has stored: its only long. */
    @DependsOn(NewText::class)
    object NewTextId : FieldQuery(version = 1, { context ->
        matcher {
            declaredClass = context.ownerOf(NewText)
            type = "long"
        }
    })

    /** Reads the XML of an app message; null when it is none. Anchored on what it logs then. */
    object ParseApp : MethodQuery(version = 1, {
        matcher {
            modifiers = Modifier.STATIC
            paramTypes("java.lang.String")
            usingStrings("MicroMsg.AppMessage", "parse msg failed")
        }
    })

    /**
     * Stores an app message and sends it: the message, the id and the name of the app it is from, to whom, and the path of a file and a
     * small picture or nulls. Gives a pair of an error code and the message's local id, which is null when a newer part of WeChat has taken
     * the message to store it later, as it does with quotes. Its class logs all that it sends.
     */
    @DependsOn(ParseApp::class)
    object SendApp : MethodQuery(version = 1, { context ->
        matcher {
            declaredClass { usingStrings("summerbig sendAppMsg attachFilePath[%s], content[%s]") }
            modifiers = Modifier.STATIC
            returnType = "android.util.Pair"
            paramTypes(context.returnTypeOf(ParseApp), "java.lang.String", "java.lang.String", "java.lang.String", "java.lang.String", "byte[]")
        }
    })

    /** Told by the network how a request ended: the kind of error, its code, a text and the request. Its class is WeChat's queue of requests. */
    object RequestEnd : MethodQuery(version = 1, {
        matcher {
            declaredClass { usingStrings("MicroMsg.NetSceneQueue", "doScene failed", "clearRunningQueue") }
            name = "onSceneEnd"
            paramCount = 4
        }
    })

    /** Gives the queue. */
    @DependsOn(RequestEnd::class, AccountQueries.Core::class)
    object Queue : MethodQuery(version = 1, { context ->
        matcher {
            declaredClass = context.ownerOf(AccountQueries.Core)
            modifiers = Modifier.STATIC
            returnType = context.ownerOf(RequestEnd)
            paramCount = 0
        }
    })

    /** Puts a request into the queue; false when it was not taken. */
    @DependsOn(RequestEnd::class)
    object Enqueue : MethodQuery(version = 1, { context ->
        matcher {
            declaredClass = context.ownerOf(RequestEnd)
            returnType = "boolean"
            paramTypes(context.parametersOf(RequestEnd)[3])
        }
    })

    /**
     * Puts a copy of a voice, by the name of its file and with its length in ms, as a new message of the user's own into a conversation,
     * and gives the name of the new file, or null. [NewVoiceUpload] then sends it. Anchored on its signature among those that write voices.
     */
    object CopyVoice : MethodQuery(version = 1, {
        matcher {
            declaredClass { usingStrings("startRecord insert voicestg success", "setError update message failed, msgId:%d, result:%d") }
            modifiers = Modifier.STATIC
            returnType = "java.lang.String"
            paramTypes("java.lang.String", "java.lang.String", "int")
        }
    })

    /** Makes the request that sends a voice, by the name of its file. Anchored on the log of its class. */
    object NewVoiceUpload : MethodQuery(version = 1, {
        matcher {
            declaredClass { usingStrings("MicroMsg.NetSceneUploadVoice") }
            name = "<init>"
            paramTypes("java.lang.String", "int")
        }
    })

    /**
     * Makes the request that recalls a message of the user's own: the message, the note that takes its place, and a ticket that only
     * WeChat's dialog about several messages has. Anchored on what it logs about a text.
     */
    @DependsOn(Insert::class)
    object NewRecall : MethodQuery(version = 1, { context ->
        matcher {
            name = "<init>"
            paramTypes(context.parametersOf(Insert)[0], "java.lang.String", "java.lang.String")
            usingStrings("[oneliang][doSendRevokeMsg] type:text,newClientMsgId:%d")
        }
    })

    /**
     * Takes back a message that the server says was recalled: the conversation, the message's id on the server, what brought the
     * news, the note to show in its place, and two more. The user's own recalls on this phone do not come here. Anchored on what it logs.
     */
    object Recall : MethodQuery(version = 1, { matcher { usingStrings("doRevokeMsg xmlSrvMsgId=%d talker=%s isGet=%s") } })

    /**
     * Gives the message of a conversation that has an id on the server, or null. There are three such methods; this is the one whose
     * helper compares that id.
     */
    @DependsOn(Insert::class)
    object ByServerId : MethodQuery(version = 1, { context ->
        matcher {
            modifiers = Modifier.STATIC
            returnType = context.parametersOf(Insert)[0]
            paramTypes("java.lang.String", "long")
            addInvoke {
                returnType = context.parametersOf(Insert)[0]
                addInvoke {
                    returnType = "long"
                    paramCount = 0
                    addUsingField { field { name = "field_msgSvrId" } }
                }
            }
        }
    })

    /**
     * Stores a note that everybody can read and nobody wrote: the conversation, people to name in it or null, the text, whether to
     * link them, the link, and on whose side it stands. Known by these parameters, which no other method has.
     */
    object NewNote : MethodQuery(version = 1, {
        matcher {
            modifiers = Modifier.STATIC
            returnType = "void"
            paramTypes("java.lang.String", "java.util.List", "java.lang.String", "boolean", "java.lang.String", "int")
        }
    })

    /**
     * Sends a message once more, as somebody forwards it: WeChat's application, whom to, the message, whether it came from a group, a
     * flag that WeChat does not read, and the id of a batch or nothing. It takes every type that WeChat forwards and passes over the
     * others in silence.
     */
    @DependsOn(Insert::class)
    object Forward : MethodQuery(version = 1, { context ->
        matcher {
            modifiers = Modifier.STATIC
            returnType = "void"
            paramTypes("android.content.Context", "java.lang.String", context.parametersOf(Insert)[0], "boolean", "boolean", "java.lang.String")
            usingStrings("retransmitSingleMsg %s")
        }
    })

    /** Gives WeChat's application, which [Forward] takes its texts from. */
    object Application : MethodQuery(version = 1, {
        matcher {
            declaredClass { usingStrings("MicroMsg.MMApplicationContext") }
            modifiers = Modifier.STATIC
            returnType = "android.content.Context"
            paramCount = 0
        }
    })

    /** Deletes the message with an id from a conversation, as the menu of a message does. Anchored on what its class logs about whole conversations. */
    object Delete : MethodQuery(version = 1, {
        matcher {
            declaredClass { usingStrings("summerdel deleteMsgByTalker[%s] stack[%s]") }
            modifiers = Modifier.STATIC
            returnType = "int"
            paramTypes("long", "java.lang.String")
        }
    })
}
