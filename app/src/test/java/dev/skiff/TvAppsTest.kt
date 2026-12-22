package dev.skiff

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvAppsTest {
    private val split = "--8<--skiff--8<--"

    private val out = listOf(
        "package:org.videolan.vlc\npackage:com.nuvio.tv\n",
        "package:com.google.android.youtube.tv\npackage:com.android.vending\npackage:com.google.android.tvlauncher\n",
        "package:com.android.vending\n",
        "org.videolan.vlc/.StartActivity\ncom.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity\n",
        "org.videolan.vlc/.gui.MainActivity\ncom.nuvio.tv/com.nuvio.tv.MainActivity\n",
    ).joinToString("$split\n")

    @Test fun readsUserAndSystemAppsTheirStateAndIcons() {
        val apps = TvLink.parseApps(out).associateBy { it.pkg }
        assertEquals(5, apps.size)
        assertFalse(apps.getValue("org.videolan.vlc").system)
        assertTrue(apps.getValue("com.google.android.youtube.tv").system)
        assertTrue(apps.getValue("com.android.vending").disabled)
        assertFalse(apps.getValue("com.nuvio.tv").disabled)
        // The TV's own icon wins over a phone-style one.
        assertEquals("org.videolan.vlc/org.videolan.vlc.StartActivity", apps.getValue("org.videolan.vlc").launcher)
        assertEquals("com.nuvio.tv/com.nuvio.tv.MainActivity", apps.getValue("com.nuvio.tv").launcher)
        assertNull(apps.getValue("com.google.android.tvlauncher").launcher)
    }

    @Test fun anAppInBothListsIsAUserApp() {
        val apps = TvLink.parseApps("package:a.b\n$split\npackage:a.b\npackage:c.d\n$split\n$split\n$split\n")
        assertEquals(listOf("a.b" to false, "c.d" to true), apps.map { it.pkg to it.system })
    }

    @Test fun commandsQuoteThePackage() {
        val app = TvLink.TvApp("org.videolan.vlc", system = false, disabled = false, launcher = "org.videolan.vlc/org.videolan.vlc.StartActivity")
        assertEquals("am start -n 'org.videolan.vlc/org.videolan.vlc.StartActivity' -a android.intent.action.MAIN -f 0x10200000", TvLink.appCommand(app, TvLink.AppAction.OPEN))
        assertEquals("am force-stop 'org.videolan.vlc'", TvLink.appCommand(app, TvLink.AppAction.FORCE_STOP))
        assertEquals("pm clear 'org.videolan.vlc'", TvLink.appCommand(app, TvLink.AppAction.CLEAR_DATA))
        assertEquals("pm uninstall 'org.videolan.vlc'", TvLink.appCommand(app, TvLink.AppAction.UNINSTALL))
        assertEquals(
            "monkey -p 'x.y' -c android.intent.category.LEANBACK_LAUNCHER -c android.intent.category.LAUNCHER 1",
            TvLink.appCommand(app.copy(pkg = "x.y", launcher = null), TvLink.AppAction.OPEN),
        )
    }
}
