package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.FieldQuery
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.DependsOn
import me.dartcv.nuke.runtime.annotation.QueryGroup
import java.lang.reflect.Modifier

/**
 * The account that is logged in and its database. WeChat's kernel gives both away through static methods; their names are
 * obfuscated, but each checks first what it is about to return, and says what is missing.
 */
@QueryGroup("account")
object AccountQueries {
    /** Gives the account's part of the kernel; anchored on its check. */
    object Core : MethodQuery(version = 1, {
        matcher {
            modifiers = Modifier.STATIC
            usingEqStrings("mCoreAccount not initialized!")
        }
    })

    /** Whether somebody is logged in and the storages are open: the kernel's only such question that asks the account itself. */
    @DependsOn(Core::class)
    object IsReady : MethodQuery(version = 1, { context ->
        matcher {
            declaredClass = context.ownerOf(Core)
            modifiers = Modifier.STATIC
            returnType = "boolean"
            paramCount = 0
            addInvoke { declaredClass = context.returnTypeOf(Core); returnType = "boolean"; paramCount = 0 }
        }
    })

    /** What the login page shows of the account that was logged in last, as a map; known by its keys, one of which is the wxid. */
    object LoginInfo : MethodQuery(version = 1, {
        matcher {
            modifiers = Modifier.STATIC
            returnType = "java.util.Map"
            paramCount = 0
            usingEqStrings("login_weixin_username", "last_login_nick_name")
        }
    })

    /** Gives the storages of the account; anchored on its check. */
    object Storages : MethodQuery(version = 1, {
        matcher {
            modifiers = Modifier.STATIC
            usingEqStrings("mCoreStorage not initialized!")
        }
    })

    /** Runs a SELECT, with its arguments and a kind of cursor. The interface of WeChat's databases alone declares such a method. */
    object Select : MethodQuery(version = 1, {
        matcher {
            modifiers = Modifier.ABSTRACT
            returnType = "android.database.Cursor"
            paramTypes("java.lang.String", "java.lang.String[]", "int")
        }
    })

    /** The main database among the storages: the only one of the interface's type. */
    @DependsOn(Storages::class, Select::class)
    object Database : FieldQuery(version = 1, { context ->
        matcher {
            declaredClass = context.returnTypeOf(Storages)
            type = context.ownerOf(Select)
        }
    })
}
