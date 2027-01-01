package checks

import com.android.build.api.variant.BuiltArtifactsLoader
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.util.zip.ZipFile

abstract class CheckApkContentsTask : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val apkFolder: DirectoryProperty

    @get:Internal abstract val artifactsLoader: Property<BuiltArtifactsLoader>

    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val hostPrefixesFile: RegularFileProperty

    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val hostScopeFile: RegularFileProperty

    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val mergedManifest: RegularFileProperty

    @get:OutputFile abstract val marker: RegularFileProperty

    @TaskAction
    fun check() {
        val apk = singleApk(artifactsLoader.get(), apkFolder)
        val entryNames = mutableListOf<String>()
        val classes = mutableListOf<DexClass>()
        val references = mutableSetOf<String>()
        val textEntries = mutableMapOf<String, String>()
        val scope = EntryMetadata.parseHostScope(hostScopeFile.get().asFile.readText())
        val metadataPaths = EntryMetadata.apkFiles(scope).keys + BuildId.ASSET
        ZipFile(apk).use { zip ->
            for (entry in zip.entries()) {
                entryNames += entry.name
                if (entry.name in metadataPaths) {
                    textEntries[entry.name] = zip.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) }
                }
                if (DEX.matches(entry.name)) {
                    val dex = zip.getInputStream(entry).use { it.readBytes() }
                    classes += DexClasses.read(dex)
                    references += DexClasses.methodReferences(dex)
                }
            }
        }
        val hostPrefixes = BoundaryRules.parseHostPrefixes(hostPrefixesFile.get().asFile.readText())
        val names = classes.map { it.name }
        val violations = ApkContentRules.violations(entryNames, names, hostPrefixes) +
            ApkContentRules.missingNativeNames(classes) +
            ApkContentRules.missingFrameworkCalls(references) +
            ApkContentRules.entryViolations(entryNames, textEntries, names, scope) +
            ApkContentRules.manifestViolations(mergedManifest.get().asFile.readText())
        if (violations.isNotEmpty()) {
            throw GradleException("Forbidden contents in ${apk.name}:\n" + violations.joinToString("\n") { "  - $it" })
        }
        marker.get().asFile.apply { parentFile.mkdirs() }.writeText("ok\n")
    }

    private companion object {
        val DEX = Regex("^classes\\d*\\.dex$")
    }
}
