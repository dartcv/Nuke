package me.dartcv.nuke.query.resolve

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class DescriptorsTest {
    @Test fun parsesClassMethodAndField() {
        assertEquals("a.b.C\$D", Descriptors.className("La/b/C\$D;"))
        assertEquals(MemberDescriptor("a.b.C", "m", listOf("java.lang.String", "int"), "void"), Descriptors.member("La/b/C;->m(Ljava/lang/String;I)V"))
        assertEquals(MemberDescriptor("a.b.C", "f", null, "boolean"), Descriptors.member("La/b/C;->f:Z"))
        assertEquals("<init>", Descriptors.member("La/b/C;-><init>()V").name)
    }

    @Test fun parsesArraysAndPrimitives() {
        assertEquals(
            listOf("[[I", "[Ljava.lang.String;", "long", "byte", "char", "short", "float", "double"),
            Descriptors.member("LC;->m([[I[Ljava/lang/String;JBCSFD)[J").parameters,
        )
        assertEquals("[J", Descriptors.member("LC;->m()[J").type)
        assertEquals("[La.B;", Descriptors.className("[La/B;"))
    }

    @Test fun rejectsMalformedDescriptors() {
        for (d in listOf("", "C", "LC", "I", "LC;->", "LC;->m", "LC;->m(", "LC;->m(I", "LC;->m()", "LC;->m(V)V", "LC;->m()VV", "LC;->f:", "LC;->:I", "LC;->m([)V", "L;")) {
            assertThrows(d, IllegalArgumentException::class.java) { if ("->" in d) Descriptors.member(d) else Descriptors.className(d) }
        }
    }
}
