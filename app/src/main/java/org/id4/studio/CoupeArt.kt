package org.id4.studio

import android.content.Context
import android.graphics.*
import android.view.View
import androidx.core.graphics.PathParser

/** Original illustration. No connection or model information is inferred here. */
internal class CoupeArt(context: Context) : View(context) {
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val paths = mutableMapOf<String, Path>()
    private fun Canvas.path(d: String, color: Int, line: Float = 0f, gradient: Shader? = null) {
        pen.style = if (line > 0) Paint.Style.STROKE else Paint.Style.FILL
        pen.strokeWidth = line
        pen.color = color
        pen.shader = gradient
        drawPath(paths.getOrPut(d) { requireNotNull(PathParser.createPathFromPathData(d)) }, pen)
        pen.shader = null
    }


    override fun onDraw(c: Canvas) {
        val scale = minOf(width / 340f, height / 120f)
        if (scale <= 0f) return
        c.save()
        c.translate((width - scale * 340f) / 2, (height - scale * 120f) / 2)
        c.scale(scale, scale)

        pen.style = Paint.Style.FILL
        pen.shader = RadialGradient(186f,65f,155f,0x444AD9C6,0x000B2131,Shader.TileMode.CLAMP)
        c.drawRect(-60f,0f,400f,120f,pen)
        pen.shader = null
        pen.color = 0x287DDACB
        pen.style = Paint.Style.STROKE
        pen.strokeWidth = 0.6f
        for (i in 0..4) c.drawOval(76f-i*17,4f-i*17,262f+i*17,190f+i*17,pen)
        for (i in -10..10) c.drawLine(170f+i*17,80f,170f+i*29,119f,pen)
        for (y in intArrayOf(81,85,91,100,113)) c.drawLine(-20f,y.toFloat(),360f,y.toFloat(),pen)
        pen.style = Paint.Style.FILL
        pen.color = 0x95001520.toInt()
        c.drawOval(24f,90f,324f,105f,pen)
        val shell = "M18 82 L23 67 L21 54 L56 49 Q69 45 102 29 Q114 23 153 23 Q187 22 207 35 L234 51 Q273 54 300 61 L316 70 L321 85 L317 91 L290 93 Q291 66 266 65 Q242 65 241 93 L102 93 Q100 65 77 65 Q53 65 52 92 L25 89 Z"
        c.path(shell, Color.WHITE, gradient = LinearGradient(0f,23f,0f,93f,
            intArrayOf(0xFFD8FCFF.toInt(),0xFF80A7BC.toInt(),0xFFE0F3F7.toInt(),0xFF7296AD.toInt(),0xFF214555.toInt(),0xFF5C929F.toInt()),
            floatArrayOf(0f,0.3f,0.50f,0.56f,0.85f,1f), Shader.TileMode.CLAMP))
        c.path(shell,0xFFBAFBFE.toInt(),0.8f)
        c.path("M77 50 L109 32 Q121 27 149 27 L169 27 Q188 27 205 38 L224 51 Z",0xFF0B2433.toInt())
        c.path("M96 48 L118 34 L146 30 L120 48 Z M170 29 L181 30 L160 48 H150 Z",0xFF244456.toInt())
        c.path("M145 27 L141 51",0xFF648393.toInt(),3f)
        c.path("M143 52 L134 70 L138 85 L219 85 L224 74 L219 54 M137 85 L110 84 L91 54",0xA512394B.toInt(),1f)
        c.path("M103 89 L216 84 L238 80 L225 89 Z M219 52 L211 46 L204 48 L206 54 Z",0xFF102E3E.toInt())
        c.path("M150 59 H161 M106 59 H115",0xFF193946.toInt(),1.7f)
        c.path("M23 56 L56 55 L47 61 L24 61 Z",0xFFFF7A65.toInt())
        c.path("M285 64 L307 65 L316 71 L298 70 Z",0xFFE7FFFB.toInt())
        c.path("M303 78 L318 76 L320 86 H306 Z M22 79 H40 L37 85 H21 Z",0xFF0C2232.toInt())
        c.path("M307 71 L334 73 L317 75 Z M107 92 H236",0xFF62FFE1.toInt(),1.3f)
        for (x in listOf(77f, 266f)) {
            c.save()
            c.translate(x,86f)
            fun disc(radius: Float, color: Int) {
                pen.style = Paint.Style.FILL
                pen.color = color
                c.drawCircle(0f,0f,radius,pen)
            }
            disc(21f,0xFF061620.toInt())
            disc(15f,0xFFA8CCD5.toInt())
            disc(13.5f,0xFF102C3D.toInt())
            repeat(8) {
                c.path("M-2 0 L-4 -13 L-1 -13 L2 0 Z",0xFF7495A4.toInt())
                c.rotate(45f)
            }
            disc(4.5f,0xFF0B2331.toInt())
            disc(2.5f,0xFF8BEFD9.toInt())
            c.restore()
        }
        c.restore()
    }
}
