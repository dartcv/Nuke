# Installs this APK as a Zygisk module (docs/04 section 8). The root manager's installer runs it after setting ZIPFILE,
# MODPATH, ARCH, API and BOOTMODE; native/zygisk/src/payload.rs reads the files that it puts into MODPATH.
SKIPUNZIP=1

[ "$BOOTMODE" = true ] || abort "! Install it in the root manager's app, not in recovery"
[ "$API" -ge 27 ] || abort "! Android 8.1 or later is required"
[ "$ARCH" = arm64 ] || abort "! Only arm64 is supported, not $ARCH"

# extract <entry of the APK> <path in the module's folder>
extract() {
  mkdir -p "$MODPATH/${2%/*}"
  unzip -p "$ZIPFILE" "$1" > "$MODPATH/$2" && [ -s "$MODPATH/$2" ] || abort "! Cannot extract $1"
}

unzip -p "$ZIPFILE" module.prop > "$MODPATH/module.prop" || abort "! Cannot extract module.prop"
extract zygisk/arm64-v8a zygisk/arm64-v8a.so
extract lib/arm64-v8a/libdexkit.so natives/libdexkit.so
for dex in $(unzip -l "$ZIPFILE" | awk '{ print $NF }' | grep -E '^classes[0-9]*\.dex$'); do
  extract "$dex" "payload/$dex"
done
[ -s "$MODPATH/payload/classes.dex" ] || abort "! The APK has no code"
# Resources and the settings page.
cp "$ZIPFILE" "$MODPATH/payload/module.apk" || abort "! Cannot copy the APK"

set_perm_recursive "$MODPATH" 0 0 0755 0644

ui_print "- Enable Zygisk and make sure that WeChat is not on the deny list"
ui_print "- If LSPosed loads Nuke too, only one of the two will run"
ui_print "- Restart the device"
