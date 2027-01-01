package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.HostClass
import me.dartcv.nuke.query.HostField
import me.dartcv.nuke.query.HostMethod
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.DependsOn
import me.dartcv.nuke.runtime.annotation.QueryGroup

/** The nearby people pages, whose classes WeKit names directly. */
@QueryGroup("nearby")
object NearbyQueries {
    private const val PAGE = "com.tencent.mm.plugin.nearby.ui.NearbyFriendsUI"

    /** The page that lists the people near this phone in WeChat 8.0.81. */
    object Page : HostClass(PAGE)

    /** The people on the page, its only list; WeChat may put places among them. */
    object People : HostField(PAGE, "java.util.List *")

    /**
     * Handles a tap in the menu behind the page's button. Anchored on the page, whose own methods it calls to load the list
     * again; the listeners of other menus have nothing to do with that page. WeChat tells its items apart by their place.
     */
    object MenuClick : MethodQuery(version = 2, {
        matcher {
            name = "onMMMenuItemSelected"
            paramTypes("android.view.MenuItem", "int")
            addInvoke { declaredClass = PAGE }
        }
    })

    /**
     * Fills that menu. Its own code names neither the page nor a text, so it is known by who creates it: the tap on the
     * button makes this listener next to the one of [MenuClick].
     */
    @DependsOn(MenuClick::class)
    object CreateMenu : MethodQuery(version = 2, { ctx ->
        matcher {
            name = "onCreateMMMenu"
            paramCount = 1
            declaredClass {
                addMethod {
                    name = "<init>"
                    addCaller {
                        returnType = "boolean"
                        paramTypes("android.view.MenuItem")
                        addInvoke {
                            declaredClass = ctx.ownerOf(MenuClick)
                            name = "<init>"
                        }
                    }
                }
            }
        }
    })

    /** Called when the list is filled after its answer arrives. */
    object OnSceneEnd : HostMethod(
        PAGE,
        "void onSceneEnd(int, int, java.lang.String, com.tencent.mm.modelbase.o1)",
    )
}
