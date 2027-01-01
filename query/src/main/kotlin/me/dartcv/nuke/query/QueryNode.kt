package me.dartcv.nuke.query

/** A query as the generated catalog lists it: [dependsOn] holds the ids named in its @DependsOn. */
class QueryNode(val id: String, val query: Query, val dependsOn: List<String>)

/** A result was requested that the requester's annotations do not declare. */
class UndeclaredQueryException(message: String) : IllegalStateException(message)
