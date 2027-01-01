package me.dartcv.nuke.generated.index

import me.dartcv.nuke.runtime.annotation.GeneratedIndex

/** A compiled index on the fixtures' library classpath, as :app sees those of its dependencies. */
@GeneratedIndex(
    module = "library",
    registry = "fixture.library.GeneratedFeatures",
    features = ["misc.library"],
    strings = ["feature_misc_library_desc", "feature_misc_library_title"],
    catalog = [
        "{\"id\":\"misc.library\",\"module\":\"library\",\"category\":\"OTHER\",\"stage\":\"EARLY\"," +
            "\"process\":[\"MAIN\"],\"hotToggle\":false,\"defaultEnabled\":false,\"options\":[]}",
    ],
    queryRegistry = "fixture.library.GeneratedQueries",
    queries = ["lib.Base", "lib.Derived", "lib.Extra", "lib.Unused"],
    uses = ["lib.Derived>lib.Base", "misc.library>lib.Derived", "misc.library?lib.Extra"],
)
class FixtureLibraryIndex private constructor()
