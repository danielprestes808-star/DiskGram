package com.drdisagree.diskgram.presentation.gallery

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

@Composable
internal actual fun imageSampler(): (String) -> PhotoSample? {
    val resolver = LocalContext.current.contentResolver
    return sample@{ path ->
        val uri = Uri.parse(path)
        if (uri.scheme != "content") return@sample null
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return@sample null
        opts.inJustDecodeBounds = false
        while (maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize.coerceAtLeast(1) > 512)
            opts.inSampleSize = opts.inSampleSize.coerceAtLeast(1) * 2
        val src = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return@sample null
        val pixels = IntArray(256)
        val ratio = src.width.toDouble()/src.height
        val small = Bitmap.createScaledBitmap(src,16,16,true)
        small.getPixels(pixels,0,16,0,0,16,16)
        small.recycle()
        if (src !== small) src.recycle()
        val name = resolver.query(uri,arrayOf("_display_name"),null,null,null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        PhotoSample(name ?: path,pixels,ratio)
    }
}
