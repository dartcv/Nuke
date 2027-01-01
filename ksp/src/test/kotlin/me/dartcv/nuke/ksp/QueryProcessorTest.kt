package me.dartcv.nuke.ksp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class QueryProcessorTest {
    @get:Rule val tmp = TemporaryFolder()

    private val registryFile = "kotlin/me/dartcv/nuke/generated/query/GeneratedQueries.kt"

    private fun run(body: String) = KspHarness(tmp.root).run(
        mapOf(
            Fixtures.FEATURE_API, Fixtures.QUERY_API,
            "Q.kt" to "package fixture.q\nimport me.dartcv.nuke.feature.api.*\nimport me.dartcv.nuke.query.*\n" +
                "import me.dartcv.nuke.runtime.annotation.*\n" + body.trimIndent(),
        ),
        mapOf("nuke.module" to "query"),
    )

    private fun fails(message: String, body: String) {
        val r = run(body)
        assertFalse("expected: $message", r.ok)
        assertEquals(listOf(message), r.errors)
        assertTrue(r.files.isEmpty())
    }

    private fun feature(annotations: String, id: String = "chat.x") =
        "\n$annotations @Feature(id = \"$id\", category = Category.CHAT) object X : FeatureEntry { override fun FeatureScope.install() {} }\n"

    private val group = "@QueryGroup(\"m\") object G { object A : ClassQuery(1, {}); object B : MethodQuery(1, {}) }"

    @Test fun listsQueriesInDependencyOrder() {
        val r = run(
            """
            @QueryGroup("message") object Msg {
                @DependsOn(Repo::class, Zed::class) object Load : MethodQuery(1, {})
                @DependsOn(Zed::class) object Repo : ClassQuery(1, {})
                object Zed : ClassQuery(1, {})
                object Known : HostMethod("x", "void y()")
                const val ANCHOR = "a"
            }
            """,
        )
        assertTrue(r.errors.toString(), r.ok)
        val registry = r.files.getValue(registryFile)
        val nodes = registry.lines().map { it.trim() }.filter { it.startsWith("QueryNode(") }
        assertEquals(
            listOf(
                "QueryNode(\"message.Known\", fixture.q.Msg.Known, emptyList()),",
                "QueryNode(\"message.Zed\", fixture.q.Msg.Zed, emptyList()),",
                "QueryNode(\"message.Repo\", fixture.q.Msg.Repo, listOf(\"message.Zed\")),",
                "QueryNode(\"message.Load\", fixture.q.Msg.Load, listOf(\"message.Repo\", \"message.Zed\")),",
            ),
            nodes,
        )
        val index = r.files.getValue("kotlin/me/dartcv/nuke/generated/index/QueryIndex.kt")
        assertTrue(index, index.contains("registry = \"\"") && index.contains("\"message.Load>message.Repo\""))
        assertTrue(index, index.contains("queryRegistry = \"me.dartcv.nuke.generated.query.GeneratedQueries\""))
        assertFalse(r.files.keys.any { it.endsWith("GeneratedFeatures.kt") })
    }

    @Test fun featureRequirementsBecomeIds() {
        val r = run(group + feature("@Requires(queries = [G.B::class]) @Optional(queries = [G.A::class])"))
        assertTrue(r.errors.toString(), r.ok)
        val features = r.files.getValue("kotlin/me/dartcv/nuke/generated/query/GeneratedFeatures.kt")
        assertTrue(features, features.contains("requires = listOf(\"m.B\"),") && features.contains("optional = listOf(\"m.A\"),"))
        val index = r.files.getValue("kotlin/me/dartcv/nuke/generated/index/QueryIndex.kt")
        assertTrue(index, index.contains("\"chat.x>m.B\"") && index.contains("\"chat.x?m.A\""))
    }

    @Test fun groupNameFormat() = fails("@QueryGroup name \"Bad.Name\" must be lower snake case", "@QueryGroup(\"Bad.Name\") object G { object A : ClassQuery(1, {}) }")

    @Test fun groupMustBeAnAccessibleObject() {
        fails("@QueryGroup fixture.q.G must be an object that is not private", "@QueryGroup(\"m\") class G { object A : ClassQuery(1, {}) }")
        fails("@QueryGroup fixture.q.G must be an object that is not private", "@QueryGroup(\"m\") private object G { object A : ClassQuery(1, {}) }")
    }

    @Test fun membersMustBeQueries() {
        fails("fixture.q.G.H is not a query; a @QueryGroup may hold no other objects", "@QueryGroup(\"m\") object G { object H }")
        fails("Query fixture.q.G.H must not be private", "@QueryGroup(\"m\") object G { private object H : ClassQuery(1, {}) }")
        fails("Query fixture.q.G.low must be named in upper camel case", "@QueryGroup(\"m\") object G { object low : ClassQuery(1, {}) }")
    }

    @Test fun duplicateIdsFail() = fails(
        "Duplicate query id \"m.A\": fixture.q.G.A, fixture.q.H.A",
        "@QueryGroup(\"m\") object G { object A : ClassQuery(1, {}) }\n@QueryGroup(\"m\") object H { object A : ClassQuery(1, {}) }",
    )

    @Test fun dependencyMustBeAGroupedQuery() {
        fails("fixture.q.G.A: kotlin.String is not a query object", "@QueryGroup(\"m\") object G { @DependsOn(String::class) object A : ClassQuery(1, {}) }")
        fails(
            "fixture.q.G.A: fixture.q.Lone is not in a @QueryGroup object",
            "object Lone : ClassQuery(1, {})\n@QueryGroup(\"m\") object G { @DependsOn(Lone::class) object A : ClassQuery(1, {}) }",
        )
        fails("@DependsOn fixture.q.Lone is not a query in a @QueryGroup object", "$group\n@DependsOn(G.A::class) object Lone : ClassQuery(1, {})")
    }

    @Test fun cyclesAreWrittenOut() {
        fails(
            "Query dependency cycle: m.A -> m.C -> m.B -> m.A",
            """
            @QueryGroup("m") object G {
                @DependsOn(C::class) object A : ClassQuery(1, {})
                @DependsOn(A::class) object B : ClassQuery(1, {})
                @DependsOn(B::class) object C : ClassQuery(1, {})
            }
            """,
        )
        fails("Query dependency cycle: m.A -> m.A", "@QueryGroup(\"m\") object G { @DependsOn(A::class) object A : ClassQuery(1, {}) }")
    }

    @Test fun requirementRules() {
        fails("fixture.q.X: kotlin.String is not a query object", feature("@Requires(queries = [String::class])"))
        fails("fixture.q.X lists m.A as both required and optional", group + feature("@Requires(queries = [G.A::class]) @Optional(queries = [G.A::class])"))
        fails("fixture.q.X is a system feature and never locked; use @Optional", group + feature("@Requires(queries = [G.A::class])", "system.x"))
        fails("@Requires is only supported on a @Feature, @CapabilityHandler or @EventSource class", "$group\n@Requires(queries = [G.A::class]) class Y")
    }
}
