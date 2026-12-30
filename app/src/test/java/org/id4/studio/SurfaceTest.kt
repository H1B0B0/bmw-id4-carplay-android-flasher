package org.id4.studio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.Base64
import android.view.View
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SurfaceTest {
    companion object {
        @JvmStatic @org.junit.BeforeClass fun loadHostFileSystems() {
            // The JDK discovers host file systems while Robolectric copies its native fonts.
            // Use the host loader for that discovery so SSHD's provider types have one identity.
            val thread = Thread.currentThread()
            val sandbox = thread.contextClassLoader
            try {
                thread.contextClassLoader = ClassLoader.getSystemClassLoader()
                java.nio.file.spi.FileSystemProvider.installedProviders()
            } finally { thread.contextClassLoader = sandbox }
        }
    }

    @Test @Config(qualifiers = "fr-w390dp-h844dp-mdpi") fun frenchLaunch() = render(390,844)
    @Test @Config(qualifiers = "en-w320dp-h640dp-night-mdpi") fun smallDarkLaunch() = render(320,640)
    @Test @Config(qualifiers = "fr-w392dp-h860dp-mdpi") fun androidAutoCatalog() = render(392,860)
    private fun render(w: Int,h: Int) {
        val screen = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val view = screen.findViewById<View>(android.R.id.content)
        if (w == 392) {
            fun texts(v: View): List<android.widget.TextView> = when(v) {
                is android.view.ViewGroup -> (0 until v.childCount).flatMap { texts(v.getChildAt(it)) }
                is android.widget.TextView -> listOf(v)
                else -> emptyList()
            }
            fun find(id: Int) = texts(view).firstOrNull { it.text.toString() == screen.getString(id) }
            requireNotNull(find(R.string.archive)).performClick()
            for (i in 0 until 200) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                if (find(R.string.add_carplay) != null) break
                Thread.sleep(10)
            }
            assertNotNull(find(R.string.add_carplay))
            assertNotNull(find(R.string.required))
        }
        view.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
        view.layout(0,0,w,h)
        val image = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        canvas.drawColor(screen.getColor(R.color.background))
        view.draw(canvas)
        assertTrue((0 until h step 5).map { image.getPixel(w/2,it) }.distinct().size > 8)
        if (System.getenv("ID4_RENDER") == "1") {
            val stream = java.io.ByteArrayOutputStream()
            image.compress(Bitmap.CompressFormat.PNG,100,stream)
            val chunks = Base64.encodeToString(stream.toByteArray(),Base64.NO_WRAP).chunked(2400)
            chunks.forEachIndexed { index, text -> println("ID4PREVIEW-$w-$index $text") }
        }
    }
}
