package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.DependsOn
import me.dartcv.nuke.runtime.annotation.QueryGroup
import java.lang.reflect.Modifier

/** The menu behind the plus sign on the main screen. */
@QueryGroup("plus_menu")
object PlusMenuQueries {
    /** The class that all menus of this kind extend, by the name it reports for itself. */
    private const val MENU = "com/tencent/mm/ui/tools/SubMenuHelperBase"

    /** Android tells the menu which place was tapped. Its class is the menu. Anchored on the tag it logs with. */
    object Tap : MethodQuery(version = 1, {
        matcher {
            name = "onItemClick"
            usingStrings("MicroMsg.PlusSubMenuHelper")
        }
    })

    /** Opens the menu with the entries that were set before. All menus of this kind have it from the class that they extend. */
    object Show : MethodQuery(version = 1, {
        matcher {
            declaredClass { usingStrings(MENU) }
            returnType = "boolean"
            paramTypes("int")
        }
    })

    /** Closes the menu, as its key does. */
    object Hide : MethodQuery(version = 1, {
        matcher {
            declaredClass { usingStrings(MENU) }
            returnType = "void"
            paramCount = 0
            addCaller { name = "onKey"; usingStrings(MENU) }
        }
    })

    /** Makes one of WeChat's own entries from its number. Its result is what an entry shows: number, title, a text that is not used, picture, color. */
    @DependsOn(Tap::class)
    object OwnEntry : MethodQuery(version = 1, { context ->
        matcher {
            declaredClass = context.ownerOf(Tap)
            modifiers = Modifier.STATIC
            paramTypes("int")
        }
    })

    /** What the menu has in its list, made from what an entry shows. */
    @DependsOn(OwnEntry::class)
    object NewItem : MethodQuery(version = 1, { context ->
        matcher {
            name = "<init>"
            paramTypes(context.returnTypeOf(OwnEntry))
        }
    })
}
