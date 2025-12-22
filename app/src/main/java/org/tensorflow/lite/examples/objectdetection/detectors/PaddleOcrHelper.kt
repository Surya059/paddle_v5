package org.tensorflow.lite.examples.objectdetection.detectors

import org.tensorflow.lite.examples.objectdetection.utils.OCRPredictorNative


import android.content.Context
import android.graphics.Bitmap
import kotlinx.serialization.Serializable
import org.tensorflow.lite.examples.objectdetection.utils.OcrResultModel
import org.tensorflow.lite.examples.objectdetection.utils.Predictor


/**
 * Enum for specifying which stages of OCR to run
 */
enum class OCRStage(val det: Int, val cls: Int, val rec: Int) {
	DETECT(1, 0, 0),
	RECOGNIZE(0, 0, 1),
	DETECT_RECOGNIZE(1, 0, 1),
	FULL(1, 1, 1)
}

/**
 * Data class representing OCR results
 */
@Serializable
data class OCRResult(
	val text: String,
	val confidence: Float,
	val clsLabel: String?,
	val clsConfidence: Float?,
	val points: List<Pair<Int, Int>>
)

/**
 * Kotlin helper to wrap Predictor
 */
class PaddleOCRHelper(private val context: Context) {

	private var predictor: Predictor? = null

	val isLoaded: Boolean
		get() = predictor?.isLoaded == true

	/**
	 * Initialize the OCR predictor
	 */
	fun init(
		modelPath: String,
		labelPath: String,
		useOpenCL: Boolean = false,
		cpuThreadNum: Int = 1,
		cpuPowerMode: String = "LITE_POWER_HIGH",
		detLongSize: Int = 960,
		scoreThreshold: Float = 0.1f
	): Boolean {
		predictor = Predictor()
		return predictor?.init(
			context,
			modelPath,
			labelPath,
			if (useOpenCL) 1 else 0,
			cpuThreadNum,
			cpuPowerMode,
			detLongSize,
			scoreThreshold
		) ?: false
	}

	/**
	 * Run OCR on a bitmap
	 */
	fun runOCR(bitmap: Bitmap, stage: OCRStage = OCRStage.FULL): Pair<Bitmap?, List<OcrResultModel>>? {
		if (!isLoaded || predictor == null) return null

		predictor!!.setInputImage(bitmap)
		val success = predictor!!.runModel(stage.det, stage.cls, stage.rec)
		if (success.isEmpty()) return null

		return Pair(predictor!!.outputImage(), success)
	}

	fun getLastTimes(): FloatArray? {
		return predictor?.lastNativeTimes()
	}

	/**
	 * Release resources
	 */
	fun release() {
		predictor?.releaseModel()
		predictor = null
	}

	/**
	 * Extract OCR results from Predictor
	 */
	private fun extractResults(predictor: Predictor): List<OCRResult> {
		val results = mutableListOf<OCRResult>()
		val rawResultsField = predictor.javaClass.getDeclaredField("outputResult")
		rawResultsField.isAccessible = true
		// Unfortunately, Predictor doesn't expose OcrResultModel list directly
		// If you want precise extraction, you might need to modify Predictor to return results
		// For now, we can wrap the raw output string
		val text = predictor.outputResult()
		results.add(OCRResult(text, 1.0f, null, null, emptyList()))
		return results
	}
}
