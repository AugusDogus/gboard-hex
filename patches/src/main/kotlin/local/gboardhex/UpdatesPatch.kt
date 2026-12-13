package local.gboardhex

import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.patch.resourceXml

private const val UPDATER = "local.gboardhex.updater"
private object UpdateResources

@Suppress("unused")
val updatesPatch = resourcePatch(
    name = "Keyboard updates",
    description = "Adds opt-in self-updates to the Gboard Hex settings screen.",
) {
    compatibleWith(Compatibility(name = "Gboard", packageName = "com.google.android.inputmethod.latin"))
    dependsOn(attachServicePatch)

    execute {
        for (path in listOf("layout/hex_updates", "drawable/hex_action", "drawable/hex_panel",
                "drawable/hex_keyboard", "drawable/hex_sync", "drawable/hex_back")) {
            val file = get("res/$path.xml")
            file.parentFile.mkdirs()
            requireNotNull(UpdateResources::class.java.getResourceAsStream("/updates/$path.xml")).use { input ->
                file.outputStream().use { input.copyTo(it) }
            }
        }
        resourceXml("AndroidManifest.xml").use { manifest ->
            for (permission in listOf("REQUEST_INSTALL_PACKAGES", "UPDATE_PACKAGES_WITHOUT_USER_ACTION")) {
                manifest.root.appendChild("uses-permission") {
                    setAttribute("android:name", "android.permission.$permission")
                }
            }
            val app = manifest.elements("application").first()
            app.appendChild("activity") {
                setAttribute("android:name", "$UPDATER.SettingsActivity")
                setAttribute("android:exported", "false")
                setAttribute("android:theme", "@android:style/Theme.Material.NoActionBar")
            }
            app.appendChild("service") {
                setAttribute("android:name", "$UPDATER.UpdateJob")
                setAttribute("android:permission", "android.permission.BIND_JOB_SERVICE")
                setAttribute("android:exported", "true")
            }
            app.appendChild("receiver") {
                setAttribute("android:name", "$UPDATER.InstallResult")
                setAttribute("android:exported", "false")
                appendChild("intent-filter") {
                    appendChild("action") { setAttribute("android:name", "android.intent.action.MY_PACKAGE_REPLACED") }
                }
            }
        }
        for (layout in listOf("settings", "settings_legacy")) {
            resourceXml("res/xml/$layout.xml").use { xml ->
                val anchor = xml.elementByAttribute(
                    "android:fragment",
                    "com.google.android.apps.inputmethod.libs.theme.listing.ThemeListingFragment",
                )
                requireNotNull(anchor.parent).insertChild(anchor.index + 1, anchor.tag) {
                    setAttribute("android:title", "Keyboard updates")
                    setAttribute("android:key", "gboard_hex_updates")
                    setAttribute("android:icon", "@drawable/hex_sync")
                    setAttribute("android:persistent", "false")
                    appendChild("intent") {
                        setAttribute("android:action", "android.intent.action.VIEW")
                        setAttribute("android:targetPackage", "com.google.android.inputmethod.latin.hexengine")
                        setAttribute("android:targetClass", "$UPDATER.SettingsActivity")
                    }
                }
            }
        }
    }
}
