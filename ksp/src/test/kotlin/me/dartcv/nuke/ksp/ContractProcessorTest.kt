package me.dartcv.nuke.ksp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ContractProcessorTest {
    @get:Rule val tmp = TemporaryFolder()

    private val packageDir = "kotlin/me/dartcv/nuke/generated/spec"

    private fun run(body: String) = KspHarness(tmp.root).run(
        mapOf("C.kt" to "package fixture.c\nimport me.dartcv.nuke.capability.*\n" + body.trimIndent()),
        mapOf("nuke.module" to "spec"),
    )

    private fun fails(message: String, body: String) {
        val r = run(body)
        assertFalse("expected: $message", r.ok)
        assertEquals(listOf(message), r.errors)
        assertTrue(r.files.isEmpty())
    }

    /** A capability whose request is Q, which [model] declares. */
    private fun with(model: String, id: String = "a.b") =
        "$model\n@CapabilitySpec(id = \"$id\", risk = Risk.READ, summary = \"S.\") object A : Capability<Q, Unit>"

    private fun field(declaration: String) = with("@Model data class Q($declaration)")

    @Test fun describesContracts() {
        val r = run(
            """
            @CapabilitySpec(id = "b.do_it", risk = Risk.WRITE, summary = "Costs ${'$'}5 \"now\".", audience = Audience.ADMIN, timeoutMs = 5)
            object B : Capability<B.In, Unit> { @Model data class In(@Doc("How \"many\"\n.") @Range(min = 1, max = 9) val n: Int = 1) }
            @CapabilitySpec(id = "a.b", risk = Risk.READ, summary = "S.") object A : Capability<Unit, B.In>
            @EventSpec(id = "a.happened", risk = Risk.READ, summary = "E.") object E : Event<B.In>
            """,
        )
        assertTrue(r.errors.toString(), r.ok)
        val text = r.files.getValue("$packageDir/GeneratedContracts.kt")
        assertTrue(text, text.indexOf("\"a.b\"") < text.indexOf("\"b.do_it\""))
        val schema = """{"type":"object","properties":{"n":{"type":"integer","minimum":1,"maximum":9,"description":"How \"many\"\n."}},"required":[],"additionalProperties":false}"""
        val empty = """{"type":"object","properties":{},"required":[],"additionalProperties":false}"""
        assertTrue(
            text,
            text.contains(
                "Contract(fixture.c.B, \"b.do_it\", Risk.WRITE, Audience.ADMIN, \"Costs \\$5 \\\"now\\\".\", 5L, GeneratedCodecs.B_In, Codecs.UNIT, " +
                    "${ModuleOutput.literal(schema)}, ${ModuleOutput.literal(empty)}),",
            ),
        )
        assertTrue(text, text.contains("EventContract(fixture.c.E, \"a.happened\", Risk.READ, \"E.\", GeneratedCodecs.B_In, ${ModuleOutput.literal(schema)}),"))
        val index = r.files.getValue("kotlin/me/dartcv/nuke/generated/index/SpecIndex.kt")
        assertTrue(index, index.contains("contractRegistry = \"me.dartcv.nuke.generated.spec.GeneratedContracts\""))
        assertTrue(index, index.contains("capabilities = [\"a.b\", \"b.do_it\"]") && index.contains("events = [\"a.happened\"]"))
        assertTrue(index, index.contains("strings = [\"cap_a_b_desc\", \"cap_a_b_title\", \"cap_b_do_it_desc\", \"cap_b_do_it_title\"]"))
    }

    @Test fun writesSchemasForEveryType() {
        val r = run(
            with(
                """
                enum class E { X, Y }
                @Model data class P(val a: Boolean)
                @Model sealed interface S { @Variant("one") data class One(val v: Long) : S; @Variant("two") data class Two(val `in`: String = "") : S }
                @Model data class Q(
                    @Size(min = 1) val s: String, @Pattern("^a${'$'}") val p: String?, val d: Double, val b: ByteArray, val e: E, val en: E?,
                    @Size(max = 2) val l: List<P>, @Size(1, 2) val m: Map<String, String?>, val pn: P? = null, val one: S, val o: org.json.JSONObject? = null,
                )
                """,
            ),
        )
        assertTrue(r.errors.toString(), r.ok)
        val p = """{"type":"object","properties":{"a":{"type":"boolean"}},"required":["a"],"additionalProperties":false}"""
        val one = """{"type":"object","properties":{"type":{"const":"one"},"v":{"type":"integer"}},"required":["type","v"],"additionalProperties":false}"""
        val two = """{"type":"object","properties":{"type":{"const":"two"},"in":{"type":"string"}},"required":["type"],"additionalProperties":false}"""
        val schema = """{"type":"object","properties":{"s":{"type":"string","minLength":1},"p":{"type":["string","null"],"pattern":"^a$"},""" +
            """"d":{"type":"number"},"b":{"type":"string","contentEncoding":"base64"},"e":{"type":"string","enum":["X","Y"]},""" +
            """"en":{"anyOf":[{"type":"string","enum":["X","Y"]},{"type":"null"}]},"l":{"type":"array","items":$p,"maxItems":2},""" +
            """"m":{"type":"object","additionalProperties":{"type":["string","null"]},"minProperties":1,"maxProperties":2},""" +
            """"pn":{"anyOf":[$p,{"type":"null"}]},"one":{"oneOf":[$one,$two]},"o":{"anyOf":[{"type":"object"},{"type":"null"}]}},"required":["s","d","b","e","l","m","one"],"additionalProperties":false}"""
        val text = r.files.getValue("$packageDir/GeneratedContracts.kt")
        assertTrue(text, text.contains(ModuleOutput.literal(schema)))
    }

    @Test fun sharesModelsAndKeepsOrderStable() {
        val body = """
            @Model data class Z(val a: P); @Model data class P(val v: Int)
            @CapabilitySpec(id = "a.b", risk = Risk.READ, summary = "S.") object A : Capability<Z, P>
        """
        val text = run(body).files.getValue("$packageDir/GeneratedCodecs.kt")
        assertEquals(1, Regex("val P: Codec").findAll(text).count())
        assertTrue("a codec is created after those it uses", text.indexOf("val P: Codec") < text.indexOf("val Z: Codec"))
        assertEquals(text, run(body).files.getValue("$packageDir/GeneratedCodecs.kt"))
    }

    @Test fun conversationsAreMarked() {
        val text = run(field("val p: me.dartcv.nuke.capability.model.Peer, val i: Int")).files.getValue("$packageDir/GeneratedContracts.kt")
        assertEquals(1, Regex("x-peer").findAll(text).count())
    }

    @Test fun intsHaveTheirBounds() {
        val text = run(field("val a: Int, @Range(min = 1) val b: Int")).files.getValue("$packageDir/GeneratedContracts.kt")
        val a = """"a":{"type":"integer","minimum":-2147483648,"maximum":2147483647}"""
        assertTrue(text, text.contains(ModuleOutput.literal(a).trim('"')))
        assertTrue(text, text.contains(ModuleOutput.literal(""""b":{"type":"integer","minimum":1,"maximum":2147483647}""").trim('"')))
    }

    @Test fun defaultsAreLeftToTheConstructor() {
        val text = run(field("val a: Int, val b: Int = 1, val c: Int = b + 1")).files.getValue("$packageDir/GeneratedCodecs.kt")
        for (call in listOf("0 -> fixture.c.Q(a = a())", "1 -> fixture.c.Q(a = a(), b = b())", "2 -> fixture.c.Q(a = a(), c = c())")) {
            assertTrue(text, text.contains(call.replace("a()", "r.required(\"a\", f0)").replace("b()", "r.required(\"b\", f1)").replace("c()", "r.required(\"c\", f2)")))
        }
        fails("fixture.c.Q: at most 4 properties may have defaults", field((1..5).joinToString { "val a$it: Int = 1" }))
    }

    @Test fun aVariantIsTaggedHoweverItIsFound() {
        val r = run(with("@Model @Variant(\"p\") data class P(val a: Int) : Q\n@Model sealed interface Q"))
        assertTrue(r.errors.toString(), r.ok)
        assertTrue(r.files.getValue("$packageDir/GeneratedCodecs.kt").contains("Codecs.constant(\"p\")"))
    }

    @Test fun rejectsWrongContracts() {
        val q = "@Model data class Q(val a: Int)"
        fails("fixture.c.A: id \"send\" must be lower snake case words joined by dots", with(q, "send"))
        fails("fixture.c.A: must be a public object that implements Capability", "@CapabilitySpec(id = \"a.b\", risk = Risk.READ, summary = \"S.\") object A")
        fails("fixture.c.A: must be a public object that implements Event", "@EventSpec(id = \"a.b\", risk = Risk.READ, summary = \"S.\") class A : Event<Unit>")
        fails("fixture.c.A: summary must not be blank", "@CapabilitySpec(id = \"a.b\", risk = Risk.READ, summary = \" \") object A : Capability<Unit, Unit>")
        fails("fixture.c.A: timeoutMs must be positive", "@CapabilitySpec(id = \"a.b\", risk = Risk.READ, summary = \"S\", timeoutMs = 0) object A : Capability<Unit, Unit>")
        fails("fixture.c.A: String is not a @Model class or Unit", "@CapabilitySpec(id = \"a.b\", risk = Risk.READ, summary = \"S\") object A : Capability<String, Unit>")
        val two = { a: String, b: String ->
            "@CapabilitySpec(id = \"$a\", risk = Risk.READ, summary = \"S\") object A : Capability<Unit, Unit>\n" +
                "@EventSpec(id = \"$b\", risk = Risk.READ, summary = \"S\") object B : Event<Unit>"
        }
        fails("Contract ids \"a.b\", \"a.b\" are the same or differ only in dots and underscores: fixture.c.A, fixture.c.B", two("a.b", "a.b"))
        fails("Contract ids \"a.b.c\", \"a.b_c\" are the same or differ only in dots and underscores: fixture.c.A, fixture.c.B", two("a.b.c", "a.b_c"))
    }

    @Test fun rejectsWrongModels() {
        fails("fixture.c.Q: a @Model must be a data class or a sealed interface", with("@Model class Q(val a: Int)"))
        fails("fixture.c.Q: must not be generic, private or protected", "@Model private data class Q(val a: Int)")
        fails("fixture.c.Q.a: type Short is not supported", field("val a: Short"))
        fails("fixture.c.Q.a: type Set is not supported", field("val a: Set<String>"))
        fails("fixture.c.Q.a: a map's keys must be String", field("val a: Map<Int, String>"))
        fails("fixture.c.Q.a: type P is not supported", with("data class P(val x: Int)\n@Model data class Q(val a: P)"))
        fails("fixture.c.Q.a: must not be private or protected", field("private val a: Int"))
        fails("fixture.c.Q.a: @Size does not apply to Int", field("@Size(1) val a: Int"))
        fails("fixture.c.Q.a: @Range does not apply to String", field("@Range(1) val a: String"))
        fails("fixture.c.Q.a: @Pattern does not apply to List", field("@Pattern(\"a\") val a: List<String>"))
        fails("fixture.c.Q.a: @Size needs 0 <= min <= max", field("@Size(2, 1) val a: String"))
        fails("fixture.c.Q.a: @Range needs min <= max", field("@Range(2, 1) val a: Long"))
        fails("fixture.c.Q.a: @Pattern is not a regular expression", field("@Pattern(\"(\") val a: String"))
        fails("Model cycle: fixture.c.P -> fixture.c.Q -> fixture.c.P", with("@Model data class P(val q: Q?)\n@Model data class Q(val ps: List<P>)"))
        fails("Models fixture.c.X.Y and fixture.c.X_Y need different names", "class X { @Model data class Y(val a: Int) }\n@Model data class X_Y(val a: Int)")
    }

    @Test fun rejectsWrongVariants() {
        fails("fixture.c.Q.X: needs @Variant", with("@Model sealed interface Q { data class X(val a: Int) : Q }"))
        fails("fixture.c.Q: variant \"x\" is used by fixture.c.Q.X, fixture.c.Q.Y", with("@Model sealed interface Q { @Variant(\"x\") data class X(val a: Int) : Q; @Variant(\"x\") data class Y(val a: Int) : Q }"))
        fails("fixture.c.Q.X: a variant must be a data class", with("@Model sealed interface Q { @Variant(\"x\") class X(val a: Int) : Q }"))
        fails("fixture.c.Q.X.type: a variant's field cannot be named type", with("@Model sealed interface Q { @Variant(\"x\") data class X(val type: Int) : Q }"))
        fails("fixture.c.Q: has no variants", with("@Model sealed interface Q"))
    }
}
