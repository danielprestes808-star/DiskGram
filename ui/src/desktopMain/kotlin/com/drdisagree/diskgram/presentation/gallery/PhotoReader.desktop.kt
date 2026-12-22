package com.drdisagree.diskgram.presentation.gallery

import androidx.compose.runtime.Composable
import java.io.File
import javax.imageio.ImageIO
import java.awt.image.BufferedImage

@Composable
internal actual fun imageSampler(): (String) -> PhotoSample? = sample@{ path ->
    val f = File(path)
    ImageIO.createImageInputStream(f)?.use { input ->
        val reader = ImageIO.getImageReaders(input).asSequence().firstOrNull() ?: return@sample null
        try {
            reader.input = input
            val w = reader.getWidth(0)
            val h = reader.getHeight(0)
            val stride = (maxOf(w,h) / 384).coerceAtLeast(1)
            val src = reader.read(0, reader.defaultReadParam.apply { setSourceSubsampling(stride,stride,0,0) })
            val small = BufferedImage(16,16,BufferedImage.TYPE_INT_RGB)
            val g = small.createGraphics()
            try { g.drawImage(src.getScaledInstance(16,16,java.awt.Image.SCALE_AREA_AVERAGING),0,0,null) }
            finally { g.dispose(); src.flush() }
            PhotoSample(f.name,small.getRGB(0,0,16,16,null,0,16),w.toDouble()/h)
        } finally { reader.dispose() }
    }
}
