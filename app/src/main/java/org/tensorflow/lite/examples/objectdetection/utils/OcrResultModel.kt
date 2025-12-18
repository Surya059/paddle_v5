package org.tensorflow.lite.examples.objectdetection.utils

import android.graphics.Point
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.descriptors.element
import kotlinx.serialization.encoding.CompositeDecoder
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder


@Serializable
data class OcrResultModel(
	val points: MutableList<@Serializable(with = PointSerializer::class) Point> = mutableListOf(),
	val wordIndex: MutableList<Int> = mutableListOf(),
	var label: String = "",
	var confidence: Float = 0f,
	var clsIdx: Float = -1f,
	var clsLabel: String = "",
	var clsConfidence: Float = 0f
) {
	fun addPoints(x: Int, y: Int) {
		points.add(Point(x, y))
	}

	fun addWordIndex(index: Int) {
		wordIndex.add(index)
	}
}


object PointSerializer : KSerializer<Point> {

	override val descriptor: SerialDescriptor = buildClassSerialDescriptor("Point") {
		element<Int>("x")
		element<Int>("y")
	}

	override fun serialize(encoder: Encoder, value: Point) {
		val composite = encoder.beginStructure(descriptor)
		composite.encodeIntElement(descriptor, 0, value.x)
		composite.encodeIntElement(descriptor, 1, value.y)
		composite.endStructure(descriptor)
	}

	override fun deserialize(decoder: Decoder): Point {
		val dec = decoder.beginStructure(descriptor)
		var x = 0
		var y = 0
		loop@ while (true) {
			when (val index = dec.decodeElementIndex(descriptor)) {
				0 -> x = dec.decodeIntElement(descriptor, 0)
				1 -> y = dec.decodeIntElement(descriptor, 1)
				CompositeDecoder.DECODE_DONE -> break@loop
				else -> throw SerializationException("Unexpected index $index")
			}
		}
		dec.endStructure(descriptor)
		return Point(x, y)
	}
}
