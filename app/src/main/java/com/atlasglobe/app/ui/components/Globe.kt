package com.atlasglobe.app.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.*

/** Globe filaire, dessiné en code (0 Mo d'image). rotation en radians. Blanc par défaut ; la couleur peut changer (vert quand le VPN est allumé). */
@Composable
fun GlobeCanvas(rotation: Float, size: Dp = 140.dp, modifier: Modifier = Modifier, color: Color = Color.White) {
    Canvas(modifier.size(size)) {
        val r = this.size.minDimension / 2f * 0.96f
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        val w = (this.size.minDimension / 140f).coerceAtLeast(1f) * 1.4f
        val tilt = 0.35f
        fun proj(lat: Float, lon: Float): Triple<Float, Float, Float> {
            val x = cos(lat) * sin(lon)
            val y0 = sin(lat)
            val z0 = cos(lat) * cos(lon)
            val y = y0 * cos(tilt) - z0 * sin(tilt)
            val z = y0 * sin(tilt) + z0 * cos(tilt)
            return Triple(c.x + x * r, c.y - y * r, z)
        }
        drawCircle(color, r, c, style = Stroke(w * 1.3f))
        val steps = 48
        // Méridiens
        for (i in 0 until 12) {
            val lon = rotation + i * (PI.toFloat() / 6f)
            val p = Path(); var pen = false
            for (s in 0..steps) {
                val lat = -PI.toFloat() / 2 + s * PI.toFloat() / steps
                val (x, y, z) = proj(lat, lon)
                if (z > 0) { if (pen) p.lineTo(x, y) else { p.moveTo(x, y); pen = true } } else pen = false
            }
            drawPath(p, color, style = Stroke(w))
        }
        // Parallèles
        for (j in -4..4) {
            val lat = j * (PI.toFloat() / 10f)
            val p = Path(); var pen = false
            for (s in 0..steps * 2) {
                val lon = s * (2f * PI.toFloat() / (steps * 2))
                val (x, y, z) = proj(lat, lon)
                if (z > 0) { if (pen) p.lineTo(x, y) else { p.moveTo(x, y); pen = true } } else pen = false
            }
            drawPath(p, color, style = Stroke(w))
        }
    }
}

/** Globe de points, plus moderne : les points de devant brillent, ceux de derrière s'estompent. Tourne lentement. */
@Composable
/** marks : (latitude°, longitude°) des pays où Atlas a un serveur ; ils sont dessinés plus gros et plus brillants sur le globe. */
fun DotGlobe(rotation: Float, size: Dp, color: Color, modifier: Modifier = Modifier, marks: List<Pair<Float, Float>> = emptyList()) {
    Canvas(modifier.size(size)) {
        val r = this.size.minDimension / 2f * 0.94f
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val dot = (this.size.minDimension / 300f).coerceAtLeast(1f) * 2.4f
        val tilt = 0.35f
        val twoPi = 2f * PI.toFloat()
        var lat = -80
        while (lat <= 80) {
            val la = lat * PI.toFloat() / 180f
            val n = max(6, (72f * cos(la)).roundToInt())
            for (k in 0 until n) {
                val lo = rotation + k * (twoPi / n)
                val x = cos(la) * sin(lo)
                val y0 = sin(la)
                val z0 = cos(la) * cos(lo)
                val y = y0 * cos(tilt) - z0 * sin(tilt)
                val z = y0 * sin(tilt) + z0 * cos(tilt)
                if (z > -0.2f) {
                    val depth = ((z + 0.2f) / 1.2f).coerceIn(0f, 1f)
                    drawCircle(
                        color = color.copy(alpha = (0.10f + 0.90f * depth).coerceIn(0.05f, 1f)),
                        radius = dot * (0.55f + 0.45f * depth),
                        center = Offset(cx + x * r, cy - y * r)
                    )
                }
            }
            lat += 10
        }
        marks.forEach { (latDeg, lonDeg) ->
            val la = latDeg * PI.toFloat() / 180f
            val lo = rotation + lonDeg * PI.toFloat() / 180f
            val x = cos(la) * sin(lo)
            val y0 = sin(la)
            val z0 = cos(la) * cos(lo)
            val y = y0 * cos(tilt) - z0 * sin(tilt)
            val z = y0 * sin(tilt) + z0 * cos(tilt)
            if (z > 0f) {
                val p = Offset(cx + x * r, cy - y * r)
                drawCircle(color.copy(alpha = 0.22f), dot * 4.4f, p)
                drawCircle(color, dot * 1.9f, p)
            }
        }
    }
}

@Composable
fun rememberGlobeRotation(durationMs: Int = 12000): State<Float> {
    val t = rememberInfiniteTransition(label = "globe")
    return t.animateFloat(
        0f, 2f * PI.toFloat(),
        infiniteRepeatable(tween(durationMs, easing = LinearEasing)), label = "rot"
    )
}

@Composable
fun SpinningGlobe(size: Dp = 140.dp, modifier: Modifier = Modifier, color: Color = Color.White) {
    val rot by rememberGlobeRotation()
    GlobeCanvas(rot, size, modifier, color)
}
