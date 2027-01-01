package me.dartcv.nuke.runtime.hook

import org.junit.Assert.assertThrows
import org.junit.Test

class CallValidationTest {
    @Suppress("unused")
    class Target {
        fun greet(name: String): String = "hi $name"
        fun count(n: Int): Int = n
        fun touch() {}
    }

    private val greet = Target::class.java.getDeclaredMethod("greet", String::class.java)
    private val count = Target::class.java.getDeclaredMethod("count", Int::class.javaPrimitiveType)
    private val touch = Target::class.java.getDeclaredMethod("touch")
    private val ctor = Target::class.java.getDeclaredConstructor()

    @Test fun argumentCountMustMatch() {
        CallValidation.arguments(greet, arrayOf("a"))
        assertThrows(IllegalArgumentException::class.java) { CallValidation.arguments(greet, arrayOf()) }
    }

    @Test fun primitivesRejectNullAndOtherBoxes() {
        CallValidation.argument(count, 0, 3)
        assertThrows(IllegalArgumentException::class.java) { CallValidation.argument(count, 0, null) }
        assertThrows(IllegalArgumentException::class.java) { CallValidation.argument(count, 0, 3L) }
    }

    @Test fun referencesAcceptNullAndSubtypes() {
        CallValidation.argument(greet, 0, null)
        assertThrows(IllegalArgumentException::class.java) { CallValidation.argument(greet, 0, 1) }
    }

    @Test fun returnTypes() {
        CallValidation.returned(greet, "x")
        CallValidation.returned(greet, null)
        CallValidation.returned(count, 1)
        CallValidation.returned(touch, null)
        CallValidation.returned(ctor, null)
        assertThrows(IllegalArgumentException::class.java) { CallValidation.returned(count, null) }
        assertThrows(IllegalArgumentException::class.java) { CallValidation.returned(touch, "x") }
        assertThrows(IllegalArgumentException::class.java) { CallValidation.returned(ctor, Target()) }
    }
}
