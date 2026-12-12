package dev.aura.music

import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.aura.music.ui.LauncherIcon
import dev.aura.music.ui.activeLauncherIcon
import dev.aura.music.ui.setLauncherIcon
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LauncherIconTest {
    @Test fun eachChoiceExposesOneLauncherEntryAndKeepsAndroidSharing() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName)
        val share = Intent(Intent.ACTION_SEND).setType("text/plain").setPackage(context.packageName)
        val previous = activeLauncherIcon(context)
        try {
            for (icon in LauncherIcon.entries) {
                setLauncherIcon(context, icon)
                assertEquals(icon, activeLauncherIcon(context))
                assertEquals(listOf(icon.component(context.packageName).className),
                    manager.queryIntentActivities(launcher, 0).map { it.activityInfo.name })
                assertEquals(MainActivity::class.java.name,
                    manager.resolveActivity(share, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.name)
            }
        } finally {
            setLauncherIcon(context, previous)
        }
    }
}
