package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.ClassQuery
import me.dartcv.nuke.query.FieldQuery
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.DependsOn
import me.dartcv.nuke.runtime.annotation.QueryGroup
import java.lang.reflect.Modifier

/** The transfer scene that WeChat builds before sending money, which also asks the server to check a real name. */
@QueryGroup("real_name")
object RealNameQueries {
    /** `Micromsg.NetSceneTenpayRemittanceGen`, which carries `transferplaceorder`. Anchored on the line it logs with all its fields. */
    object TransferScene : ClassQuery(version = 1, {
        searchPackages("com.tencent.mm.plugin.remittance.model")
        matcher {
            usingStrings(
                "Micromsg.NetSceneTenpayRemittanceGen",
                "payScene: %s, channel: %s dynamicCodeUrl: %s mch_name: %s nickname: %s receiver_true_name %s placeorder_reserves: %s " +
                    "unpayType: %s cancel_outtradeno:%s cancel_reason:%s placeorderAttach:%s",
            )
        }
    })

    /** Its callback with the parsed JSON answer. */
    @DependsOn(TransferScene::class)
    object OnEnd : MethodQuery(version = 1, { context ->
        matcher {
            declaredClass = context.className(TransferScene)
            name = "onGYNetEnd"
            paramCount = 3
            paramTypes("int", "java.lang.String", "org.json.JSONObject")
        }
    })

    /** The queue that sends scenes to WeChat's network layer. Anchored on the lines it logs about its two queues. */
    object Queue : ClassQuery(version = 1, {
        searchPackages("com.tencent.mm.modelbase")
        matcher { usingStrings("MicroMsg.NetSceneQueue", "doScene failed", "clearRunningQueue") }
    })

    /** The one object of that queue, in a field of its own type. */
    @DependsOn(Queue::class)
    object QueueInstance : FieldQuery(version = 1, { context ->
        matcher {
            modifiers = Modifier.STATIC
            type = context.className(Queue)
        }
    })

    /** Puts a scene into that queue: the scene and a number. Anchored on what it logs when it refuses. */
    @DependsOn(Queue::class)
    object QueueAdd : MethodQuery(version = 1, { context ->
        matcher {
            declaredClass = context.className(Queue)
            returnType = "boolean"
            paramCount = 2
            paramTypes(null, "int")
            usingStrings("forbid in waiting: type=", "forbid in running: type=")
        }
    })
}
