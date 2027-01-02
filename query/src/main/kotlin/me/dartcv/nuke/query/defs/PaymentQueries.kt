package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.HostClass
import me.dartcv.nuke.query.HostField
import me.dartcv.nuke.query.HostMethod
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.DependsOn
import me.dartcv.nuke.runtime.annotation.QueryGroup
import java.lang.reflect.Modifier

/**
 * WeChat Pay. Its requests have obfuscated classes, but each overrides onGYNetEnd, whose name is kept, and logs the name that it had
 * before. The method gets the server's answer as JSON, and only when the server agreed; its class has the constructor of the request.
 */
@QueryGroup("payment")
object PaymentQueries {
    private const val RED_PACKET_PAGE = "com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyNotHookReceiveUI"

    /** Of the request that WeChat sends when the user taps a red packet: whether there is still something in it. Takes nothing. */
    object RedPacketAsked : MethodQuery(version = 1, {
        matcher {
            name = "onGYNetEnd"
            paramTypes("int", "java.lang.String", "org.json.JSONObject")
            usingEqStrings("MicroMsg.NetSceneReceiveLuckyMoney")
        }
    })

    /** Of the request behind the button that opens the red packet. */
    object RedPacketOpened : MethodQuery(version = 1, {
        matcher {
            name = "onGYNetEnd"
            paramTypes("int", "java.lang.String", "org.json.JSONObject")
            usingEqStrings("MicroMsg.NetSceneOpenLuckyMoney")
        }
    })

    /** Makes the first of the two requests for the red packets of people at WeCom, which have a server address of their own. */
    @DependsOn(RedPacketAsked::class)
    object NewUnionAsk : MethodQuery(version = 1, { context ->
        matcher {
            name = "<init>"
            declaredClass {
                superClass(context.ownerOf(RedPacketAsked))
                usingEqStrings("/cgi-bin/mmpay-bin/unionhb/receiveunionhb")
            }
        }
    })

    /** Makes the second one. */
    @DependsOn(RedPacketOpened::class)
    object NewUnionOpen : MethodQuery(version = 1, { context ->
        matcher {
            name = "<init>"
            declaredClass {
                superClass(context.ownerOf(RedPacketOpened))
                usingEqStrings("/cgi-bin/mmpay-bin/unionhb/openunionhb")
            }
        }
    })

    /** Of the request by which the page of a transfer asks how things are. */
    object TransferAsked : MethodQuery(version = 1, {
        matcher {
            name = "onGYNetEnd"
            paramTypes("int", "java.lang.String", "org.json.JSONObject")
            declaredClass { usingEqStrings("/cgi-bin/mmpay-bin/transferquery") }
        }
    })

    /** Of the request by which the receiver of a transfer takes it or sends it back. */
    object TransferAnswered : MethodQuery(version = 1, {
        matcher {
            name = "onGYNetEnd"
            paramTypes("int", "java.lang.String", "org.json.JSONObject")
            declaredClass { usingEqStrings("/cgi-bin/mmpay-bin/transferoperation") }
        }
    })

    /** Reads the details of a red packet from the server's answer, for all pages that show them. Anchored on the keys of that JSON. */
    object RedPacketDetails : MethodQuery(version = 1, {
        matcher {
            modifiers = Modifier.STATIC
            paramTypes("org.json.JSONObject")
            usingEqStrings("headTitle", "recNum", "recAmount", "totalNum", "totalAmount", "receiveTime")
        }
    })

    /** Writes when somebody took a share, in ms, for the list on the page with the details; only the time when it was today. */
    object RedPacketTime : MethodQuery(version = 1, {
        matcher {
            declaredClass { usingEqStrings("MicroMsg.LuckyMoneyUtil") }
            modifiers = Modifier.STATIC
            returnType = "java.lang.String"
            paramTypes("android.content.Context", "long")
            usingEqStrings("HH:mm")
        }
    })

    /**
     * The page with the button that opens a red packet. WeChat 8.0.81 has a newer one as well and chooses by a switch of its server; this
     * one works whatever the switch says. Its Intent names the red packet by "key_native_url", and it asks the server by itself.
     */
    object RedPacketPage : HostClass(RED_PACKET_PAGE)

    /** Gets the end of each request of that page, on the main thread. */
    object RedPacketPageEnd : HostMethod(RED_PACKET_PAGE, "boolean onSceneEnd(int, int, String, *)")

    /** The button, the only one there. */
    object RedPacketButton : HostField(RED_PACKET_PAGE, "android.widget.Button *")

    /** The page on which the user sends a red packet. Its Intent says for whom: "key_type" is 0 for one friend and 1 for several people. */
    object SendRedPacketPage : HostMethod("com.tencent.mm.plugin.luckymoney.ui.LuckyMoneyNewPrepareUI", "void onCreate(android.os.Bundle)")

    /** Connects WeChat Pay's keyboard with the field for the payment password, each time such a field gets ready. Gets the field. */
    object PasswordField : HostMethod("com.tenpay.android.wechat.MyKeyboardWindow", "void setUseEditTextEventMode(android.view.View)")

    /** What a key of that keyboard does to the field, by Android's code of the key. The field implements this interface. */
    object PasswordKey : HostMethod("com.tenpay.android.wechat.MyKeyboardWindow\$IMyKeyboardWindowActionEvent", "void onKeyboardActionWithCode(int)")

    /** Draws the balance on the page of WeChat's services. Gets the amount as text, without a currency. */
    object ServicesBalance : HostMethod("com.tencent.mm.plugin.wallet_core.ui.view.WcPayMoneyLoadingView", "void setMoney(String)")

    /** Fills one row of the wallet page. Gets the row as WeChat's server describes it, and the amount to draw in it, if any, as the text. */
    object WalletRow : HostMethod(
        "com.tencent.mm.plugin.mall.ui.MallWalletSectionCellView",
        "void *(*, org.json.JSONObject, boolean, String, boolean, *, *)",
    )

    /** Sets the text of a label on the pages of WeChat Pay that its native code describes, the one for choosing how to pay among them. */
    object PayLabel : HostMethod("com.tencent.kinda.framework.widget.base.MMKLabelView", "void setText(String)")

    /** Adds a part to a text with several styles on these pages. */
    object PayRichText : HostMethod("com.tencent.kinda.framework.widget.base.MMKRichText", "void appendText(String)")
}
