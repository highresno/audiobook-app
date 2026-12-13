package no.highres.audiobook.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.util.Log
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.exifinterface.media.ExifInterface
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Covers and podcast images are shown at most a few hundred points wide, but a photo from the phone is 12 MP.
 * Kept at full size it is read whole into memory by every backup and sent to Drive on every change, so a picked
 * or downloaded image is scaled down to [MAX_PX] on its longest side and stored as a JPEG.
 */
object ImageShrink {
    private const val TAG = "ImageShrink"
    const val MAX_PX = 1024
    private const val QUALITY = 85

    /** Files already this small and within [MAX_PX] are kept as they are. */
    private const val KEEP_BYTES = 400 * 1024L

    /** The power-of-two step that decodes no smaller than [maxPx] on the longest side. */
    fun sampleSize(width: Int, height: Int, maxPx: Int = MAX_PX): Int {
        var sample = 1
        val longest = max(width, height)
        while (longest / (sample * 2) >= maxPx) sample *= 2
        return sample
    }

    /** The size to scale to, keeping the shape: the longest side becomes at most [maxPx]. */
    fun targetSize(width: Int, height: Int, maxPx: Int = MAX_PX): Pair<Int, Int> {
        val longest = max(width, height)
        if (longest <= maxPx || longest <= 0) return width to height
        val scale = maxPx.toFloat() / longest
        return (width * scale).roundToInt().coerceAtLeast(1) to (height * scale).roundToInt().coerceAtLeast(1)
    }

    /** Rewrites [file] smaller and upright in place. Anything that can't be decoded is left as it is. */
    fun shrink(file: File) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            val w = bounds.outWidth
            val h = bounds.outHeight
            if (w <= 0 || h <= 0) return
            val orientation = orientationOf(file)
            val alreadyUpright =
                orientation == ExifInterface.ORIENTATION_NORMAL || orientation == ExifInterface.ORIENTATION_UNDEFINED
            if (alreadyUpright && max(w, h) <= MAX_PX && file.length() <= KEEP_BYTES) return
            val decoded = BitmapFactory.decodeFile(
                file.path,
                BitmapFactory.Options().apply { inSampleSize = sampleSize(w, h) }
            ) ?: return
            val (tw, th) = targetSize(decoded.width, decoded.height)
            val sized = if (tw == decoded.width && th == decoded.height) {
                decoded
            } else {
                decoded.scale(tw, th)
            }
            // A phone photo is often stored sideways with a note saying which way is up. The JPEG written below
            // has no such note, so the turn is made in the pixels, or the cover would be saved lying on its side.
            val scaled = upright(sized, orientation)
            if (scaled !== sized && sized !== decoded) sized.recycle()
            // JPEG has no transparency: a see-through PNG gets a white background instead of a black one.
            val opaque = createBitmap(scaled.width, scaled.height)
            Canvas(opaque).apply {
                drawColor(Color.WHITE)
                drawBitmap(scaled, 0f, 0f, null)
            }
            val tmp = File(file.path + ".small")
            tmp.outputStream().use { opaque.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
            // Keep the rewrite when it is smaller, or always when the pixels were turned: the original only looks
            // upright to code that reads its EXIF note, and the widget and Android Auto don't.
            if (tmp.length() > 0 && (!alreadyUpright || tmp.length() < file.length())) {
                file.delete()
                tmp.renameTo(file)
            } else {
                tmp.delete()
            }
            opaque.recycle()
            if (scaled !== decoded) scaled.recycle()
            decoded.recycle()
        }.onFailure { Log.w(TAG, "Couldn't shrink the image", it) }
    }

    private fun orientationOf(file: File): Int = runCatching {
        ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    /**
     * How an EXIF orientation is undone: degrees to turn clockwise, then whether to mirror the turned image.
     * 1 (normal) and unknown values need nothing.
     */
    fun turnFor(orientation: Int): Pair<Int, Boolean> = when (orientation) {
        2 -> 0 to true
        3 -> 180 to false
        4 -> 180 to true
        5 -> 90 to true
        6 -> 90 to false
        7 -> 270 to true
        8 -> 270 to false
        else -> 0 to false
    }

    private fun upright(bitmap: Bitmap, orientation: Int): Bitmap {
        val (degrees, mirror) = turnFor(orientation)
        if (degrees == 0 && !mirror) return bitmap
        val matrix = Matrix().apply {
            // Turn first, then mirror: the order the EXIF orientations are defined in.
            if (degrees != 0) postRotate(degrees.toFloat())
            if (mirror) postScale(-1f, 1f)
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }
}
