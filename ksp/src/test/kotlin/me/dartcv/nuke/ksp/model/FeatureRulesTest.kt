package me.dartcv.nuke.ksp.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FeatureRulesTest {
    private val ok = Shape(ShapeKind.OBJECT, false, false, false, false, true, true)

    @Test fun objectsAndNoArgClassesPass() {
        assertNull(FeatureRules.shapeError(ok))
        assertNull(FeatureRules.shapeError(ok.copy(kind = ShapeKind.CLASS)))
    }

    @Test fun firstViolationWins() {
        assertEquals("must be an object or a class", FeatureRules.shapeError(ok.copy(kind = ShapeKind.OTHER, isHidden = true)))
        assertEquals("must not be private or protected", FeatureRules.shapeError(ok.copy(isHidden = true, isAbstract = true)))
        assertEquals("must not be abstract", FeatureRules.shapeError(ok.copy(kind = ShapeKind.CLASS, isAbstract = true)))
        assertEquals("must not be inner", FeatureRules.shapeError(ok.copy(kind = ShapeKind.CLASS, isInner = true)))
        assertEquals("must not be generic", FeatureRules.shapeError(ok.copy(kind = ShapeKind.CLASS, isGeneric = true)))
        assertEquals("must have a no-argument constructor", FeatureRules.shapeError(ok.copy(kind = ShapeKind.CLASS, hasNoArgConstructor = false)))
        assertEquals("must implement FeatureEntry", FeatureRules.shapeError(ok.copy(implementsEntry = false)))
    }

    @Test fun duplicateOptionKeysNameBothProperties() = assertEquals(
        listOf("option key \"url_count\" is used by urlCount, URLCount"),
        FeatureRules.duplicateOptionKeys(
            listOf(OptionModel("urlCount", "url_count", "INT", emptyList()), OptionModel("URLCount", "url_count", "INT", emptyList())),
        ),
    )

    @Test fun stringsCoverFeatureOptionsAndValues() {
        val f = FeatureModel(
            "chat.x", "a.X", true, "CHAT", "EARLY", listOf("MAIN"), false, false,
            listOf(OptionModel("mode", "mode", "ENUM", listOf("ON")), OptionModel("on", "on", "BOOL", emptyList())),
        )
        assertEquals(
            listOf(
                "feature_chat_x_title", "feature_chat_x_desc", "option_chat_x_mode_title", "option_chat_x_mode_desc",
                "option_chat_x_mode_on", "option_chat_x_on_title", "option_chat_x_on_desc",
            ),
            FeatureRules.strings(f),
        )
    }
}
