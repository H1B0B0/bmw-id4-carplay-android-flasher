// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr-w390dp-h844dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BenchScreenTest {
    companion object {
        @JvmStatic @org.junit.BeforeClass fun loadHostFileSystems() = SurfaceTest.loadHostFileSystems()
    }

    @Test fun frenchClassicBench() {
        val controller = Robolectric.buildActivity(ProfileActivity::class.java).setup()
        try {
            val screen = controller.get()
            val root = screen.findViewById<View>(android.R.id.content)
            fun texts(view: View): List<TextView> = when (view) {
                is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
                is TextView -> listOf(view)
                else -> emptyList()
            }
            fun find(id: Int) = texts(root).firstOrNull { it.text.toString() == screen.getString(id) }
            fun tap(id: Int) = assertTrue(requireNotNull(find(id)).performClick())
            fun await(id: Int) {
                repeat(400) {
                    shadowOf(Looper.getMainLooper()).idle()
                    if (find(id) != null) return
                    Thread.sleep(10)
                }
                fail(screen.getString(id))
            }
            fun render(name: String) {
                val w = 390
                val h = 844
                shadowOf(Looper.getMainLooper()).idle()
                root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
                root.layout(0, 0, w, h)
                val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(image)
                canvas.drawColor(screen.getColor(R.color.background))
                root.draw(canvas)
                assertTrue((0 until h step 5).map { image.getPixel(w/2, it) }.distinct().size > 8)
                System.getenv("NBT_PREVIEWS")?.let { dir ->
                    File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
            }
            render("Accueil")
            tap(R.string.quick_link)
            await(R.string.no_adapter)
            assertNotNull(find(R.string.link_local))
            tap(R.string.home)
            tap(R.string.enter_version)
            texts(root).filterIsInstance<EditText>().single().setText("NBT_A12345Z")
            tap(R.string.review_profile)
            assertNotNull(find(R.string.profile_classic))
            render("Profil-NBT")
            tap(R.string.bench_open)
            val toggle = find(R.string.add_carplay) as android.widget.CompoundButton
            toggle.performClick()
            assertTrue(toggle.isChecked)
            tap(R.string.bench_run)
            await(R.string.bench_success)
            render("Simulation-NBT")
        } finally { controller.pause().stop().destroy() }
    }
}
