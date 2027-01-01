-repackageclasses 'nk'
-allowaccessmodification
# No -dontwarn for the framework APIs: R8 has to see them (:app has them as compileOnly), and must fail when it does not.

# Loader entries are named by the entry metadata; the profile is loaded by name from :core:loader.
-keep class me.dartcv.nuke.loader.xposed82.Xposed82Entry { <init>(); public *; }
-keep class me.dartcv.nuke.loader.libxposed102.Libxposed102Entry { <init>(); public *; }
# Xposed82Entry calls it by name from another class loader.
-keep class me.dartcv.nuke.assembly.Activation { public static void report(java.lang.String); }
# native/zygisk/src/jni.rs has these names and signatures.
-keep class me.dartcv.nuke.loader.zygisk.ZygiskEntry { public static java.lang.String bootstrap(java.lang.String, java.lang.String); }
-keep class me.dartcv.nuke.backend.lsplant.JniLsplantDriver { native <methods>; }
-keep class me.dartcv.nuke.backend.lsplant.LsplantBridge { public java.lang.Object invoke(java.lang.Object[]); }
-keep class me.dartcv.nuke.assembly.ApplicationLoaderProfile { <init>(); }
# Called by the frameworks alone.
-keep class me.dartcv.nuke.backend.xposed82.FrameworkXposed82Driver$MethodHook { *; }
-keep class me.dartcv.nuke.backend.libxposed102.Libxposed102Backend$Hooker { *; }
# native/guard/src/jni.rs exports the method under this name.
-keep class me.dartcv.nuke.loader.SignatureGuard { native <methods>; }
# So does native/risk/src/jni.rs.
-keep class me.dartcv.nuke.assembly.DeviceCheck { native <methods>; }

# Stack traces can be read again with the build's mapping (docs/13 section 3); the names of the source files stay out.
-keepattributes LineNumberTable,SourceFile
-renamesourcefileattribute nk
-assumenosideeffects class me.dartcv.nuke.runtime.log.Log { void v(...); void d(...); }
