package me.dartcv.nuke.query.resolve

import me.dartcv.nuke.query.ClassQuery
import me.dartcv.nuke.query.FieldQuery
import me.dartcv.nuke.query.HostClass
import me.dartcv.nuke.query.HostField
import me.dartcv.nuke.query.HostMethod
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.query.MethodsQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.lang.reflect.Executable
import java.lang.reflect.Field
import java.lang.reflect.Method

class ResolverTest {
    private object AClass : ClassQuery(1, {})
    private object AMethod : MethodQuery(1, {})
    private object AField : FieldQuery(1, {})
    private object Methods : MethodsQuery(1, 1..3, {})

    @Suppress("unused")
    private open class Sample(val text: String, val flag: Boolean) : Comparable<Sample> {
        fun over(a: Int) = a
        fun over(a: Array<IntArray>) = a.size
        override fun compareTo(other: Sample) = 0
    }

    private val resolver = Resolver(javaClass.classLoader!!)
    private val owner = "L" + Sample::class.java.name.replace('.', '/') + ";"

    private fun fails(d: String, query: MethodQuery = AMethod) {
        assertThrows(d, ReflectiveOperationException::class.java) { resolver.resolve(query, listOf(d)) }
    }

    @Test fun resolvesEachKind() {
        assertEquals(listOf(Sample::class.java), resolver.resolve(AClass, listOf(owner)))
        assertEquals("text", (resolver.resolve(AField, listOf("$owner->text:Ljava/lang/String;")).single() as java.lang.reflect.Field).name)
        assertEquals(2, resolver.resolve(Methods, listOf("$owner->over(I)I", "$owner->over([[I)I")).size)
    }

    @Test fun fieldsCanBeReadAndWritten() {
        val sample = Sample("a", true)
        val known = object : HostField(Sample::class.java.name, "String text") {}
        for (query in listOf(AField, known)) {
            val field = resolver.resolve(query, listOf("$owner->text:Ljava/lang/String;")).single() as java.lang.reflect.Field
            field.set(sample, "b$query")
            assertEquals("b$query", field.get(sample))
        }
    }

    @Test fun resolvesMethodsByExactSignature() {
        val array = resolver.resolve(AMethod, listOf("$owner->over([[I)I")).single() as Method
        assertEquals(Array<IntArray>::class.java, array.parameterTypes.single())
        val bridge = resolver.resolve(AMethod, listOf("$owner->compareTo(Ljava/lang/Object;)I")).single() as Method
        assertEquals(true, bridge.isBridge)
        fails("$owner->over(I)J")
        fails("$owner->over(J)I")
        assertThrows(ReflectiveOperationException::class.java) { resolver.resolve(AField, listOf("$owner->text:I")) }
    }

    @Test fun resolvesConstructors() {
        assertEquals(
            Sample::class.java.getDeclaredConstructor(String::class.java, Boolean::class.javaPrimitiveType),
            resolver.resolve(AMethod, listOf("$owner-><init>(Ljava/lang/String;Z)V")).single(),
        )
    }

    @Test fun staticInitializerFails() = fails("$owner-><clinit>()V")

    @Test fun missingOrMalformedFails() {
        fails("Lno/Such;->m()V")
        fails("$owner->m(Lno/Such;)V")
        fails("nonsense")
        assertThrows(ReflectiveOperationException::class.java) { resolver.resolve(AClass, listOf("$owner->over(I)I")) }
    }

    private fun host(owner: String, signature: String) = object : HostMethod(owner, signature) {}
    private fun find(owner: String, signature: String) = resolver.resolve(host(owner, signature), emptyList()).single() as Executable
    private fun misses(owner: String, signature: String) {
        assertThrows(signature, ReflectiveOperationException::class.java) { find(owner, signature) }
    }

    @Test fun hostMethodFindsAndMisses() {
        val name = Sample::class.java.name
        assertEquals("over", find(name, "public int over(int[][])").name)
        find(name, "<init>(String, boolean)")
        misses(name, "int over(long)")
        misses(name, "private int over(int)")
        misses("no.Such", "void m()")
    }

    @Test fun hostMethodMatchesByShape() {
        val name = Sample::class.java.name
        assertEquals("getText", find(name, "String *()").name)
        assertEquals("isn't found among inherited methods", 0, resolver.candidates(host(name, "Class *()")).size)
        assertEquals("over", find(name, "* over(int)").name)
        assertEquals(2, resolver.candidates(host(name, "int over(*)")).size)
        assertEquals(2, resolver.candidates(host(name, "int over(...)")).size)
        misses(name, "int over(...)")
    }

    @Test fun aBridgeIsNoSecondMatch() {
        val name = Ordered::class.java.name
        assertEquals(2, Ordered::class.java.declaredMethods.count { it.name == "compareTo" })
        assertEquals(listOf(Ordered::class.java), (find(name, "int compareTo(*)") as Method).parameterTypes.toList())
        assertEquals("unless nothing else fits", true, (find(name, "int compareTo(Object)") as Method).isBridge)
    }

    private class Ordered : Comparable<Ordered> { override fun compareTo(other: Ordered) = 0 }

    @Suppress("unused")
    private open class Counted { @JvmField protected var modCount = 0 }
    @Suppress("unused")
    private class Sized : Counted() { private var size = 0; @Transient private var elementData = emptyArray<Any?>(); fun size() = size to elementData }

    @Test fun hostFieldsAndClasses() {
        fun field(declaration: String) = resolver.resolve(object : HostField(Sized::class.java.name, declaration) {}, emptyList()).single() as Field
        assertEquals("size", field("private int size").name)
        assertEquals("inherited", Counted::class.java, field("int modCount").declaringClass)
        assertEquals("elementData", field("transient Object[] *").name)
        for (lost in listOf("long size", "static int size", "* nope", "static final *")) {
            assertThrows(lost, ReflectiveOperationException::class.java) { field(lost) }
        }
        for (bad in listOf("", "size", "void size", "int size()", "int a b c")) {
            assertThrows(bad, IllegalArgumentException::class.java) { object : HostField("x.Y", bad) {} }
        }
        assertEquals(listOf(String::class.java), resolver.resolve(object : HostClass("java.lang.String") {}, emptyList()))
        assertThrows(ReflectiveOperationException::class.java) { resolver.resolve(object : HostClass("no.Such") {}, emptyList()) }
    }

    /** Calls link by name, parameters and return type. */
    @Test fun hostMethodComparesTheReturnType() = misses(Sample::class.java.name, "void over(int)")

    @Test fun hostMethodFindsInheritedMethods() {
        assertEquals(Collection::class.java, find("java.util.List", "java.util.stream.Stream stream()").declaringClass)
        assertEquals(java.util.AbstractCollection::class.java, find("java.util.ArrayList", "String toString()").declaringClass)
        assertEquals("an interface has Object's methods", Any::class.java, find("java.lang.Runnable", "String toString()").declaringClass)
    }

    @Test fun malformedSignaturesAreRefused() {
        for (bad in listOf("", "void m", "m()", "void m(int", "void m(int,)", "void m(int a)", "void m(void)", "int[ m()", "privat int m()", "void a.b()")) {
            assertThrows(bad, IllegalArgumentException::class.java) { host("x.Y", bad) }
        }
    }

    @Test fun theVersionFollowsTheSignature() {
        assertEquals(host("x.Y", "void m()").version, host("x.Y", "void m()").version)
        assertNotEquals(host("x.Y", "void m()").version, host("x.Y", "void m(int)").version)
        assertNotEquals(host("x.Y", "void m()").version, host("x.Z", "void m()").version)
    }

    @Test fun versionsStartAtOne() {
        assertThrows(IllegalArgumentException::class.java) { object : ClassQuery(0, {}) {} }
    }
}
