package me.dartcv.nuke.loader

/** Tells whether the module's APK is the one this project signed (docs/04 section 9); native/guard does the work. */
object SignatureGuard {
    /**
     * Why the APK at [apkPath] must not run, or null when it may. Without its library the answer is a refusal, or removing
     * the library would be enough to pass. Only release builds contain it.
     */
    fun problem(apkPath: String): String? = try {
        System.loadLibrary("nuke_guard")
        verify(apkPath)
    } catch (e: LinkageError) {
        e.toString()
    }

    private external fun verify(apkPath: String): String?
}
