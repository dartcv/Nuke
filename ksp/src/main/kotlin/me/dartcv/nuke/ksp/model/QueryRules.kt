package me.dartcv.nuke.ksp.model

/** A query as the processor collected it; [dependsOn] holds query ids. */
data class QueryModel(val id: String, val className: String, val dependsOn: List<String>)

object QueryRules {
    private val GROUP = Regex("^[a-z][a-z0-9_]*$")
    private val NAME = Regex("^[A-Z][A-Za-z0-9]*$")

    fun isValidGroup(name: String): Boolean = GROUP.matches(name)

    /** Upper camel case also keeps query ids apart from feature ids. */
    fun isValidName(name: String): Boolean = NAME.matches(name)

    /** [queries] with upstream queries first, otherwise by id; or the first dependency cycle, its start repeated at the end. */
    fun order(queries: List<QueryModel>): Order {
        val byId = queries.associateBy { it.id }
        val done = LinkedHashMap<String, QueryModel>()
        val path = LinkedHashSet<String>()

        fun visit(query: QueryModel): List<String>? {
            if (query.id in done) return null
            if (!path.add(query.id)) return path.dropWhile { it != query.id } + query.id
            for (id in query.dependsOn) byId[id]?.let(::visit)?.let { return it }
            path -= query.id
            done[query.id] = query
            return null
        }

        for (query in queries.sortedBy { it.id }) visit(query)?.let { return Order(emptyList(), it) }
        return Order(done.values.toList(), null)
    }

    data class Order(val sorted: List<QueryModel>, val cycle: List<String>?)
}
