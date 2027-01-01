package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.query.MethodsQuery
import me.dartcv.nuke.runtime.annotation.QueryGroup
import org.luckypray.dexkit.query.enums.StringMatchType
import org.luckypray.dexkit.query.matchers.ClassMatcher
import java.lang.reflect.Modifier

/** Voice and video calls. */
@QueryGroup("calls")
object CallQueries {
    private const val EVENTS = "com.tencent.mm.autogen.events"

    /** WeChat asks one class whether something else holds the microphone or the camera; known by the name it logs under. */
    private fun ClassMatcher.isOccupancy() {
        usingEqStrings("MicroMsg.DeviceOccupy", "checkMutePlay=")
    }

    /**
     * Each tells whether a call with one person or in a mini program is in the way of what the user wants to do, and says so on the
     * screen. All ask the call by an event, whose class keeps its name.
     */
    object BusyChecks : MethodsQuery(version = 1, 5..12, {
        matcher {
            declaredClass { isOccupancy() }
            modifiers = Modifier.STATIC
            returnType = "boolean"
            addInvoke {
                declaredClass { className("CheckIsDeviceUsingEvent", StringMatchType.EndsWith) }
                name = "<init>"
            }
        }
    })

    /** The same for a group call. */
    object BusyInGroupCall : MethodQuery(version = 1, {
        matcher {
            declaredClass { isOccupancy() }
            paramTypes("android.content.Context")
            usingEqStrings("isMultiTalking")
        }
    })

    /** Whether a group call uses the camera. */
    object CameraInGroupCall : MethodQuery(version = 1, {
        matcher {
            declaredClass { isOccupancy() }
            paramTypes("android.content.Context")
            addInvoke { declaredClass = "$EVENTS.MultiTalkActionEvent"; name = "<init>" }
        }
    })

    /**
     * Plays the sounds of calls of all kinds: the kind, and a Bundle whose "scene" says what to do, for example "start" with the
     * caller's "username" and "isOutCall". Anchored on the keys of that Bundle and the name it logs under.
     */
    object PlayCallSound : MethodQuery(version = 1, {
        matcher {
            returnType = "boolean"
            paramTypes(null, "android.os.Bundle")
            usingEqStrings("MicroMsg.BaseSceneSetting", "start", "isOutCall", "seekStartMs")
        }
    })
}
