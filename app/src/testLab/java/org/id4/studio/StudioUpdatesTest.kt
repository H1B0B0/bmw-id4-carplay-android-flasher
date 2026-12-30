// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.net.ConnectivityManager
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.google.android.material.bottomnavigation.BottomNavigationView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StudioUpdatesTest {
    @Test fun profileAboutUsesTheInstalledChannelAndChecksOnlyOnRequest() =
        withAbout("0.1.0-beta.6-lab", 100006L) { activity, content ->
            val label = activity.getString(R.string.check)
            if (activity.packageName == Updates.Channel.LAB.id) {
                assertTrue(content().any { it.text == "0.1.0-beta.6-lab" })
                assertTrue(content().any { it.text == activity.getString(R.string.lab_privacy) })
                assertTrue(content().any { it.text == activity.getString(R.string.optional) })
                assertNull(shadowOf(activity).nextStartedActivity)

                val check = content().single { it.isClickable && it.text == label }
                check.performClick()
                assertTrue(content().any { it.text == activity.getString(R.string.waiting) })
                val offline = activity.getString(R.string.offline)
                repeat(200) {
                    shadowOf(Looper.getMainLooper()).idle()
                    if (content().any { it.text == offline }) return@withAbout
                    Thread.sleep(10)
                }
                fail("Manual check did not report the unavailable network")
            } else {
                assertEquals("org.id4.studio.bench", activity.packageName)
                assertTrue(content().any { it.text == "0.1.0-beta.6-lab\n" + activity.getString(R.string.lab_channel) })
                assertFalse(content().any { it.text == label || it.text == activity.getString(R.string.updates) })
                assertNull(shadowOf(activity).nextStartedActivity)
            }
        }

    @Test fun legacyLabVersionRemainsOutsideTheUpdateChannel() =
        withAbout("0.1.0-beta.4-lab", 100004L) { activity, content ->
            val unavailable = activity.getString(R.string.lab_channel)
            assertTrue(content().any { it.text == "0.1.0-beta.4-lab\n$unavailable" })
            assertFalse(content().any { it.text == activity.getString(R.string.check) })
        }

    private fun withAbout(
        name: String,
        code: Long,
        verify: (ProfileActivity, () -> Sequence<TextView>) -> Unit
    ) {
        val controller = Robolectric.buildActivity(ProfileActivity::class.java).setup()
        try {
            val activity = controller.get()
            val installed = shadowOf(activity.packageManager).getInternalMutablePackageInfo(activity.packageName)
            installed.versionName = name
            installed.setLongVersionCode(code)
            shadowOf(activity.getSystemService(ConnectivityManager::class.java)).setActiveNetworkInfo(null)

            val root = activity.window.decorView
            views(root).filterIsInstance<BottomNavigationView>().single().selectedItemId = 3
            verify(activity) { views(root).filterIsInstance<TextView>() }
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private fun views(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) yieldAll(views(view.getChildAt(index)))
        }
    }
}
