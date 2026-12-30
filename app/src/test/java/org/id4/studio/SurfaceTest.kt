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
    @Test @Config(qualifiers = "fr-w390dp-h844dp-mdpi") fun frenchLaunch() = render(390,844)
    @Test @Config(qualifiers = "en-w320dp-h640dp-night-mdpi") fun smallDarkLaunch() = render(320,640)
    private fun render(w: Int,h: Int) {
        val screen = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val view = screen.findViewById<View>(android.R.id.content)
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
