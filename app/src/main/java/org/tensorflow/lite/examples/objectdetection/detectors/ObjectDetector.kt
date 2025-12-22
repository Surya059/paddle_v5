package org.tensorflow.lite.examples.objectdetection.detectors

import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.RectF
import com.google.mlkit.vision.text.Text
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.Serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.descriptors.element
import kotlinx.serialization.encoding.CompositeDecoder
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.encoding.decodeStructure
import kotlinx.serialization.encoding.encodeStructure
import org.tensorflow.lite.examples.objectdetection.utils.OcrResultModel
import org.tensorflow.lite.support.image.TensorImage

@Serializable
data class Category (
    val label: String,
    val confidence: Float
)

@Serializable
data class ObjectDetection(
    @Serializable(with = RectFSerializer::class)
    val boundingBox: RectF,
    val category: Category,
    val ocrText: String = "", // Add OCR text field,
    val ocrBlocks: List<OcrBlock>
)
@Serializable
data class OcrBlock(
    val text: String = "",
    @Serializable(with = RectFSerializer::class)
    val rect: RectF = RectF()
)

class DetectionResult(
    val image: Bitmap,
    val detections: List<ObjectDetection>,
    var info: Any?=null
)

@Serializable
data class DetectionResultImagePath(
	val timeStamp: String,
	val imagePath: String,
	val ocrImagePath: String = "",
	val detections: List<ObjectDetection>,
	val ocrDetections: List<OcrResultModel>,
	val width: Int = 0,
	val height: Int = 0,
	val inferenceTime: Long = 0,
	val ocrTime: Long = 0,
	val totalTime: Long = 0,
	val ocrDetTime: Long = 0,
	val ocrRotateTime: Long = 0,
	val ocrClsTime: Long = 0,
	val ocrRecTime: Long = 0,
	val detectionCropPaths: List<String> = emptyList(),
	val ocrCropPaths: List<String> = emptyList(),
	@Serializable(with = AnySerializer::class)
    var info: Any? = null
)

interface ObjectDetector {
    fun detect(image: TensorImage, imageRotation: Int): DetectionResult
}

object RectFSerializer : KSerializer<RectF> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("RectF") {
        element<Float>("left")
        element<Float>("top")
        element<Float>("right")
        element<Float>("bottom")
    }

    override fun serialize(encoder: Encoder, value: RectF) {
        encoder.encodeStructure(descriptor) {
            encodeFloatElement(descriptor, 0, value.left)
            encodeFloatElement(descriptor, 1, value.top)
            encodeFloatElement(descriptor, 2, value.right)
            encodeFloatElement(descriptor, 3, value.bottom)
        }
    }

    override fun deserialize(decoder: Decoder): RectF {
        return decoder.decodeStructure(descriptor) {
            var left = 0f
            var top = 0f
            var right = 0f
            var bottom = 0f

            while (true) {
                when (val index = decodeElementIndex(descriptor)) {
                    0 -> left = decodeFloatElement(descriptor, 0)
                    1 -> top = decodeFloatElement(descriptor, 1)
                    2 -> right = decodeFloatElement(descriptor, 2)
                    3 -> bottom = decodeFloatElement(descriptor, 3)
                    CompositeDecoder.DECODE_DONE -> break
                    else -> error("Unexpected index: $index")
                }
            }
            RectF(left, top, right, bottom)
        }
    }
}

@Serializer(forClass = Any::class)
object AnySerializer : KSerializer<Any?> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("Any") {
        element<String>("type")
        element<String>("value")
    }

    override fun serialize(encoder: Encoder, value: Any?) {
        encoder.encodeStructure(descriptor) {
            if (value == null) {
                encodeStringElement(descriptor, 0, "null")
                encodeStringElement(descriptor, 1, "")
            } else {
                encodeStringElement(descriptor, 0, value::class.simpleName ?: "Unknown")
                encodeStringElement(descriptor, 1, value.toString())
            }
        }
    }

    override fun deserialize(decoder: Decoder): Any? {
        return decoder.decodeStructure(descriptor) {
            var type = ""
            var value = ""

            while (true) {
                when (val index = decodeElementIndex(descriptor)) {
                    0 -> type = decodeStringElement(descriptor, 0)
                    1 -> value = decodeStringElement(descriptor, 1)
                    CompositeDecoder.DECODE_DONE -> break
                    else -> error("Unexpected index: $index")
                }
            }

            when (type) {
                "null" -> null
                else -> value // Return as string, or implement more complex deserialization
            }
        }
    }
}
