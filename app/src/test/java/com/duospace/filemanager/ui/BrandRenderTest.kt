package com.duospace.filemanager.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.AnimatedVectorDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duospace.filemanager.R
import com.duospace.filemanager.ui.components.DuoSpaceLogo
import com.duospace.filemanager.ui.theme.DuoSpaceTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

/** Renders the launcher icon, its themed silhouette and frames of the launch animation. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "xxhdpi")
class BrandRenderTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun save(name: String, bitmap: Bitmap) {
        val file = File("build/screens/$name.png").apply { parentFile?.mkdirs() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Adaptive icon as a launcher draws it: 108 units, circle mask of the 72-unit visible area. */
    private fun icon(foreground: Drawable, background: Int, fg: Int? = null): Bitmap {
        val px = 432
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.parseColor("#2B2B2B"))
        val clip = Path().apply { addCircle(px / 2f, px / 2f, px * 36f / 108f, Path.Direction.CW) }
        c.save()
        c.clipPath(clip)
        c.drawColor(background)
        foreground.setBounds(0, 0, px, px)
        if (fg != null) foreground.setTint(fg)
        foreground.draw(c)
        c.restore()
        return bmp
    }

    @Test fun launcherIcon() {
        save("brand_1_launcher", icon(context.getDrawable(R.drawable.ic_launcher_foreground)!!, Color.parseColor("#162C35")))
        save(
            "brand_2_themed",
            icon(context.getDrawable(R.drawable.ic_launcher_monochrome)!!.mutate(), Color.parseColor("#DDE6E3"), Color.parseColor("#2F4A52")),
        )
        val stat = context.getDrawable(R.drawable.ic_stat_duospace)!!
        val bmp = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
        Canvas(bmp).apply { drawColor(Color.parseColor("#303030")); stat.setBounds(0, 0, 192, 192); stat.draw(this) }
        save("brand_3_notification", bmp)
    }

    @Test fun launchAnimationFrames() {
        val avd = context.getDrawable(R.drawable.splash_logo_animated) as AnimatedVectorDrawable
        val px = 360
        val frames = listOf(0L, 120L, 240L, 380L, 560L, 860L)
        val strip = Bitmap.createBitmap(px * frames.size, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(strip)
        c.drawColor(Color.parseColor("#10222A"))
        avd.setBounds(0, 0, px, px)
        avd.start()
        var t = 0L
        val divider = Paint().apply { color = Color.parseColor("#33FFFFFF") }
        frames.forEachIndexed { i, at ->
            ShadowLooper.idleMainLooper(at - t, java.util.concurrent.TimeUnit.MILLISECONDS)
            t = at
            c.save()
            c.translate(i * px.toFloat(), 0f)
            avd.draw(c)
            c.restore()
            if (i > 0) c.drawRect(i * px.toFloat(), 0f, i * px + 2f, px.toFloat(), divider)
        }
        save("brand_4_launch_frames", strip)
    }

    @Test fun inAppLogo() {
        captureRoboImage("build/screens/brand_5_in_app.png") {
            Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                DuoSpaceTheme(darkTheme = true) {
                    Row(Modifier.background(MaterialTheme.colorScheme.background).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        DuoSpaceLogo(26.dp); DuoSpaceLogo(40.dp); DuoSpaceLogo(96.dp)
                    }
                }
                DuoSpaceTheme(darkTheme = false) {
                    Row(Modifier.background(MaterialTheme.colorScheme.background).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        DuoSpaceLogo(26.dp); DuoSpaceLogo(40.dp); DuoSpaceLogo(96.dp)
                    }
                }
            }
        }
    }
}
