package org.tensorflow.lite.examples.objectdetection.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.Log
import java.io.File
import java.util.*
import kotlin.concurrent.Volatile

class Predictor {
	val isLoaded: Boolean
		get() = paddlePredictor != null && _isLoaded
	private var _isLoaded = false

	var warmupIterNum: Int = 1
	var inferIterNum: Int = 1
	var cpuThreadNum: Int = 4
	var cpuPowerMode: String? = "LITE_POWER_HIGH"
	var modelPath: String = ""
	var modelName: String = ""
	private var paddlePredictor: OCRPredictorNative? = null
	private var inferenceTime: Float = 0f

	// Only for object detection
	private var wordLabels: MutableList<String?> = mutableListOf()
	private var detLongSize: Int = 960
	private var scoreThreshold: Float = 0.1f
	private var inputImage: Bitmap? = null
	private var outputImage: Bitmap? = null

	@Volatile
	private var outputResult: String = ""
	private var postprocessTime: Float = 0f


	fun init(
		appCtx: Context,
		modelPath: String,
		labelPath: String,
		useOpencl: Int,
		cpuThreadNum: Int,
		cpuPowerMode: String?
	): Boolean {
		_isLoaded = loadModel(appCtx, modelPath, useOpencl, cpuThreadNum, cpuPowerMode)
		if (!isLoaded) {
			return false
		}
		_isLoaded = loadLabel(appCtx, labelPath)
		return isLoaded
	}


	fun init(
		appCtx: Context,
		modelPath: String,
		labelPath: String,
		useOpencl: Int,
		cpuThreadNum: Int,
		cpuPowerMode: String?,
		detLongSize: Int,
		scoreThreshold: Float
	): Boolean {
		val isLoaded = init(appCtx, modelPath, labelPath, useOpencl, cpuThreadNum, cpuPowerMode)
		if (!isLoaded) {
			return false
		}
		this.detLongSize = detLongSize
		this.scoreThreshold = scoreThreshold
		return true
	}

	protected fun loadModel(
		appCtx: Context,
		modelPath: String,
		useOpencl: Int,
		cpuThreadNum: Int,
		cpuPowerMode: String?
	): Boolean {
		// Release model if exists
		releaseModel()

		// Load model
		if (modelPath.isEmpty()) {
			return false
		}
		var realPath = modelPath
		if (modelPath.substring(0, 1) != "/") {
			// Read model files from custom path if the first character of mode path is '/'
			// otherwise copy model to cache from assets
			realPath = appCtx.getCacheDir().toString() + "/" + modelPath
			Utils.copyDirectoryFromAssets(appCtx, modelPath, realPath)
		}
		if (realPath.isEmpty()) {
			return false
		}

		val config = OCRPredictorNative.Config()
		config.useOpencl = useOpencl
		config.cpuThreadNum = cpuThreadNum
		config.cpuPower = cpuPowerMode
		config.detModelFilename = realPath + File.separator + "det_db.nb"
		config.recModelFilename = realPath + File.separator + "rec_crnn.nb"
		config.clsModelFilename = realPath + File.separator + "cls.nb"
		Log.i(
			"Predictor",
			"model path" + config.detModelFilename + " ; " + config.recModelFilename + ";" + config.clsModelFilename
		)
		paddlePredictor = OCRPredictorNative(config)

		this.cpuThreadNum = cpuThreadNum
		this.cpuPowerMode = cpuPowerMode
		this.modelPath = realPath
		this.modelName = realPath.substring(realPath.lastIndexOf("/") + 1)
		return true
	}

	fun releaseModel() {
		if (paddlePredictor != null) {
			paddlePredictor!!.destroy()
			paddlePredictor = null
		}
		_isLoaded = false
		cpuThreadNum = 1
		cpuPowerMode = "LITE_POWER_HIGH"
		modelPath = ""
		modelName = ""
	}

	protected fun loadLabel(appCtx: Context, labelPath: String): Boolean {
		wordLabels.clear()
		wordLabels.add("black")
		// Load word labels from file
		try {
			val assetsInputStream = appCtx.getAssets().open(labelPath)
			val available = assetsInputStream.available()
			val lines = ByteArray(available)
			assetsInputStream.read(lines)
			assetsInputStream.close()
			val words = String(lines)
			val contents= words.split("\n".toRegex()).dropLastWhile { it.isEmpty() }.toTypedArray()
			for (content in contents) {
				wordLabels.add(content)
			}
			wordLabels.add(" ")
			Log.i(TAG, "Word label size: " + wordLabels.size)
		} catch (e: Exception) {
			Log.e(TAG, e.message!!)
			return false
		}
		return true
	}


	fun runModel(run_det: Int, run_cls: Int, run_rec: Int): List<OcrResultModel> {
		if (inputImage == null || !isLoaded) {
			return emptyList()
		}

		// Warm up
		for (i in 0..<warmupIterNum) {
			paddlePredictor!!.runImage(inputImage, detLongSize, run_det, run_cls, run_rec)
		}
		warmupIterNum = 0 // do not need warm
		// Run inference
		val start = Date()
		var results = paddlePredictor!!.runImage(inputImage, detLongSize, run_det, run_cls, run_rec)
		val end = Date()
		inferenceTime = (end.getTime() - start.getTime()) / inferIterNum.toFloat()

		results = postprocess(results)
		Log.i(TAG, "[stat] Inference Time: " + inferenceTime + " ;Box Size " + results.size)
//		drawResults(results)

		return results
	}

	fun modelPath(): String {
		return modelPath
	}

	fun modelName(): String {
		return modelName
	}

	fun cpuThreadNum(): Int {
		return cpuThreadNum
	}

	fun cpuPowerMode(): String? {
		return cpuPowerMode
	}

	fun inferenceTime(): Float {
		return inferenceTime
	}

	fun lastNativeTimes(): FloatArray? {
		return paddlePredictor?.getLastTimes()
	}

	fun inputImage(): Bitmap? {
		return inputImage
	}

	fun outputImage(): Bitmap? {
		return outputImage
	}

	fun outputResult(): String {
		return outputResult
	}

	fun postprocessTime(): Float {
		return postprocessTime
	}


	fun setInputImage(image: Bitmap?) {
		if (image == null) {
			return
		}
		this.inputImage = image.copy(Bitmap.Config.ARGB_8888, true)
	}

	private fun postprocess(results: ArrayList<OcrResultModel>): ArrayList<OcrResultModel> {
		for (r in results) {
			val word = StringBuffer()
			for (index in r.wordIndex) {
				if (index >= 0 && index < wordLabels.size) {
					word.append(wordLabels.get(index))
				} else {
					Log.e(TAG, "Word index is not in label list:" + index)
					word.append("×")
				}
			}
			r.label = word.toString()
			r.clsLabel = if (r.clsIdx == 1f) "180" else "0"
		}
		return results
	}

	private fun drawResults(results: ArrayList<OcrResultModel>) {
		val outputResultSb = StringBuffer("")
		for (i in results.indices) {
			val result = results.get(i)
			val sb = StringBuilder("")
			if (result.points.size > 0) {
				sb.append("Det: ")
				for (p in result.points) {
					sb.append("(").append(p.x).append(",").append(p.y).append(") ")
				}
			}
			if (result.label.length > 0) {
				sb.append("\n Rec: ").append(result.label)
				sb.append(",").append(result.confidence)
			}
			if (result.clsIdx != -1f) {
				sb.append(" Cls: ").append(result.clsLabel)
				sb.append(",").append(result.clsConfidence)
			}
			Log.i(TAG, sb.toString()) // show LOG in Logcat panel
			outputResultSb.append(i + 1).append(": ").append(sb.toString()).append("\n")
		}
		outputResult = outputResultSb.toString()
		outputImage = inputImage
		val canvas = Canvas(outputImage ?: return)
		val paintFillAlpha = Paint()
		paintFillAlpha.setStyle(Paint.Style.FILL)
		paintFillAlpha.setColor(Color.parseColor("#3B85F5"))
		paintFillAlpha.setAlpha(50)

		val paint = Paint()
		paint.setColor(Color.parseColor("#3B85F5"))
		paint.setStrokeWidth(5f)
		paint.setStyle(Paint.Style.STROKE)

		for (result in results) {
			val path = Path()
			val points = result.points
			if (points.size == 0) {
				continue
			}
			path.moveTo(points.get(0).x.toFloat(), points.get(0).y.toFloat())
			for (i in points.indices.reversed()) {
				val p = points.get(i)
				path.lineTo(p.x.toFloat(), p.y.toFloat())
			}
			canvas.drawPath(path, paint)
			canvas.drawPath(path, paintFillAlpha)
		}
	}

	companion object {
		private val TAG: String = Predictor::class.java.getSimpleName()
	}
}
