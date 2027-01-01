package checks

object ApkContentRules {
    /** The banned libraries of docs/13 §2, plus the framework APIs, which must stay compileOnly. */
    val FORBIDDEN_CLASS_PREFIXES: List<String> = listOf(
        "Landroidx/", "Landroid/support/", "Lcom/google/android/material/",
        "Lkotlinx/",
        "Lokhttp3/", "Lokio/",
        "Lcom/google/gson/", "Lcom/squareup/moshi/", "Lcom/fasterxml/jackson/", "Lcom/google/protobuf/",
        "Lio/fastkv/",
        "Lcom/github/kyuubiran/ezxhelper/",
        "Lcom/highcapable/",
        "Lorg/lsposed/hiddenapibypass/",
        "Lde/robv/android/xposed/", "Lio/github/libxposed/api/",
    )

    val FORBIDDEN_ENTRY_PATTERNS: List<Regex> = listOf(
        Regex("^kotlin/"),
        Regex("\\.kotlin_module$"),
        Regex("\\.kotlin_builtins$"),
        Regex("^DebugProbesKt\\.bin$"),
        Regex("^META-INF/[^/]+\\.version$"),
        // Build reports of the KSP aggregation, not runtime resources.
        Regex("^(catalog\\.json|required-strings\\.txt)$"),
    )

    fun descriptorPrefixes(packagePrefixes: List<String>): List<String> =
        packagePrefixes.map { "L" + it.replace('.', '/') }

    fun violations(entryNames: List<String>, definedClasses: List<String>, hostPrefixes: List<String>): List<String> {
        val violations = mutableListOf<String>()
        for (prefix in FORBIDDEN_CLASS_PREFIXES + descriptorPrefixes(hostPrefixes)) {
            val hits = definedClasses.filter { it.startsWith(prefix) }
            if (hits.isNotEmpty()) violations += "${hits.size} class(es) under $prefix in the APK, e.g. ${hits.first()}"
        }
        for (name in entryNames) {
            if (FORBIDDEN_ENTRY_PATTERNS.any { it.containsMatchIn(name) }) violations += "Forbidden APK entry: $name"
        }
        return violations
    }

    /** R8 renames what only native code names, unless a rule keeps it. */
    fun missingNativeNames(classes: List<DexClass>): List<String> = EntryMetadata.NATIVE_NAMES.mapNotNull { (type, methods) ->
        val found = classes.find { it.name == "L${type.replace('.', '/')};" }
        val missing = methods - (found?.directMethods.orEmpty() + found?.virtualMethods.orEmpty()).toSet()
        if (missing.isEmpty()) null else "$type lacks $missing, which native code looks up"
    }

    /** R8 drops calls that it believes cannot be reached; the entries then load and fail inside WeChat. */
    fun missingFrameworkCalls(references: Set<String>): List<String> =
        (EntryMetadata.FRAMEWORK_CALLS - references).map { "The dex never calls $it, which a Hook backend needs" }

    /** Entry metadata files must match what [EntryMetadata] renders, and the classes they name must be in the dex. */
    fun entryViolations(
        entryNames: List<String>,
        textEntries: Map<String, String>,
        definedClasses: List<String>,
        scope: HostScopeSpec,
    ): List<String> {
        val violations = mutableListOf<String>()
        val present = entryNames.toSet()
        for ((path, expected) in EntryMetadata.apkFiles(scope)) {
            when {
                path !in present -> violations += "Missing entry metadata: $path"
                textEntries[path] != expected -> violations += "Entry metadata $path does not match app/host-scope.properties"
            }
        }
        for (path in EntryMetadata.INSTALLER_FILES - present) violations += "Missing for the Zygisk installation: $path"
        val buildId = textEntries[BuildId.ASSET]?.trim()
        if (BuildId.ASSET !in present || buildId.isNullOrEmpty()) violations += "Missing or empty ${BuildId.ASSET}"
        val defined = definedClasses.toSet()
        for (name in EntryMetadata.CLASSES) {
            if ("L${name.replace('.', '/')};" !in defined) violations += "Entry class missing from the dex: $name"
        }
        return violations
    }

    /** The merged manifest must declare the XP82 meta-data, with xposedscope pointing at the generated array. */
    fun manifestViolations(manifestXml: String): List<String> {
        val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val document = factory.newDocumentBuilder().parse(org.xml.sax.InputSource(manifestXml.reader()))
        val found = mutableMapOf<String, org.w3c.dom.Element>()
        val nodes = document.getElementsByTagName("meta-data")
        for (i in 0 until nodes.length) {
            val element = nodes.item(i) as org.w3c.dom.Element
            if (element.parentNode.nodeName != "application") continue
            found[element.getAttributeNS(ANDROID_NS, "name")] = element
        }
        return EntryMetadata.MANIFEST_META_DATA.mapNotNull { (name, expected) ->
            val (attribute, value) = expected
            val element = found[name] ?: return@mapNotNull "Manifest is missing meta-data $name"
            val actual = element.getAttributeNS(ANDROID_NS, attribute)
            if (actual == value) null else "Manifest meta-data $name has android:$attribute='$actual', expected '$value'"
        }
    }

    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
}
