package io.github.rafaelvons.riff.ui

import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.view.View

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
