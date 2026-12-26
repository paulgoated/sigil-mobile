package io.github.rafaelvons.riff.ui

import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.view.View
import org.junit.rules.ExternalResource
import java.nio.ByteBuffer

/** Draws a view like a phone does, with blur and other effects that a plain Canvas doesn't have. */
internal fun drawn(view: View): Bitmap = ImageReader.newInstance(
    view.width, view.height, PixelFormat.RGBA_8888, 1, HardwareBuffer.USAGE_CPU_READ_OFTEN or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT,
).use { reader ->
    val node = RenderNode("root").apply { setPosition(0, 0, view.width, view.height) }
    view.draw(node.beginRecording())
    node.endRecording()
    val renderer = HardwareRenderer()
    renderer.setSurface(reader.surface)
    renderer.setContentRoot(node)
    renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
    val out = reader.acquireNextImage().use { image ->
        val plane = image.planes[0]
        Bitmap.createBitmap(plane.rowStride / plane.pixelStride, view.height, Bitmap.Config.ARGB_8888)
            .also { it.copyPixelsFromBuffer(plane.buffer) }
    }
    // Native code uses these on a thread of its own, so let go of them in order: drawing, renderer, then the surface.
    renderer.setContentRoot(null)
    renderer.stop()
    renderer.destroy()
    node.discardDisplayList()
    out
}

/**
 * For tests that draw. Robolectric's native code looks up Java's buffer classes at their first use, and that isn't
 * safe on two threads at once (JniConstants keeps the caller's JNIEnv in a global): it takes the whole test process
 * down. So use them once here, before covers load in the background.
 */
class NativeDrawing : ExternalResource() {
    override fun before() = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).copyPixelsFromBuffer(ByteBuffer.allocateDirect(4))
}
