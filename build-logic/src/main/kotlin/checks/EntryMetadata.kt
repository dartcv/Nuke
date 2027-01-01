package checks

/** [excluded] are beginnings of the names of child processes that the module does not enter. */
data class HostScopeSpec(val packageName: String, val excluded: List<String>)

/** Renders the loader entry metadata from app/host-scope.properties, the single source of the host scope. */
object EntryMetadata {
    const val XP82_ENTRY = "me.dartcv.nuke.loader.xposed82.Xposed82Entry"
    const val API102_ENTRY = "me.dartcv.nuke.loader.libxposed102.Libxposed102Entry"
    const val ZYGISK_ENTRY = "me.dartcv.nuke.loader.zygisk.ZygiskEntry"
    const val ZYGISK_DRIVER = "me.dartcv.nuke.backend.lsplant.JniLsplantDriver"
    const val PROFILE = "me.dartcv.nuke.assembly.ApplicationLoaderProfile"

    /** Loaded by name, by a framework, the native library or :core:loader. */
    val CLASSES: List<String> = listOf(XP82_ENTRY, API102_ENTRY, ZYGISK_ENTRY, ZYGISK_DRIVER, PROFILE)

    /** Methods that the native libraries and LSPlant look up by name. */
    val NATIVE_NAMES: Map<String, List<String>> = mapOf(
        ZYGISK_ENTRY to listOf("bootstrap"),
        ZYGISK_DRIVER to listOf("nativeInitialize", "nativeHook", "nativeDeoptimize"),
        "me.dartcv.nuke.backend.lsplant.LsplantBridge" to listOf("invoke"),
        "me.dartcv.nuke.loader.SignatureGuard" to listOf("verify"),
    )

    /** What the backends cannot hook without, as [DexClasses.methodReferences] writes it. */
    val FRAMEWORK_CALLS: List<String> = listOf(
        "Lde/robv/android/xposed/XposedBridge;.hookMethod",
        "Lio/github/libxposed/api/XposedInterface\$HookBuilder;.intercept",
        "Lio/github/libxposed/api/XposedInterface\$HookHandle;.unhook",
    )

    /** No spaces: native/zygisk/src/scope.rs splits the same text at its commas. */
    private val PROCESS_PREFIX = Regex("[A-Za-z0-9_]+")

    fun parseHostScope(text: String): HostScopeSpec {
        val values = text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .associate { line ->
                val eq = line.indexOf('=')
                require(eq > 0) { "Malformed host scope line: $line" }
                line.substring(0, eq).trim() to line.substring(eq + 1).trim()
            }
        val unknown = values.keys - setOf("package", "excluded")
        require(unknown.isEmpty()) { "Unknown host scope keys: ${unknown.sorted()}" }
        val packageName = requireNotNull(values["package"]?.takeIf { it.isNotEmpty() }) { "Host scope is missing 'package'" }
        val excluded = requireNotNull(values["excluded"]) { "Host scope is missing 'excluded'" }.split(',')
        excluded.forEach { require(PROCESS_PREFIX.matches(it)) { "Not the beginning of a child process name: '$it'" } }
        return HostScopeSpec(packageName, excluded)
    }

    /** What a root manager needs to install the APK as a Zygisk module (docs/04 section 8). */
    val INSTALLER_FILES: List<String> = listOf(
        "module.prop", "customize.sh", "META-INF/com/google/android/update-binary", "META-INF/com/google/android/updater-script",
        "zygisk/arm64-v8a", "lib/arm64-v8a/libdexkit.so",
    )

    /** The module.prop in the root of the APK, which the root manager reads. */
    fun moduleProp(versionName: String, versionCode: String): String =
        "id=me.dartcv.nuke\nname=Nuke\nversion=$versionName\nversionCode=$versionCode\nauthor=dartcv\ndescription=Zygisk module for WeChat\n"

    /** XP82 manifest meta-data (docs/04 section 2): name to the expected android:value or android:resource. */
    val MANIFEST_META_DATA: Map<String, Pair<String, String>> = linkedMapOf(
        "xposedmodule" to ("value" to "true"),
        "xposedminversion" to ("value" to "82"),
        "xposeddescription" to ("value" to "@string/module_description"),
        "xposedscope" to ("resource" to "@array/xposed_scope"),
    )

    /** APK path to exact content. */
    fun apkFiles(scope: HostScopeSpec): Map<String, String> = linkedMapOf(
        "assets/xposed_init" to "$XP82_ENTRY\n",
        "META-INF/xposed/java_init.list" to "$API102_ENTRY\n",
        "META-INF/xposed/module.prop" to "minApiVersion=102\ntargetApiVersion=102\nstaticScope=true\nautoHotReload=false\n",
        "META-INF/xposed/scope.list" to "${scope.packageName}\n",
    )

    /**
     * values/xposed_scope.xml. An <array>, not a <string-array>: aapt2 compiles both to the same resource type and
     * getStringArray reads either, while checkStrings keeps <string-array> inside :i18n.
     */
    fun scopeResourceXml(scope: HostScopeSpec): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        append("<!-- Generated from app/host-scope.properties. -->\n")
        append("<resources>\n")
        append("    <array name=\"xposed_scope\">\n")
        append("        <item>${scope.packageName}</item>\n")
        append("    </array>\n")
        append("</resources>\n")
    }

    fun hostScopeKotlin(scope: HostScopeSpec): String = buildString {
        append("// Generated from app/host-scope.properties.\n")
        append("package me.dartcv.nuke.assembly\n\n")
        append("import me.dartcv.nuke.runtime.loader.HostScope\n\n")
        append("internal val HOST_SCOPE = HostScope(\"${scope.packageName}\", setOf(")
        append(scope.excluded.joinToString(", ") { "\"$it\"" })
        append("))\n")
    }
}
