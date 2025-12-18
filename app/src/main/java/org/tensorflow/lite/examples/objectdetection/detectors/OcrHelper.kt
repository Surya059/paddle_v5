package org.tensorflow.lite.examples.objectdetection.detectors

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RectF
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import androidx.core.graphics.createBitmap
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicInteger
import androidx.core.graphics.scale
import android.os.Debug
import androidx.core.graphics.times
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.text.Text

class OCRHelper {
    private var textRecognizer: com.google.mlkit.vision.text.TextRecognizer? = null
    private var operationCount = 0
    private var lastNativeMemoryMB = 0L
    
    companion object {
        private const val RECREATION_THRESHOLD = 50 // Recreate every 50 operations
        private const val MEMORY_GROWTH_LIMIT_MB = 50 // If memory grows >50MB from baseline
        private const val BASELINE_MEMORY_SAMPLE = 10 // Establish baseline after 10 operations
    }
    
    private var baselineNativeMemoryMB = 0L
    
    private fun shouldRecreateRecognizer(): Boolean {
        val currentNativeBytes = Debug.getNativeHeapAllocatedSize()
        val currentNativeMemoryMB = currentNativeBytes / 1024 / 1024
        
        // Establish baseline after first few operations
        if (operationCount == BASELINE_MEMORY_SAMPLE) {
            baselineNativeMemoryMB = currentNativeMemoryMB
            Log.d("OCR_BASELINE", "Established baseline native memory: ${baselineNativeMemoryMB}MB")
            return false
        }
        
        // Check conditions for recreation
        val memoryGrowthMB = currentNativeMemoryMB - baselineNativeMemoryMB
        val shouldRecreate = operationCount >= RECREATION_THRESHOLD || 
                           (operationCount > BASELINE_MEMORY_SAMPLE && memoryGrowthMB > MEMORY_GROWTH_LIMIT_MB)
        
        if (shouldRecreate) {
            Log.d("OCR_RECREATE", "Recreating recognizer - Operations: $operationCount, Memory growth: ${memoryGrowthMB}MB")
        }
        
        return shouldRecreate
    }
    
    private fun recreateRecognizer() {
        // Close existing recognizer
        textRecognizer?.close()
        textRecognizer = null
        
        // Force aggressive native cleanup
        System.gc()
        System.runFinalization()
        Runtime.getRuntime().gc()
        
        // Small delay for native cleanup
        try {
            Thread.sleep(200) // 200ms for native memory to be freed
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        
        // Create fresh recognizer
        textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        operationCount = 0
        
        // Reset baseline
        val newNativeBytes = Debug.getNativeHeapAllocatedSize()
        val newNativeMemoryMB = newNativeBytes / 1024 / 1024
        baselineNativeMemoryMB = newNativeMemoryMB
        
        Log.d("OCR_RECREATE", "Recognizer recreated, new baseline: ${baselineNativeMemoryMB}MB")
    }
    
    fun extractTextFromRegions(context: Context, bitmap: Bitmap, boundingBoxes: List<RectF>, hasTextBlocks: Boolean = false, callback: (List<String>, List<Text.TextBlock>) -> Unit) {
        // Check if we need to recreate recognizer
        if (shouldRecreateRecognizer() || textRecognizer == null) {
            recreateRecognizer()
        }
        
        operationCount++
        
        val results = Array<String?>(boundingBoxes.size) { null }
        val processedCount = AtomicInteger(0)
        val scaleX = bitmap.width.toFloat() / 640f
        val scaleY = bitmap.height.toFloat() / 640f

        val textBlocks = mutableListOf<Text.TextBlock>()
        Log.d("blockboxes", boundingBoxes.toString())
        boundingBoxes.forEachIndexed { index, box ->
            val padded = padAndClamp(box, 640, 640, 0.13f)

            val height = ((padded.bottom - padded.top) * scaleY)
                .toInt()
                .coerceAtMost(bitmap.height)
            val width = ((padded.right - padded.left) * scaleX)
                .toInt()
                .coerceAtMost(bitmap.width)

            // Skip this box if size is invalid
            if (height <= 0 || width <= 0) {
                // Optionally: mark empty result and/or increment processedCount
                // results[index] = ""
                // if (processedCount.incrementAndGet() == boundingBoxes.size) {
                //     callback(results.map { it ?: "" }, textBlocks)
                // }
                return@forEachIndexed
            }

            val croppedBitmap = Bitmap.createBitmap(
                bitmap,
                (padded.left * scaleX).toInt(),
                (padded.top * scaleY).toInt(),
                width,
                height
            )

            val resized = resizeIfTooSmall(croppedBitmap, 100)
            val enhancedContrast = enhanceContrastGray(resized, 1.5f, 0f)
            processOcrForRegion(
                context,
                index,
                croppedBitmap,
                resized,
                enhancedContrast,
                results,
                processedCount,
                hasTextBlocks,
                textBlocks,
                callback
            )
        }
    }



    private fun padAndClamp(rectF: RectF, w: Int, h: Int, padRatio: Float): RectF {
        if (rectF.width() <= 0f || rectF.height() <= 0f) {
            // Degenerate input, just return a 1x1 box clamped inside
            val x = rectF.left.coerceIn(0f, w.toFloat() - 1f)
            val y = rectF.top.coerceIn(0f, h.toFloat() - 1f)
            return RectF(x, y, x + 1f, y + 1f)
        }

        val padX = rectF.width() * padRatio
        val padY = rectF.height() * padRatio

        var l = rectF.left - padX
        var t = rectF.top - padY
        var r = rectF.right + padX
        var b = rectF.bottom + padY

        // Clamp to model space [0, w] x [0, h]
        l = l.coerceIn(0f, w.toFloat())
        t = t.coerceIn(0f, h.toFloat())
        r = r.coerceIn(0f, w.toFloat())
        b = b.coerceIn(0f, h.toFloat())

        // Ensure ordering
        if (r <= l) r = (l + 1f).coerceAtMost(w.toFloat())
        if (b <= t) b = (t + 1f).coerceAtMost(h.toFloat())

        // If clamping shrank it to zero at the edge, pull left/top back a bit
        if (r <= l) {
            l = (r - 1f).coerceAtLeast(0f)
        }
        if (b <= t) {
            t = (b - 1f).coerceAtLeast(0f)
        }

        return RectF(l, t, r, b)
    }



    private fun getOrRecreateRecognizer(): com.google.mlkit.vision.text.TextRecognizer {
        // Recreate recognizer frequently to prevent memory accumulation
//        if (textRecognizer == null || ocrOperationCount >= MAX_OPERATIONS_BEFORE_RECREATE) {
//            Log.d("OCR_RECREATE", "Recreating TextRecognizer (operation #$ocrOperationCount)")
//
//            // Close old recognizer to free native resources
//            textRecognizer?.close()
//
//            // Create fresh recognizer
//            textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
//            ocrOperationCount = 0
//
//            // Force cleanup after recreating
//            System.gc()
//            System.runFinalization()
//        }
        return textRecognizer!!
    }


    fun extractTextFromBitmap(bitmap: Bitmap, callback: (String) -> Unit) {
        val image = InputImage.fromBitmap(bitmap, 0)
        
        getOrRecreateRecognizer().process(image)
            .addOnSuccessListener { visionText ->
                val extractedText = visionText.text
                callback(extractedText)
            }
            .addOnFailureListener { e ->
                Log.e("OCR", "Text recognition failed", e)
                callback("")
            }
    }
    
    // Extract text from specific regions (bounding boxes)
//    fun extractTextFromRegions(context: Context, bitmap: Bitmap, boundingBoxes: List<RectF>, callback: (List<String>) -> Unit) {
//        val results = Array<String?>(boundingBoxes.size) { null } // Pre-sized array
//        val processedCount = AtomicInteger(0)
//
//        val scaleX = bitmap.width.toFloat() / 640f
//        val scaleY = bitmap.height.toFloat() / 640f
//
//
//        boundingBoxes.forEachIndexed { index, box ->
//            val croppedBitmap = Bitmap.createBitmap(
//                bitmap,
//                (box.left * scaleX).toInt(),
//                (box.top * scaleY).toInt(),
//                ((box.right - box.left) * scaleX).toInt(),
//                ((box.bottom - box.top) * scaleY).toInt()
//            )
//            val resized = resizeIfTooSmall(croppedBitmap, 100)
////            saveBitmapToFile(context = context, bitmap = resized)
//            processOcrForRegion(index, croppedBitmap, resized, results, processedCount, callback)
//
//        }
//    }

    fun saveBitmapToFile(context: Context, bitmap: Bitmap) {
        val dir = File(context.cacheDir, "ImageFramesResult")

        if (!dir.exists()) dir.mkdirs()

        val file = File(dir, "${System.currentTimeMillis()}.png")

        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 50, out)
        }
    }
    fun boostContrast(bitmap: Bitmap, contrast: Float = 1.5f): Bitmap {
        val cm = ColorMatrix().apply { setScale(contrast, contrast, contrast, 1f) }
        val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(cm) }
        val output =
			createBitmap(bitmap.width, bitmap.height, bitmap.config ?: Bitmap.Config.ARGB_8888)
        Canvas(output).drawBitmap(bitmap, 0f, 0f, paint)
        return output
    }

    fun resizeIfTooSmall(bitmap: Bitmap, minSize: Int = 224): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        if (width >= minSize && height >= minSize) return bitmap

        val scaleFactor = minSize.toFloat() / minOf(width, height)
        val newWidth = (width * scaleFactor).toInt()
        val newHeight = (height * scaleFactor).toInt()
        return bitmap.scale(newWidth, newHeight)
    }
    private fun enhanceContrastGray(src: Bitmap, contrast: Float, brightness: Float): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // Grayscale + contrast
        val cm = ColorMatrix().apply {
            // Grayscale
            setSaturation(0f)
            // Contrast (scale around 128): C = contrast, B = brightness
            val c = contrast
            val b = brightness
            postConcat(ColorMatrix(floatArrayOf(
                c, 0f, 0f, 0f, b,
                0f, c, 0f, 0f, b,
                0f, 0f, c, 0f, b,
                0f, 0f, 0f, 1f, 0f
            )))
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(src, 0f, 0f, paint)
        return out
    }


    private fun processOcrForRegion(
        context: Context,
        index: Int,
        croppedBitmap: Bitmap,
        resized: Bitmap,
        enhancedContrast: Bitmap,
        results: Array<String?>,
        processedCount: AtomicInteger,
        hasTextBlocks: Boolean,
        textBlocks: MutableList<Text.TextBlock>,
        callback: (List<String>, List<Text.TextBlock>) -> Unit
    ) {
//        saveBitmapToFile(context, enhancedContrast)
        val image = InputImage.fromBitmap(enhancedContrast, 0)
        
        val cleanupBitmaps = {
            if(enhancedContrast != croppedBitmap) {
                enhancedContrast.recycle()
            }
            if (resized != croppedBitmap) {
                resized.recycle()
            }
            croppedBitmap.recycle()
        }
        
//        val text = Tasks.await(getOrRecreateRecognizer().process(image))
//        if(text == null) return
//        results[index] = text.text
//        if(hasTextBlocks) {
//            textBlocks.addAll(text.textBlocks)
//        }
//        cleanupBitmaps()
//        if (processedCount.incrementAndGet() == results.size) {
//            callback(results.map { it ?: "" }, textBlocks)
//        }



        getOrRecreateRecognizer().process(image).addOnSuccessListener { visionText ->
                results[index] = visionText.text
                if(hasTextBlocks) {
                    textBlocks.addAll(visionText.textBlocks)
                }
                cleanupBitmaps()
                if (processedCount.incrementAndGet() == results.size) {
                    callback(results.map { it ?: "" }, textBlocks)
                }
            }
            .addOnFailureListener { e ->
                results[index] = ""
                cleanupBitmaps()
                if (processedCount.incrementAndGet() == results.size) {
                    callback(results.map { it ?: "" }, textBlocks)
                }
            }
    }


    fun cleanup() {
        textRecognizer?.close()
        textRecognizer = null
    }

}
