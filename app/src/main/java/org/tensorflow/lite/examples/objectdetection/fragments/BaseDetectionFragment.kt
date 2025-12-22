package org.tensorflow.lite.examples.objectdetection.fragments

import android.Manifest
import android.R.attr.type
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.Path
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material.Button
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.Fragment
import com.google.gson.GsonBuilder
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc
import org.tensorflow.lite.examples.objectdetection.DetectionLog
import org.tensorflow.lite.examples.objectdetection.DetectionLogWithImages
import org.tensorflow.lite.examples.objectdetection.ObjectDetectorHelper
import org.tensorflow.lite.examples.objectdetection.detectors.DetectionResultImagePath
import org.tensorflow.lite.examples.objectdetection.detectors.ObjectDetection
import java.io.File
import java.io.FileOutputStream
import java.io.FileWriter
import kotlinx.coroutines.CoroutineScope
import org.tensorflow.lite.examples.objectdetection.detectors.OCRHelper
import org.tensorflow.lite.examples.objectdetection.utils.ZipHelper
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.core.app.ActivityCompat
import androidx.core.app.ActivityCompat.startActivityForResult
import androidx.core.content.ContentProviderCompat.requireContext
import androidx.core.content.ContextCompat
import androidx.core.graphics.toRectF
import androidx.lifecycle.lifecycleScope
import com.google.gson.reflect.TypeToken
import com.google.gson.stream.JsonWriter
import java.io.BufferedWriter
import java.io.InputStream
import kotlin.emptyArray
import kotlin.random.Random
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToStream
import org.tensorflow.lite.examples.objectdetection.detectors.Category
import org.tensorflow.lite.examples.objectdetection.detectors.OcrBlock
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import org.tensorflow.lite.examples.objectdetection.detectors.PaddleOCRHelper
import org.tensorflow.lite.examples.objectdetection.utils.OcrResultModel
import org.tensorflow.lite.examples.objectdetection.detectors.OCRStage
import org.tensorflow.lite.examples.objectdetection.utils.OcrClassConfig

abstract class BaseDetectionFragment : Fragment(), ObjectDetectorHelper.DetectorListener {

	var loading by mutableStateOf(false)
	var showResults by mutableStateOf(false)
	var isProcessing by mutableStateOf(false)
	var currentProcessing by mutableStateOf("")
	var paddleOCRHelper: PaddleOCRHelper? = null

	var objectDetectorHelper: ObjectDetectorHelper? = null

	// Controls whether we generate visualization artifacts (overlays, crops, etc.)
	// in onResults(). Screen recording can turn this off when only benchmarking.
	var enableVisualization: Boolean = true

	// Controls whether we create ZIP exports of results (images + JSON).
	var enableZipExport: Boolean = true

	// Per-session aggregate stats (used e.g. for Screen Recording).
	var sessionDetTotalMs: Long = 0
	var sessionOcrTotalMs: Long = 0
	var sessionTotalFrameMs: Long = 0
	var sessionFrameCount: Long = 0
	var sessionYoloDetCount: Long = 0
	var sessionOcrDetCount: Long = 0
	var sessionOcrRecCount: Long = 0

	var ctaText by mutableStateOf("Start Recording")


	val ocrClasses = setOf(
		"hc_assist",
		"hc_date_time",
		"hc_match_type",
		"hc_player_data",
		"Gun Kill Message",
		"Teammate List",
		"Remaining Players Count",
		"Finished Players Count",
		"Date and Time",
		"Selected Mode",
		"Alive Teammates",
		"Dead Teammates",
		"Knockdown Message",
		"Knockdown Player",
		"Headshot Kill Message",
		"Headshot Knockdown Message",
		"Spectate Player",
		"Squad Ranking",
		"Rank",
		"Player Profile",
		"Game Modes",
		"Dagger Kill Message",
		"Finished Message",
		"Grenade Knockdown",
		"Zone Knockdown Message",
		"Player Rating",
		"Molotov Cocktail Knockdown",
		"Molotov Cocktail Finish",
		"Grenade Finish Message",
		"Player Statistics",
		"Match Result",
		"Melee Weapon Knockdown",
		"Transformer Kill Message",
		"Melee Weapon Kill Message",
		"Redzone Player Knockdown Message",
		"Player's Ranking in a Match",
		"Player's Total Finishes in a Match",
		"Player's Overall Match Score",
		"In-Match Tags Achieved by Player",
		"Total Years Played",
		"Total Matches Played",
		"Player's Total Achievement Points",
		"Player's Current Merit",
		"Player UID",
		"Player's Avatar Decoration & Profile Avatar",
		"Player Level",
		"Player Name",
		"Start Matchmaking button",
		"Assists",
		"Fist Kill Message",
		"Player Report Button",
		"Exit Match Button",
		"Cancel Matchmaking Button",
		"Finish Replay Cam"
	)

	// Target sampling rate when processing saved videos
	// (we pick ~1 frame per second based on timestamps)
	val DEFAULT_FPS = 1

//	private var objectDetectorHelper: ObjectDetectorHelper? = null

	var listOfDetections = mutableStateListOf<DetectionResultImagePath>()

	// Last selected video path (for Select Video workflows)
	var lastVideoPath: String? = null

	// When true, we treat the current run as a pure
	// performance benchmark for video: no visualization
	// or saving frames/crops, only timings.
	private var videoBenchmarkMode: Boolean = false
	private var videoDetTotalMs: Long = 0
	private var videoOcrTotalMs: Long = 0
	private var videoOcrDetTotalMs: Long = 0
	private var videoOcrRotateTotalMs: Long = 0
	private var videoOcrClsTotalMs: Long = 0
	private var videoOcrRecTotalMs: Long = 0
	private var videoTotalFrameMs: Long = 0
	private var videoFrameCount: Long = 0
	private var videoYoloDetCount: Long = 0
	private var videoOcrDetCount: Long = 0
	private var videoOcrClsCount: Long = 0
	private var videoOcrRecCount: Long = 0

	private var ocrClassConfig: OcrClassConfig? = null

	open fun onSelectVideoClick() {
		// Default no-op, override in subclasses that support video selection
	}

	// Hook for Benchmark button; default runs test images benchmark.
	open fun onBenchmarkClick(fragmentScope: CoroutineScope) {
		if (!isProcessing) {
			isProcessing = true
			fragmentScope.launch(Dispatchers.IO) {
				this.processTestImage()
			}
		}
	}

	// Hook for Extract Frames button; default no-op.
	open fun onExtractFramesClick(fragmentScope: CoroutineScope) {
		// No-op by default; override in subclasses that support video frame extraction
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
	}

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?
	): View? {
		val fragmentScope = lifecycleScope
		return ComposeView(requireContext()).apply {
			setContent {
				Column {
					Column {
						Row(
							modifier = Modifier
								.padding(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 4.dp)
								.fillMaxWidth()
								.wrapContentHeight(),
						) {
							Spacer(modifier = Modifier.width(16.dp))
							Button(
								onClick = {
									onButtonClick()
								},
								enabled = !isProcessing,
								modifier = Modifier
									.wrapContentWidth()
									.height(50.dp)
									.weight(1f)
							) {
								Text(text = ctaText)
							}

							Spacer(modifier = Modifier.width(12.dp))

							TextButton(
								onClick = {
									showResults = !showResults
								},
								modifier = Modifier
									.wrapContentWidth()
									.height(50.dp)
									.weight(1f)
							) {
								Text(text = if (!showResults) "Show Logs" else "Hide Logs")
							}
							Spacer(modifier = Modifier.width(16.dp))
						}
						if (isProcessing) {
							Row(
								modifier = Modifier
									.align(Alignment.CenterHorizontally)
									.padding(top = 8.dp, bottom = 4.dp),
								verticalAlignment = Alignment.CenterVertically,
							) {
								CircularProgressIndicator(
									modifier = Modifier.size(24.dp)
								)
								Spacer(modifier = Modifier.width(16.dp))
								Text(
									text = "Processing...",
									fontSize = 14.sp
								)
							}
						}

						if (currentProcessing.isNotBlank()) {
							Row(
								modifier = Modifier
									.align(Alignment.Start)
									.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
							) {
								Text(
									text = currentProcessing,
									fontSize = 14.sp
								)
							}
						}
					}
					if (showResults) {
						DetectionLog(listOfDetections)
					} else {
						DetectionLogWithImages(listOfDetections)
					}
				}
			}
		}
	}

	fun createJsonFromDetections(): String {
		val gson = GsonBuilder()
			.setPrettyPrinting()
			.create()

		return gson.toJson(listOfDetections.toList())
	}

	@OptIn(ExperimentalSerializationApi::class)
	fun saveDetectionsAsJson(fileName: String = "detections_${System.currentTimeMillis()}.json") {
		try {
			val json = Json {
				prettyPrint = true
				allowSpecialFloatingPointValues = true
			}
			val jsonFile = File(requireContext().cacheDir, fileName)


			FileOutputStream(jsonFile).buffered().use { bufferedOutputStream ->
				json.encodeToStream(listOfDetections.toList(), bufferedOutputStream)
			}

			Log.d("JSON_EXPORT", "Detections saved to: ${jsonFile.absolutePath}")
//            Toast.makeText(requireContext(), "JSON saved to cache", Toast.LENGTH_SHORT).show()
		} catch (e: Exception) {
			Log.e("JSON_EXPORT", "Error saving JSON: ${e.message}")
//            Toast.makeText(requireContext(), "Error saving JSON", Toast.LENGTH_SHORT).show()
		}
	}

	// Add these methods to BaseDetectionFragment
	private fun hasStoragePermission(): Boolean {
		return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
			// Android 13+ - no need for storage permissions for app-specific directories
			true
		} else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
			// Android 10-12 - check READ_EXTERNAL_STORAGE
			ContextCompat.checkSelfPermission(
				requireContext(),
				Manifest.permission.READ_EXTERNAL_STORAGE
			) == PackageManager.PERMISSION_GRANTED
		} else {
			// Android 9 and below - check WRITE_EXTERNAL_STORAGE
			ContextCompat.checkSelfPermission(
				requireContext(),
				Manifest.permission.WRITE_EXTERNAL_STORAGE
			) == PackageManager.PERMISSION_GRANTED
		}
	}

	private fun requestStoragePermission() {
		val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
			arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
		} else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
			arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
		} else {
			arrayOf(
				Manifest.permission.WRITE_EXTERNAL_STORAGE,
				Manifest.permission.READ_EXTERNAL_STORAGE
			)
		}

		ActivityCompat.requestPermissions(
			requireActivity(),
			permissions,
			REQUEST_STORAGE_PERMISSION
		)
	}

	companion object {
		private const val REQUEST_STORAGE_PERMISSION = 100
	}

	// Modify createZipWithResults to check permissions first
	fun createZipWithResults() {
		if (!hasStoragePermission()) {
			requestStoragePermission()
			return
		}

		val zipHelper = ZipHelper(requireContext())
		val timestamp = System.currentTimeMillis()
		val zipFileName = "detection_results_$timestamp.zip"

		// Collect all files and folders to include
		val itemsToZip = mutableListOf<File>()

		// Add JSON file
		val jsonFileName = "detections_$timestamp.json"
		saveDetectionsAsJson(jsonFileName)
		val jsonFile = File(requireContext().cacheDir, jsonFileName)
		if (jsonFile.exists()) {
			itemsToZip.add(jsonFile)
		}
		// Add processed images directory
		val inputImagesDir = File(requireContext().cacheDir, "ImageFrames")
		if (inputImagesDir.exists()) {
			itemsToZip.add(inputImagesDir)
		}


		// Validate items before creating zip
		val errors = zipHelper.validateItems(itemsToZip)
		if (errors.isNotEmpty()) {
			Log.w("ZIP_CREATION", "Some items have issues: ${errors.joinToString(", ")}")
		}

		// Calculate total size
		val totalSize = zipHelper.calculateTotalSize(itemsToZip)
		Log.d("ZIP_CREATION", "Total size to zip: ${totalSize / 1024}KB")

		// Create the zip
		zipHelper.createZip(
			items = itemsToZip,
			zipFileName = zipFileName,
			onSuccess = { message ->
				activity?.runOnUiThread {
					Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
					jsonFile.delete()
					inputImagesDir.deleteRecursively()
				}
			},
			onError = { error ->
				activity?.runOnUiThread {
					Toast.makeText(requireContext(), error, Toast.LENGTH_SHORT).show()
				}
			}
		)
	}


	suspend fun CoroutineScope.processImagesAsync() {
		withContext(Dispatchers.Main) {
			currentProcessing = "Spawning Data"
		}
		System.loadLibrary("opencv_java4") // Load OpenCV

		val limitedDispatcher = Dispatchers.IO.limitedParallelism(4)

		val imagesDir = File(requireContext().cacheDir, "ImageFrames")
		val totalSize = imagesDir.listFiles()?.size ?: 0

		if (imagesDir.exists()) {
			val files = imagesDir.listFiles()?.sortedBy { it.name } ?: emptyList()

			// Process images in parallel using async
			files.mapIndexed { index, file ->
				async(limitedDispatcher) {
					withContext(Dispatchers.Main) {
						currentProcessing = "Processing Image ${index + 1} of $totalSize"
					}

					var bitmap: Bitmap? = null
					try {
						// Load with proper options to avoid OOM
						val options = BitmapFactory.Options().apply {
							inJustDecodeBounds = true
						}
						BitmapFactory.decodeFile(file.absolutePath, options)
						options.inSampleSize = calculateInSampleSize(options, 1024, 1024)

						// Calculate sample size to reduce memory usage
						options.inJustDecodeBounds = false
						options.inMutable = true // Make it mutable for Canvas

						bitmap = BitmapFactory.decodeFile(file.absolutePath, options)

						bitmap?.let {
							val bitmapCopy = it.copy(it.config!!, true)
							detectObject(
								bitmap = bitmapCopy,
								fileName = file.nameWithoutExtension.ifBlank { "${System.currentTimeMillis()}" })
						}

					} catch (e: OutOfMemoryError) {
						Log.e("ImageProcessing", "OOM loading ${file.name}", e)
					} catch (e: Exception) {
						Log.e("ImageProcessing", "Error processing ${file.name}", e)
					} finally {
						// Always recycle to free memory
						bitmap?.recycle()
					}
				}
			}.awaitAll() // Wait for all parallel tasks to complete
		}

		// Create ZIP after all processing is complete (if enabled)
		if (enableZipExport) {
			withContext(Dispatchers.Main) {
				currentProcessing = "Zipping everything"
			}
			createZipWithResults()
		}
		isProcessing = false
//		cancel()
	}


	suspend fun CoroutineScope.processImages() {
		withContext(Dispatchers.Main) {
			currentProcessing = "Spawning Data"
		}

		// Reset per-session stats for this run
		sessionDetTotalMs = 0
		sessionOcrTotalMs = 0
		sessionTotalFrameMs = 0
		sessionFrameCount = 0
		sessionYoloDetCount = 0
		sessionOcrDetCount = 0
		sessionOcrRecCount = 0

		// Wall-clock start time for pipeline FPS
		val pipelineStartMs = SystemClock.uptimeMillis()

		paddleOCRHelper = PaddleOCRHelper(requireContext())
		System.loadLibrary("opencv_java4") // Load OpenCV
		val modelPath = "models/PP-OCRv5_mobile"
		val labelPath = "labels/ppocr_keys_ocrv5.txt"

		paddleOCRHelper?.init(modelPath, labelPath)

		val imagesDir = File(requireContext().cacheDir, "ImageFrames")
		val totalSize = imagesDir.listFiles()?.size ?: 0

		objectDetectorHelper = ObjectDetectorHelper(
			threshold = 0.2f,
			numThreads = 10,
			context = requireContext(),
			objectDetectorListener = this@BaseDetectionFragment
		)
		if (imagesDir.exists()) {
			imagesDir.listFiles()?.sortedBy { it.name }?.forEachIndexed { index, file ->
				currentProcessing = "Spawning Data ${index + 1} of $totalSize"
				var bitmap: Bitmap? = null
				try {
					// First decode bounds to compute an appropriate sample size
					val options = BitmapFactory.Options().apply {
						inJustDecodeBounds = true
					}
					BitmapFactory.decodeFile(file.absolutePath, options)
					options.inSampleSize = calculateInSampleSize(options, 640, 640)

					// Decode actual bitmap with downsampling to reduce memory and decode cost
					options.inJustDecodeBounds = false
					options.inMutable = true

					bitmap = BitmapFactory.decodeFile(file.absolutePath, options)

					// Run detection directly on the decoded bitmap (no extra copy needed)
					bitmap?.let {
						detectObject(bitmap = it, fileName = file.nameWithoutExtension)
					}

				} catch (e: OutOfMemoryError) {
					Log.e("ImageProcessing", "OOM loading ${file.name}", e)
				} finally {
					// Always recycle to free memory
					bitmap?.recycle()
				}
			}
		}

		// Compute and show session summary before zipping
		val framesProcessed = sessionFrameCount
		val elapsedMs = SystemClock.uptimeMillis() - pipelineStartMs
		val pipelineFps =
			if (elapsedMs > 0 && framesProcessed > 0)
				framesProcessed * 1000f / elapsedMs.toFloat()
			else 0f

		// Approximate video duration from first/last frame timestamps (file names)
		var videoDurationMs: Long? = null
		if (imagesDir.exists()) {
			val filesForDuration = imagesDir.listFiles()?.sortedBy { it.name } ?: emptyList()
			if (filesForDuration.size >= 2) {
				val startTs = filesForDuration.first().nameWithoutExtension.toLongOrNull()
				val endTs = filesForDuration.last().nameWithoutExtension.toLongOrNull()
				if (startTs != null && endTs != null && endTs > startTs) {
					videoDurationMs = endTs - startTs
				}
			}
		}

		val videoMinutesText = videoDurationMs?.let {
			String.format("%.2f min", it.toDouble() / 60000.0)
		} ?: "unknown"

		withContext(Dispatchers.Main) {
			currentProcessing = buildString {
				appendLine("Screen recording summary:")
				appendLine("- Frames processed: $framesProcessed")
				appendLine(
					"- Total processing time (all frames): ${elapsedMs} ms"
				)
				appendLine(
					"- Approx video length: $videoMinutesText${
						videoDurationMs?.let { " (${formatDurationMs(it)})" } ?: ""
					}"
				)
				appendLine(
					"- Pipeline FPS (frames / wall-clock): ${
						String.format("%.2f", pipelineFps)
					} fps"
				)
				appendLine("- Total detections (YOLO): $sessionYoloDetCount")
				appendLine("- Total OCR recognitions: $sessionOcrRecCount")
			}.trimEnd()
		}

		// Create ZIP after all processing is complete (if enabled)
		if (enableZipExport) {
			withContext(Dispatchers.Main) {
				currentProcessing += "\n\nPreparing ZIP..."
			}
			createZipWithResults()
		}
		currentProcessing
		isProcessing = false
//        imagesDir.deleteRecursively()
//		cancel()
	}

	suspend fun CoroutineScope.processTestImage() {
		withContext(Dispatchers.Main) {
			currentProcessing = "Processing Benchmark Images"
			listOfDetections.clear()
		}

		paddleOCRHelper = PaddleOCRHelper(requireContext())
		System.loadLibrary("opencv_java4")

		val modelPath = "models/PP-OCRv5_mobile"
		val labelPath = "labels/ppocr_keys_ocrv5.txt"

		paddleOCRHelper?.init(modelPath, labelPath)

		objectDetectorHelper = ObjectDetectorHelper(
			threshold = 0.2f,
			numThreads = 10,
			context = requireContext(),
			objectDetectorListener = this@BaseDetectionFragment
		)

		var bitmap: Bitmap? = null
		try {
			val list = context?.assets?.list("test") ?: return
			list.forEach { image ->

				val bytes = context?.assets?.open("test/$image").use { it?.readBytes() } ?: return

				// First decode bounds
				val options = BitmapFactory.Options().apply {
					inJustDecodeBounds = true
				}
				BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)


				// Set sample size and decode actual bitmap
				options.inSampleSize = calculateInSampleSize(options, 640, 640)
				options.inJustDecodeBounds = false
				options.inMutable = true

				bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
				bitmap?.let {
					val copy = it.copy(it.config!!, true)
					detectObject(copy, image.substringBefore("."))
					it.recycle()
				}
			}

		} catch (e: OutOfMemoryError) {
			Log.e("ImageProcessing", "OOM loading test.png", e)
		} finally {
//			inputStream?.close()
			bitmap?.recycle()
		}

		if (enableZipExport) {
			withContext(Dispatchers.Main) {
				currentProcessing = "Zipping everything"
			}
			createZipWithResults()
		}
		isProcessing = false

	}

	/**
	 * Extract frames from a saved video into cache/ImageFrames so we can
	 * reuse the same processing pipeline as screen recording (processImages).
	 */
	suspend fun CoroutineScope.extractVideoFramesToCache(videoPath: String) {
		withContext(Dispatchers.Main) {
			currentProcessing = "Extracting frames from video"
		}

		val retriever = android.media.MediaMetadataRetriever()
		try {
			retriever.setDataSource(videoPath)

			val durationStr =
				retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
					?: "0"
			val durationMs = durationStr.toLongOrNull() ?: 0L
			if (durationMs <= 0) {
				Log.e("ObjectDetection", "Invalid video duration for $videoPath")
				withContext(Dispatchers.Main) {
					currentProcessing = "Invalid video duration"
				}
				return
			}

			// Prepare target directory (same as screen recording frames)
			val imagesDir = File(requireContext().cacheDir, "ImageFrames")
			if (imagesDir.exists()) {
				imagesDir.deleteRecursively()
			}
			imagesDir.mkdirs()

			val frameIntervalMs = 1000L / DEFAULT_FPS
			val framesToProcess =
				if (durationMs > 0) ((durationMs + frameIntervalMs - 1) / frameIntervalMs) else 0L

			var t = 0L
			var frameIndex = 0L
			var framesSaved = 0L

			while (t < durationMs) {
				val currentTimeMs = t
				val frameBitmap = retriever.getFrameAtTime(
					currentTimeMs * 1000,
					android.media.MediaMetadataRetriever.OPTION_CLOSEST
				)

				if (frameBitmap != null) {
					val mutable = frameBitmap.copy(Bitmap.Config.ARGB_8888, true)
					// Save using the timestamp (ms) within the video as filename
					val file = File(imagesDir, "${currentTimeMs}.jpg")
					FileOutputStream(file).use { out ->
						mutable.compress(Bitmap.CompressFormat.JPEG, 50, out)
					}
					frameBitmap.recycle()
					mutable.recycle()
					frameIndex++
					framesSaved++

					if (framesSaved % 5L == 0L || framesSaved == 1L) {
						withContext(Dispatchers.Main) {
							val percent = if (framesToProcess > 0L) {
								framesSaved * 100f / framesToProcess.toFloat()
							} else 0f
							currentProcessing =
								"Extracting frames: $framesSaved / $framesToProcess (${String.format("%.1f", percent)}%)"
						}
					}
				}

				t += frameIntervalMs
			}

			withContext(Dispatchers.Main) {
				currentProcessing = "Extracted $framesSaved frames from video"
			}
		} catch (e: Exception) {
			Log.e("ObjectDetection", "Error extracting frames from video $videoPath: ${e.message}", e)
			withContext(Dispatchers.Main) {
				currentProcessing = "Error extracting frames from video"
			}
		} finally {
			retriever.release()
		}
	}

	fun CoroutineScope.processVideo(videoPath: String) {
		// Pure video benchmark: don't keep per-frame visualizations
		// or crops, just timings. Frames are expected to already be
		// extracted into cache/ImageFrames (e.g., via extractVideoFramesToCache).
		videoBenchmarkMode = true
		videoDetTotalMs = 0
		videoOcrTotalMs = 0
		videoOcrDetTotalMs = 0
		videoOcrRotateTotalMs = 0
		videoOcrClsTotalMs = 0
		videoOcrRecTotalMs = 0
		videoTotalFrameMs = 0
		videoFrameCount = 0
		videoYoloDetCount = 0
		videoOcrDetCount = 0
		videoOcrClsCount = 0
		videoOcrRecCount = 0

		// Ensure detectors/OCR are initialized for this path as well
		if (objectDetectorHelper == null) {
			objectDetectorHelper = ObjectDetectorHelper(
				threshold = 0.2f,
				numThreads = 10,
				context = requireContext(),
				objectDetectorListener = this@BaseDetectionFragment
			)
		}
		if (paddleOCRHelper == null) {
			paddleOCRHelper = PaddleOCRHelper(requireContext())
			System.loadLibrary("opencv_java4")
			val modelPath = "models/PP-OCRv5_mobile"
			val labelPath = "labels/ppocr_keys_ocrv5.txt"
			paddleOCRHelper?.init(modelPath, labelPath)
		}

		listOfDetections.clear()

		val retriever = android.media.MediaMetadataRetriever()
		val start = SystemClock.uptimeMillis()
		var framesProcessed = 0L
		var totalDecodeMs = 0L
		var totalCopyMs = 0L

		// Values we want to keep for UI (video metadata)
		var durationMs = 0L
		var videoFpsText = "unknown"
		var totalVideoFramesText = "unknown"
		var framesToProcess = 0L

		try {
			// Use retriever only for metadata; frames come from cache/ImageFrames
			retriever.setDataSource(videoPath)

			val durationStr =
				retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
					?: "0"
			durationMs = durationStr.toLongOrNull() ?: 0L

			val captureFpsStr =
				retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
			val captureFps = captureFpsStr?.toFloatOrNull()
			val totalFramesMetaStr =
				retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)
			val totalFramesMeta = totalFramesMetaStr?.toLongOrNull()

			val videoFps = when {
				captureFps != null && captureFps > 0f -> captureFps
				totalFramesMeta != null && totalFramesMeta > 0L && durationMs > 0L ->
					(totalFramesMeta * 1000f) / durationMs.toFloat()
				else -> 0f
			}
			videoFpsText = if (videoFps > 0f) "%.2f".format(videoFps) else "unknown"
			val totalVideoFrames = totalFramesMeta ?: -1L
			totalVideoFramesText =
				if (totalVideoFrames > 0L) totalVideoFrames.toString() else "unknown"

			// Frames are now taken from cache/ImageFrames, as with Start Recording
			val imagesDir = File(requireContext().cacheDir, "ImageFrames")
			val files = imagesDir.listFiles()?.sortedBy { it.name } ?: emptyList()
			framesToProcess = files.size.toLong()

			runCatching {
				launch(Dispatchers.Main) {
					currentProcessing =
						"""
						Video loaded:
						- Duration: ${if (durationMs > 0) formatDurationMs(durationMs) else "unknown"}${if (durationMs > 0) " (${durationMs} ms)" else ""}
						- Source video FPS: $videoFpsText
						- Total frames (video): $totalVideoFramesText
						- Extracted frames to process: $framesToProcess
						""".trimIndent()
				}
			}

			files.forEachIndexed { index, file ->
				// Measure decode time (disk JPEG decode)
				val decodeStart = SystemClock.uptimeMillis()
				var bitmap: Bitmap? = null
				try {
					val options = BitmapFactory.Options().apply {
						inJustDecodeBounds = true
					}
					BitmapFactory.decodeFile(file.absolutePath, options)
					options.inSampleSize = calculateInSampleSize(options, 640, 640)
					options.inJustDecodeBounds = false
					options.inMutable = true

					bitmap = BitmapFactory.decodeFile(file.absolutePath, options)
				} catch (e: OutOfMemoryError) {
					Log.e("VideoBenchmark", "OOM decoding ${file.name}", e)
				} catch (e: Exception) {
					Log.e("VideoBenchmark", "Error decoding ${file.name}: ${e.message}", e)
				}
				val decodeEnd = SystemClock.uptimeMillis()
				totalDecodeMs += (decodeEnd - decodeStart)

				if (bitmap != null) {
					// Measure bitmap copy time before detection
					val copyStart = SystemClock.uptimeMillis()
					val mutable = bitmap.copy(bitmap.config ?: Bitmap.Config.ARGB_8888, true)
					val copyEnd = SystemClock.uptimeMillis()
					totalCopyMs += (copyEnd - copyStart)

					Log.d(
						"VideoBenchmark",
						"Cached frame $index from ${file.name}: ${mutable.width}x${mutable.height}"
					)
					detectObject(mutable, fileName = file.nameWithoutExtension)
					bitmap.recycle()
					mutable.recycle()
					framesProcessed++
				}

				// Update progress on screen while processing
				val processedFrames = framesProcessed
				val elapsedSoFar = SystemClock.uptimeMillis() - start
				val effectiveFpsSoFar =
					if (elapsedSoFar > 0 && processedFrames > 0)
						processedFrames * 1000f / elapsedSoFar
					else 0f
				val progressPercent =
					if (framesToProcess > 0L)
						(processedFrames.toFloat() * 100f / framesToProcess.toFloat())
					else 0f

				// For video benchmark, also show running averages
				val framesCountSoFar = if (videoBenchmarkMode) videoFrameCount else 0L
				val avgDetSoFar: Float
				val avgOcrSoFar: Float
				val avgOcrDetSoFar: Float
				val avgOcrRotateSoFar: Float
				val avgOcrClsSoFar: Float
				val avgOcrRecSoFar: Float
				val avgFrameTotalSoFar: Float
				val yoloDetSoFar: Long
				val ocrDetSoFar: Long
				val ocrClsSoFar: Long
				val ocrRecSoFar: Long
				if (videoBenchmarkMode && framesCountSoFar > 0L) {
					avgDetSoFar = videoDetTotalMs.toFloat() / framesCountSoFar.toFloat()
					avgOcrSoFar = videoOcrTotalMs.toFloat() / framesCountSoFar.toFloat()
					avgOcrDetSoFar = videoOcrDetTotalMs.toFloat() / framesCountSoFar.toFloat()
					avgOcrRotateSoFar = videoOcrRotateTotalMs.toFloat() / framesCountSoFar.toFloat()
					avgOcrClsSoFar = videoOcrClsTotalMs.toFloat() / framesCountSoFar.toFloat()
					avgOcrRecSoFar = videoOcrRecTotalMs.toFloat() / framesCountSoFar.toFloat()
					avgFrameTotalSoFar = videoTotalFrameMs.toFloat() / framesCountSoFar.toFloat()
					yoloDetSoFar = videoYoloDetCount
					ocrDetSoFar = videoOcrDetCount
					ocrClsSoFar = videoOcrClsCount
					ocrRecSoFar = videoOcrRecCount
				} else {
					avgDetSoFar = 0f
					avgOcrSoFar = 0f
					avgOcrDetSoFar = 0f
					avgOcrRotateSoFar = 0f
					avgOcrClsSoFar = 0f
					avgOcrRecSoFar = 0f
					avgFrameTotalSoFar = 0f
					yoloDetSoFar = 0L
					ocrDetSoFar = 0L
					ocrClsSoFar = 0L
					ocrRecSoFar = 0L
				}

				runCatching {
					launch(Dispatchers.Main) {
						currentProcessing = buildString {
							val progressText = String.format("%.1f", progressPercent)
							val effFpsText = String.format("%.2f", effectiveFpsSoFar)
							val avgDetText = String.format("%.2f", avgDetSoFar)
							val avgOcrText = String.format("%.2f", avgOcrSoFar)
							val avgOcrDetText = String.format("%.2f", avgOcrDetSoFar)
							val avgOcrRotateText = String.format("%.2f", avgOcrRotateSoFar)
							val avgOcrClsText = String.format("%.2f", avgOcrClsSoFar)
							val avgOcrRecText = String.format("%.2f", avgOcrRecSoFar)
							val avgFrameTotalText = String.format("%.2f", avgFrameTotalSoFar)
							val avgDecodeSoFar = if (processedFrames > 0L)
								totalDecodeMs.toFloat() / processedFrames.toFloat() else 0f
							val avgCopySoFar = if (processedFrames > 0L)
								totalCopyMs.toFloat() / processedFrames.toFloat() else 0f
							val avgDecodeText = String.format("%.2f", avgDecodeSoFar)
							val avgCopyText = String.format("%.2f", avgCopySoFar)

							appendLine("Processing video (cached frames):")
							appendLine(
								"- Frame: $processedFrames / $framesToProcess " +
									"(${progressText}%)"
							)
							appendLine(
								"- Effective processing speed so far: " +
									"${effFpsText} fps"
							)
							if (durationMs > 0) {
								appendLine(
									"- Video duration: ${formatDurationMs(durationMs)} (${durationMs} ms)"
								)
							}
							appendLine("- Source video FPS: $videoFpsText")
							appendLine("- Total frames (video): $totalVideoFramesText")
							if (processedFrames > 0L) {
								appendLine(
									"- Decode time so far: ${totalDecodeMs} ms (avg ${avgDecodeText} ms/frame)"
								)
								appendLine(
									"- Copy time so far: ${totalCopyMs} ms (avg ${avgCopyText} ms/frame)"
								)
							}

							if (videoBenchmarkMode) {
								if (framesCountSoFar > 0L) {
									appendLine(
										"- Detections so far: YOLO=$yoloDetSoFar, OCR det=$ocrDetSoFar, OCR cls=$ocrClsSoFar, OCR rec=$ocrRecSoFar"
									)
									appendLine(
										"- Avg det time so far: ${avgDetText} ms/frame"
									)
									appendLine(
										"- Avg OCR time so far: ${avgOcrText} ms/frame"
									)
									appendLine(
										"- Avg OCR det time so far: " +
											"${avgOcrDetText} ms/frame"
									)
									appendLine(
										"- Avg OCR rotation time so far: " +
											"${avgOcrRotateText} ms/frame"
									)
									appendLine(
										"- Avg OCR classification time so far: " +
											"${avgOcrClsText} ms/frame"
									)
									appendLine(
										"- Avg OCR recognizer time so far: " +
											"${avgOcrRecText} ms/frame"
									)
									appendLine(
										"- Avg total pipeline time so far " +
											"(detector + OCR): ${avgFrameTotalText} ms/frame"
									)
								} else {
									appendLine(
										"- Benchmark stats not available yet: 0 frames with completed detector+OCR."
									)
								}
							}
						}
					}
				}
			}
		} catch (e: Exception) {
			Log.e("ObjectDetection", "Error processing cached frames for video $videoPath: ${e.message}", e)
		} finally {
			retriever.release()
			val elapsed = SystemClock.uptimeMillis() - start
			val fps = if (elapsed > 0 && framesProcessed > 0)
				framesProcessed * 1000f / elapsed
			else 0f

			// Aggregate per-frame times from detections we collected
			val frameCount: Int
			val totalDetMs: Long
			val totalOcrMs: Long
			val totalOcrDetMs: Long
			val totalOcrRotateMs: Long
			val totalOcrClsMs: Long
			val totalOcrRecMs: Long
			val totalFrameMs: Long
			val totalYoloDet: Long
			val totalOcrDet: Long
			val totalOcrCls: Long
			val totalOcrRec: Long
			if (videoBenchmarkMode) {
				frameCount = videoFrameCount.toInt()
				totalDetMs = videoDetTotalMs
				totalOcrMs = videoOcrTotalMs
				totalOcrDetMs = videoOcrDetTotalMs
				totalOcrRotateMs = videoOcrRotateTotalMs
				totalOcrClsMs = videoOcrClsTotalMs
				totalOcrRecMs = videoOcrRecTotalMs
				totalFrameMs = videoTotalFrameMs
				totalYoloDet = videoYoloDetCount
				totalOcrDet = videoOcrDetCount
				totalOcrCls = videoOcrClsCount
				totalOcrRec = videoOcrRecCount
			} else {
				frameCount = listOfDetections.size
				totalDetMs = listOfDetections.sumOf { it.inferenceTime }
				totalOcrMs = listOfDetections.sumOf { it.ocrTime }
				totalOcrDetMs = listOfDetections.sumOf { it.ocrDetTime }
				totalOcrRotateMs = listOfDetections.sumOf { it.ocrRotateTime }
				totalOcrClsMs = listOfDetections.sumOf { it.ocrClsTime }
				totalOcrRecMs = listOfDetections.sumOf { it.ocrRecTime }
				totalFrameMs = listOfDetections.sumOf { it.totalTime }
				totalYoloDet = listOfDetections.sumOf { it.detections.size.toLong() }
				totalOcrDet = listOfDetections.sumOf { it.ocrDetections.size.toLong() }
				// In non-benchmark modes we don't distinguish cls/rec counts, reuse det count
				totalOcrCls = totalOcrDet
				totalOcrRec = totalOcrDet
			}
			val avgDetMs = if (frameCount > 0) totalDetMs.toFloat() / frameCount else 0f
			val avgOcrMs = if (frameCount > 0) totalOcrMs.toFloat() / frameCount else 0f
			val avgOcrDetMs = if (frameCount > 0) totalOcrDetMs.toFloat() / frameCount else 0f
			val avgOcrRotateMs = if (frameCount > 0) totalOcrRotateMs.toFloat() / frameCount else 0f
			val avgOcrClsMs = if (frameCount > 0) totalOcrClsMs.toFloat() / frameCount else 0f
			val avgOcrRecMs = if (frameCount > 0) totalOcrRecMs.toFloat() / frameCount else 0f
			val avgFrameTotalMs = if (frameCount > 0) totalFrameMs.toFloat() / frameCount else 0f

			runCatching {
				launch(Dispatchers.Main) {
					currentProcessing =
						"""
						Video processed (cached frames):
						- Frames with detections: $frameCount
						- Total time: ${elapsed} ms (~${"%.2f".format(fps)} fps over $framesProcessed frames)
						- Avg object detection time: ${"%.2f".format(avgDetMs)} ms/frame
						- Avg OCR time: ${"%.2f".format(avgOcrMs)} ms/frame
						- Avg OCR det time: ${"%.2f".format(avgOcrDetMs)} ms/frame
						- Avg OCR rotation time: ${"%.2f".format(avgOcrRotateMs)} ms/frame
						- Avg OCR classification time: ${"%.2f".format(avgOcrClsMs)} ms/frame
						- Avg OCR recognizer time: ${"%.2f".format(avgOcrRecMs)} ms/frame
						- Avg total pipeline time (detector + OCR): ${"%.2f".format(avgFrameTotalMs)} ms/frame
						- Decode time total (JPEG): ${totalDecodeMs} ms
						- Copy time total: ${totalCopyMs} ms
						- Model pipeline total (det+OCR): ${totalFrameMs} ms
						- Total detections: YOLO=$totalYoloDet, OCR det=$totalOcrDet, OCR cls=$totalOcrCls, OCR rec=$totalOcrRec
						- Video duration: ${if (durationMs > 0) formatDurationMs(durationMs) else "unknown"}${if (durationMs > 0) " (${durationMs} ms)" else ""}
						- Source video FPS: $videoFpsText
						- Total frames (video): $totalVideoFramesText
						- Extracted frames processed: $framesProcessed
						""".trimIndent()
				}
			}

			// Reset benchmark mode
			videoBenchmarkMode = false
		}
	}

	private fun formatDurationMs(durationMs: Long): String {
		val totalSeconds = durationMs / 1000
		val ms = durationMs % 1000
		val seconds = totalSeconds % 60
		val minutes = (totalSeconds / 60) % 60
		val hours = totalSeconds / 3600

		return if (hours > 0) {
			String.format("%d:%02d:%02d.%03d", hours, minutes, seconds, ms)
		} else {
			String.format("%02d:%02d.%03d", minutes, seconds, ms)
		}
	}

	private fun detectObject(bitmap: Bitmap, fileName: String = "") {
		objectDetectorHelper?.detect(bitmap, 0, fileName)
	}

	fun convertMatToBitmap(mat: Mat): Bitmap {
		val bitmap = Bitmap.createBitmap(mat.cols(), mat.rows(), Bitmap.Config.ARGB_8888)
		Utils.matToBitmap(mat, bitmap) // Converts Mat to Bitmap
		return bitmap
	}

	suspend fun copyRawResourceToFile(context: Context, resId: Int, fileName: String): File {
		val file = File(context.cacheDir, fileName)

		if (!file.exists()) {
			val inputStream = context.resources.openRawResource(resId)
			val outputStream = FileOutputStream(file)

			val buffer = ByteArray(1024)
			var bytesRead: Int
			while (inputStream.read(buffer).also { bytesRead = it } != -1) {
				outputStream.write(buffer, 0, bytesRead)
			}

			inputStream.close()
			outputStream.close()
		}

		return file
	}


	fun create5000RandomDetectionResults(): List<DetectionResultImagePath> {
		val results = mutableListOf<DetectionResultImagePath>()

		// Sample labels from your metadata
		val availableLabels = listOf(
			"Mini Map", "Player Health Bar", "FPP-TPP Switch Option", "Backpack",
			"Remaining Players Count", "Knockdown Message", "Gun Kill Message",
			"Teammate List", "Player Outfit", "Finished Players Count", "Parachute",
			"Turn Left", "Turn Right", "Speed Up", "Speed Down", "In Vehicle",
			"Date and Time", "Selected Mode", "Glider", "Alive Teammates",
			"Dead Teammates", "Disconnected Player", "Recalls Available",
			"Throwable Equipments/Item", "Energy Drink", "Health Kit", "Med Kit",
			"Bandages", "Battery and Latency", "Horn", "Location Marker",
			"Free Look Eye", "Message/Quick Chat Option", "Safe Zone Timer",
			"M416", "Vehicle Speed", "Fire Button", "Left Fire Button",
			"Scope In/Out", "UMP45", "Jump", "Reload", "Settings", "Joystick"
		)

		// Sample OCR texts
		val sampleOcrTexts = listOf(
			"Players in Area: 16", "23m", "FPp", "Remaining 95", "Eliminations 2",
			"sE3s eyGHOSTySD", "TVASA Fatih", "JKBzHarmony", "P MRa SELİM'",
			"Spooky Soir ee -Erangel- Ranked", "th 4", "gel-Ranked", "13",
			"Health: 100", "Ammo: 30/90", "Zone Timer: 2:30", "Speed: 45 km/h",
			"Altitude: 150m", "Distance: 1.2km", "Teammates: 3/4", "Rank: #25"
		)

		repeat(5000) { index ->
			val timestamp = (System.currentTimeMillis() + index * 1000).toString()
			val imagePath =
				"/data/user/0/org.tensorflow.lite.examples.objectdetection/cache/ImageFramesResult/${timestamp}.jpg"

			// Generate random number of detections (1-8 per image)
			val numDetections = Random.nextInt(1, 9)
			val detections = mutableListOf<ObjectDetection>()

			repeat(numDetections) {
				// Random bounding box coordinates
				val left = Random.nextFloat() * 600f
				val top = Random.nextFloat() * 600f
				val right = left + Random.nextFloat() * (640f - left)
				val bottom = top + Random.nextFloat() * (640f - top)
				val boundingBox = RectF(left, top, right, bottom)

				// Random category
				val label = availableLabels.random()
				val confidence = Random.nextFloat() * 0.4f + 0.5f // 0.5 to 0.9
				val category = Category(label, confidence)

				// Random OCR blocks (0-15 blocks per detection)
				val numOcrBlocks = Random.nextInt(0, 16)
				val ocrBlocks = mutableListOf<OcrBlock>()

				repeat(numOcrBlocks) {
					val ocrLeft =
						Random.nextFloat() * 1500f - 10f // can be negative as in your data
					val ocrTop = Random.nextFloat() * 110f
					val ocrRight = ocrLeft + Random.nextFloat() * 200f + 10f
					val ocrBottom = ocrTop + Random.nextFloat() * 50f + 5f
					val ocrRect = RectF(ocrLeft, ocrTop, ocrRight, ocrBottom)
					val ocrText = sampleOcrTexts.random()

					ocrBlocks.add(OcrBlock(ocrText, ocrRect))
				}

				// Random main OCR text (can be empty)
				val mainOcrText = if (Random.nextBoolean()) {
					sampleOcrTexts.take(Random.nextInt(1, 4)).joinToString("\n")
				} else {
					""
				}

				detections.add(ObjectDetection(boundingBox, category, mainOcrText, ocrBlocks))
			}

			// Random image dimensions
			val width = if (Random.nextBoolean()) 640 else Random.nextInt(600, 2500)
			val height = if (Random.nextBoolean()) 640 else Random.nextInt(600, 1500)

			// Random inference time
			val inferenceTime = Random.nextLong(500, 2000)

			results.add(
				DetectionResultImagePath(
					timeStamp = timestamp,
					imagePath = imagePath,
					ocrImagePath = "",
					detections = detections,
					emptyList(),
					width = width,
					height = height,
					inferenceTime = inferenceTime
				)
			)
		}



		listOfDetections.addAll(results)
		return results
	}


	suspend fun copyContentToFile(context: Context, uri: Uri, fileName: String): File {
		val file = File(context.cacheDir, fileName)
		if (file.exists()) {
			//delete file
			file.delete()
		}
		val inputStream = context.contentResolver.openInputStream(uri)
		val outputStream = FileOutputStream(file)

		try {
			val buffer = ByteArray(1024)
			var bytesRead: Int
			while (inputStream?.read(buffer).also { bytesRead = it ?: -1 } != -1) {
				outputStream.write(buffer, 0, bytesRead)
			}
		} catch (e: Exception) {
			Log.e("ObjectDetection", "Error copying content to file: ${e.message}")
		} finally {
			inputStream?.close()
			outputStream?.close()
		}
		return file
	}

	fun drawDetections(
		bitmap: Bitmap,
		detections: List<ObjectDetection>,
		fileName: String = ""
	): String {
		val canvas = Canvas(bitmap)

		// Paint for bounding boxes
		val boxPaint = Paint().apply {
			style = Paint.Style.STROKE
			strokeWidth = 6f
		}

		// Paint for text
		val textPaint = Paint().apply {
			color = Color.WHITE
			textSize = 30f
			isAntiAlias = true
			typeface = Typeface.DEFAULT_BOLD
		}

		// Paint for background
		val bgPaint = Paint().apply {
			style = Paint.Style.FILL
			isAntiAlias = true
		}

		val scaleX = bitmap.width.toFloat() / 640f
		val scaleY = bitmap.height.toFloat() / 640f

		val random = java.util.Random()

		detections.forEach { detection ->
			val box = detection.boundingBox

			// Scale bounding box
			val scaledLeft = box.left * scaleX
			val scaledTop = box.top * scaleY
			val scaledRight = box.right * scaleX
			val scaledBottom = box.bottom * scaleY

			// Label text
			val labelText = "${detection.category.label} (${
				String.format(
					"%.2f",
					detection.category.confidence
				)
			})"

			// Measure text bounds
			val textBounds = Rect()
			textPaint.getTextBounds(labelText, 0, labelText.length, textBounds)

			val padding = 8
			val textX = scaledLeft + 110
			val textY = scaledTop + 140  // y is baseline, not top

			// Calculate background rectangle for the text
			val bgLeft = textX - padding
			val bgTop = textY + textBounds.top - padding
			val bgRight = textX + textBounds.width() + padding
			val bgBottom = textY + textBounds.bottom + padding

			// Set a random background color (semi-transparent)
			bgPaint.color = Color.argb(
				230, // Alpha
				50 + random.nextInt(206),
				50 + random.nextInt(206),
				50 + random.nextInt(206)
			)
			boxPaint.color = bgPaint.color

			// Draw background and then text
			canvas.drawRect(bgLeft, bgTop, bgRight, bgBottom, bgPaint)
			canvas.drawText(labelText, textX, textY, textPaint)

			// Draw bounding box
			canvas.drawRect(scaledLeft, scaledTop, scaledRight, scaledBottom, boxPaint)
		}

		// Save processed bitmap to cache directory
		val bitmapFile = saveBitmapToFile(bitmap, fileName = fileName)
		return bitmapFile.absolutePath
	}

	fun drawOcrDetections(
		bitmap: Bitmap,
		ocrDetections: List<OcrResultModel>,
		fileName: String = ""
	): String {
		if (ocrDetections.isEmpty()) {
			return saveBitmapToFile(bitmap, fileName = "${fileName}_ocr").absolutePath
		}

		val canvas = Canvas(bitmap)

		val boxPaint = Paint().apply {
			style = Paint.Style.STROKE
			strokeWidth = 4f
		}

		val textPaint = Paint().apply {
			color = Color.WHITE
			textSize = 28f
			isAntiAlias = true
			typeface = Typeface.DEFAULT_BOLD
		}

		val bgPaint = Paint().apply {
			style = Paint.Style.FILL
			isAntiAlias = true
		}

		val random = java.util.Random()

		ocrDetections.forEach { result ->
			if (result.points.isEmpty()) return@forEach

			// Build polygon path
			val path = Path()
			path.moveTo(result.points[0].x.toFloat(), result.points[0].y.toFloat())
			for (i in 1 until result.points.size) {
				val p = result.points[i]
				path.lineTo(p.x.toFloat(), p.y.toFloat())
			}
			path.close()

			// Compute bounding rect for text placement
			var minX = Float.MAX_VALUE
			var minY = Float.MAX_VALUE
			var maxX = Float.MIN_VALUE
			var maxY = Float.MIN_VALUE
			result.points.forEach { p ->
				if (p.x < minX) minX = p.x.toFloat()
				if (p.y < minY) minY = p.y.toFloat()
				if (p.x > maxX) maxX = p.x.toFloat()
				if (p.y > maxY) maxY = p.y.toFloat()
			}

			val labelText = if (result.label.isNotBlank()) {
				result.label
			} else {
				""
			}

			// Random color per OCR box
			bgPaint.color = Color.argb(
				220,
				50 + random.nextInt(206),
				50 + random.nextInt(206),
				50 + random.nextInt(206)
			)
			boxPaint.color = bgPaint.color

			// Draw polygon and semi-transparent fill
			val fillPaint = Paint(bgPaint).apply { alpha = 60 }
			canvas.drawPath(path, fillPaint)
			canvas.drawPath(path, boxPaint)

			if (labelText.isNotEmpty()) {
				val textBounds = Rect()
				textPaint.getTextBounds(labelText, 0, labelText.length, textBounds)

				val padding = 8
				val textX = minX
				val textY = (minY - 4).coerceAtLeast(textBounds.height().toFloat() + padding)

				val bgLeft = textX - padding
				val bgTop = textY + textBounds.top - padding
				val bgRight = textX + textBounds.width() + padding
				val bgBottom = textY + textBounds.bottom + padding

				canvas.drawRect(bgLeft, bgTop, bgRight, bgBottom, bgPaint)
				canvas.drawText(labelText, textX, textY, textPaint)
			}
		}

		val file = saveBitmapToFile(bitmap, fileName = "${fileName}_ocr")
		return file.absolutePath
	}

	private fun cropDetectionPatches(
		source: Bitmap,
		detections: List<ObjectDetection>,
		fileName: String
	): List<String> {
		val paths = mutableListOf<String>()
		// Assume detection boxes are in 640x640 model space, as in drawDetections()
		val scaleX = source.width.toFloat() / 640f
		val scaleY = source.height.toFloat() / 640f

		for ((index, detection) in detections.withIndex()) {
			val box = detection.boundingBox

			var left = (box.left * scaleX).toInt()
			var top = (box.top * scaleY).toInt()
			var right = (box.right * scaleX).toInt()
			var bottom = (box.bottom * scaleY).toInt()

			left = left.coerceIn(0, source.width - 1)
			right = right.coerceIn(left + 1, source.width)
			top = top.coerceIn(0, source.height - 1)
			bottom = bottom.coerceIn(top + 1, source.height)

			val width = right - left
			val height = bottom - top

			if (width <= 1 || height <= 1) {
				paths.add("")
				continue
			}

			try {
				val crop = Bitmap.createBitmap(source, left, top, width, height)
				val file = saveBitmapToFile(crop, "${fileName}_det_patch_$index")
				crop.recycle()
				paths.add(file.absolutePath)
			} catch (e: Exception) {
				Log.e("ObjectDetection", "Error cropping detection patch", e)
				paths.add("")
			}
		}
		return paths
	}

	private fun cropOcrPatches(
		source: Bitmap,
		ocrDetections: List<OcrResultModel>,
		fileName: String
	): List<String> {
		val paths = mutableListOf<String>()
		for ((index, result) in ocrDetections.withIndex()) {
			if (result.points.isEmpty()) {
				paths.add("")
				continue
			}

			var minX = Float.MAX_VALUE
			var minY = Float.MAX_VALUE
			var maxX = Float.MIN_VALUE
			var maxY = Float.MIN_VALUE

			result.points.forEach { p ->
				if (p.x < minX) minX = p.x.toFloat()
				if (p.y < minY) minY = p.y.toFloat()
				if (p.x > maxX) maxX = p.x.toFloat()
				if (p.y > maxY) maxY = p.y.toFloat()
			}

			var left = minX.toInt().coerceIn(0, source.width - 1)
			var top = minY.toInt().coerceIn(0, source.height - 1)
			var right = maxX.toInt().coerceIn(left + 1, source.width)
			var bottom = maxY.toInt().coerceIn(top + 1, source.height)

			val width = right - left
			val height = bottom - top

			if (width <= 1 || height <= 1) {
				paths.add("")
				continue
			}

			try {
				val crop = Bitmap.createBitmap(source, left, top, width, height)
				val file = saveBitmapToFile(crop, "${fileName}_ocr_patch_$index")
				crop.recycle()
				paths.add(file.absolutePath)
			} catch (e: Exception) {
				Log.e("ObjectDetection", "Error cropping OCR patch", e)
				paths.add("")
			}
		}
		return paths
	}


//    fun drawDetections(bitmap: Bitmap, detections: List<ObjectDetection>, fileName: String = ""): String {
//        val canvas = Canvas(bitmap)
//        val paint = Paint().apply {
//            color = Color.WHITE
//            style = Paint.Style.STROKE
//            strokeWidth = 3f
//        }
//
//
//        // Get scaling factors from model input (640x640) to actual bitmap size
//        val scaleX = bitmap.width.toFloat() / 640f
//        val scaleY = bitmap.height.toFloat() / 640f
//
//        detections.forEach { detection ->
//            val box = detection.boundingBox
//
//            // Scale bounding box coordinates from 640x640 to bitmap dimensions
//            val scaledLeft = box.left * scaleX
//            val scaledTop = box.top * scaleY
//            val scaledRight = box.right * scaleX
//            val scaledBottom = box.bottom * scaleY
//
//            // Draw text
//            paint.textSize = 30f
//            canvas.drawText(
//                "${detection.category.label} (${String.format("%.2f", detection.category.confidence)})",
//                scaledLeft + 10,
//                scaledTop + 50,
//                paint
//            )
//
//            // Draw bounding box with scaled coordinates
//            canvas.drawRect(scaledLeft, scaledTop, scaledRight, scaledBottom, paint)
//        }
//
//        // Save processed bitmap to cache directory
//        val bitmapFile= saveBitmapToFile(bitmap, fileName = fileName)
//        return bitmapFile.absolutePath
//    }

	override fun onError(error: String) {
		activity?.runOnUiThread {
			Toast.makeText(requireContext(), error, Toast.LENGTH_SHORT).show()
		}
	}

	fun requestOverlayPermission(): Boolean {
		return if (!Settings.canDrawOverlays(requireContext())) {
			val intent = Intent(
				Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
				"package:${requireContext().packageName}".toUri()
			)
			startActivityForResult(intent, 1001)
			false
		} else {
			true
		}
	}

	val objectDetections = listOf(
		ObjectDetection(
			RectF(23f, 4f, 111f, 27f),
			Category("hc_player_data", 0.5f),
			"",
			emptyList()
		),

		ObjectDetection(
			RectF(550f, 600f, 630f, 640f),
			Category("hc_match_type", 0.5f),
			"",
			emptyList()

		),

		ObjectDetection(
			RectF(83f, 620f, 220f, 640f),
			Category("hc_date_time", 0.5f),
			"",
			emptyList()
		),

		ObjectDetection(
			RectF(292f, 469f, 346f, 495f),
			Category("hc_assist", 0.5f),
			"",
			emptyList()
		),

		)
	val ocrHelper = OCRHelper()

	override fun onResults(
		results: List<ObjectDetection>,
		inferenceTime: Long,
		imageHeight: Int,
		imageWidth: Int,
		bitmap: Bitmap,
		fileName: String
	) {
		val baseBitmap = bitmap.copy(bitmap.config ?: Bitmap.Config.ARGB_8888, true)
		Log.d("detectionbgmi", results.joinToString { it.toString() + "\n" })

		// Lazy-load OCR class config from assets
		if (ocrClassConfig == null) {
			ocrClassConfig = OcrClassConfig.loadFromAssets(requireContext())
		}

		// Run OCR per YOLO/object detection region:
		// we skip Paddle's detector and treat each box as a text patch.
		val ocrDetections = mutableListOf<OcrResultModel>()
		// Per-detection OCR aggregation to populate ObjectDetection.ocrText / ocrBlocks
		val detectionOcrTexts = MutableList(results.size) { "" }
		val detectionOcrBlocks = MutableList(results.size) { emptyList<OcrBlock>() }
		var ocrTotalTime = 0L
		var ocrDetTime = 0L
		var ocrRotateTime = 0L
		var ocrClsTime = 0L
		var ocrRecTime = 0L

		if (paddleOCRHelper != null && paddleOCRHelper?.isLoaded == true) {
			// Detection boxes are in 640x640 model space; rescale to full image
			val scaleX = baseBitmap.width.toFloat() / 640f
			val scaleY = baseBitmap.height.toFloat() / 640f

			for ((index, det) in results.withIndex()) {
				// Optionally filter which classes go to OCR
				val label = det.category.label
				if (ocrClassConfig?.shouldRun(label) == false) {
					continue
				}

				val box = det.boundingBox

				var left = (box.left * scaleX).toInt()
				var top = (box.top * scaleY).toInt()
				var right = (box.right * scaleX).toInt()
				var bottom = (box.bottom * scaleY).toInt()

				left = left.coerceIn(0, baseBitmap.width - 1)
				top = top.coerceIn(0, baseBitmap.height - 1)
				right = right.coerceIn(left + 1, baseBitmap.width)
				bottom = bottom.coerceIn(top + 1, baseBitmap.height)

				val width = right - left
				val height = bottom - top

				if (width <= 1 || height <= 1) {
					continue
				}

				try {
					val crop = Bitmap.createBitmap(baseBitmap, left, top, width, height)

					// Only recognition (no detection) on the YOLO patch.
					val ocrPair = paddleOCRHelper?.runOCR(crop, OCRStage.RECOGNIZE)
					val perBoxDetections = ocrPair?.second ?: emptyList()

					// Accumulate native timing stats per box.
					val times = paddleOCRHelper?.getLastTimes()
					if (times != null && times.size >= 5) {
						ocrTotalTime += times[0].toLong()
						ocrDetTime += times[1].toLong()
						ocrRotateTime += times[2].toLong()
						ocrClsTime += times[3].toLong()
						ocrRecTime += times[4].toLong()
					}

					// Map OCR points into full-image coordinates; if none,
					// approximate them with the YOLO bounding box.
					perBoxDetections.forEach { r ->
						if (r.points.isEmpty()) {
							r.addPoints(left, top)
							r.addPoints(right, top)
							r.addPoints(right, bottom)
							r.addPoints(left, bottom)
						} else {
							r.points.forEach { p ->
								p.x += left
								p.y += top
							}
						}
					}

					ocrDetections.addAll(perBoxDetections)

					// Aggregate text and blocks per detection so that detections[]
					// in the JSON carry OCR recognition outputs as well.
					if (perBoxDetections.isNotEmpty()) {
						val blocks = mutableListOf<OcrBlock>()
						val texts = mutableListOf<String>()
						perBoxDetections.forEach { r ->
							if (r.label.isNotBlank()) {
								texts.add(r.label)
								// Build a bounding rect for this OCR result
								var minX = Float.MAX_VALUE
								var minY = Float.MAX_VALUE
								var maxX = Float.MIN_VALUE
								var maxY = Float.MIN_VALUE
								r.points.forEach { p ->
									if (p.x < minX) minX = p.x.toFloat()
									if (p.y < minY) minY = p.y.toFloat()
									if (p.x > maxX) maxX = p.x.toFloat()
									if (p.y > maxY) maxY = p.y.toFloat()
								}
								blocks.add(OcrBlock(r.label, RectF(minX, minY, maxX, maxY)))
							}
						}

						val combinedText = texts.joinToString("\n").trim()
						if (combinedText.isNotEmpty()) {
							detectionOcrTexts[index] = combinedText
							detectionOcrBlocks[index] = blocks
						}
					}

					crop.recycle()
				} catch (e: Exception) {
					Log.e("ObjectDetection", "Error running OCR on detection crop", e)
				}
			}
		}

		// Build enriched detections with OCR text/blocks attached where available.
		val enrichedResults = results.mapIndexed { idx, det ->
			val txt = detectionOcrTexts.getOrNull(idx).orEmpty()
			val blocks = detectionOcrBlocks.getOrNull(idx) ?: emptyList()
			if (txt.isNotEmpty() || blocks.isNotEmpty()) {
				det.copy(
					ocrText = txt,
					ocrBlocks = blocks
				)
			} else {
				det
			}
		}

		val completeResults =
			if (enrichedResults.isNotEmpty()) enrichedResults + (objectDetections) else enrichedResults

		val totalTime = inferenceTime + ocrTotalTime

		// In video benchmark mode, always collect timing statistics for this frame.
		if (videoBenchmarkMode) {
			videoDetTotalMs += inferenceTime
			videoOcrTotalMs += ocrTotalTime
			videoOcrDetTotalMs += ocrDetTime
			videoOcrRotateTotalMs += ocrRotateTime
			videoOcrClsTotalMs += ocrClsTime
			videoOcrRecTotalMs += ocrRecTime
			videoTotalFrameMs += totalTime
			videoFrameCount += 1
			// Count detections/regions flowing through stages for stats
			videoYoloDetCount += results.size.toLong()
			val ocrRegionCount = ocrDetections.size.toLong()
			videoOcrDetCount += ocrRegionCount
			// In FULL mode, classifier and recognizer see the same regions
			videoOcrClsCount += ocrRegionCount
			videoOcrRecCount += ocrRegionCount
		}

		// Update per-session aggregates (used e.g. for Screen Recording stats).
		sessionDetTotalMs += inferenceTime
		sessionOcrTotalMs += ocrTotalTime
		sessionTotalFrameMs += totalTime
		sessionFrameCount += 1
		sessionYoloDetCount += results.size.toLong()
		val ocrRegionCountSession = ocrDetections.size.toLong()
		sessionOcrDetCount += ocrRegionCountSession
		sessionOcrRecCount += ocrRegionCountSession

		// If visualization is disabled (e.g., for pure benchmarking),
		// still record per-frame results into listOfDetections for JSON,
		// but skip all drawing, cropping, and extra file I/O.
		if (!enableVisualization) {
			activity?.runOnUiThread {
				listOfDetections.add(
					DetectionResultImagePath(
						timeStamp = fileName,
						imagePath = "",
						ocrImagePath = "",
						detections = completeResults,
						ocrDetections = ocrDetections,
						width = imageWidth,
						height = imageHeight,
						inferenceTime = inferenceTime,
						ocrTime = ocrTotalTime,
						totalTime = totalTime,
						ocrDetTime = ocrDetTime,
						ocrRotateTime = ocrRotateTime,
						ocrClsTime = ocrClsTime,
						ocrRecTime = ocrRecTime,
						detectionCropPaths = emptyList(),
						ocrCropPaths = emptyList()
					)
				)
			}
			baseBitmap.recycle()
			return
		}

		activity?.runOnUiThread {
			val detBitmap = baseBitmap.copy(baseBitmap.config ?: Bitmap.Config.ARGB_8888, true)
			val ocrBitmap = baseBitmap.copy(baseBitmap.config ?: Bitmap.Config.ARGB_8888, true)

			val bitmapPath = drawDetections(detBitmap, completeResults, fileName)
			val ocrBitmapPath = drawOcrDetections(ocrBitmap, ocrDetections, fileName)

			val detectionCrops = cropDetectionPatches(baseBitmap, completeResults, fileName)
			val ocrCrops = cropOcrPatches(baseBitmap, ocrDetections, fileName)

			listOfDetections.add(
				DetectionResultImagePath(
					fileName,
					bitmapPath,
					ocrBitmapPath,
					completeResults,
					ocrDetections,
					imageWidth,
					imageHeight,
					inferenceTime = inferenceTime,
					ocrTime = ocrTotalTime,
					totalTime = totalTime,
					ocrDetTime = ocrDetTime,
					ocrRotateTime = ocrRotateTime,
					ocrClsTime = ocrClsTime,
					ocrRecTime = ocrRecTime,
					detectionCropPaths = detectionCrops,
					ocrCropPaths = ocrCrops
				)
			)
		}



		completeResults.forEach { detection ->
			Log.d(
				"ObjectDetection",
				"Detected: ${detection.category.label}, Confidence: ${detection.category.confidence}, Box: ${detection.boundingBox}, OCR: ${detection.ocrText}"
			)
		}
		Log.d(
			"ObjectDetection",
			"--------------------------------------------------------------------------------"
		)
	}

	abstract fun onButtonClick()

	fun saveBitmapToFile(bitmap: Bitmap, fileName: String? = null): File {
		val dir = File(requireContext().cacheDir, "ImageFramesResult")

		if (!dir.exists()) dir.mkdirs()

		val file = File(dir, "${fileName ?: System.currentTimeMillis()}.jpg")

		FileOutputStream(file).use { out ->
			bitmap.compress(Bitmap.CompressFormat.JPEG, 50, out)
		}
		return file
	}

}


private fun calculateInSampleSize(
	options: BitmapFactory.Options,
	reqWidth: Int,
	reqHeight: Int
): Int {
	val (height: Int, width: Int) = options.run { outHeight to outWidth }
	var inSampleSize = 1

	if (height > reqHeight || width > reqWidth) {
		val halfHeight: Int = height / 2
		val halfWidth: Int = width / 2

		while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
			inSampleSize *= 2
		}
	}
	return inSampleSize
}
