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
import android.net.Uri
import android.os.Build
import android.os.Bundle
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
import org.opencv.videoio.VideoCapture
import org.tensorflow.lite.examples.objectdetection.DetectionLog
import org.tensorflow.lite.examples.objectdetection.DetectionLogWithImages
import org.tensorflow.lite.examples.objectdetection.ObjectDetectorHelper
import org.tensorflow.lite.examples.objectdetection.detectors.DetectionResultImagePath
import org.tensorflow.lite.examples.objectdetection.detectors.ObjectDetection
import java.io.File
import java.io.FileOutputStream
import java.io.FileWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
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
import org.tensorflow.lite.examples.objectdetection.detectors.PaddleOCRHelper

abstract class BaseDetectionFragment : Fragment(), ObjectDetectorHelper.DetectorListener {

	var loading by mutableStateOf(false)
	var showResults by mutableStateOf(false)
	var isProcessing by mutableStateOf(false)
	var currentProcessing by mutableStateOf("")
	var paddleOCRHelper: PaddleOCRHelper? = null

	var objectDetectorHelper: ObjectDetectorHelper? = null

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


	val DEFAULT_FPS = 5

//	private var objectDetectorHelper: ObjectDetectorHelper? = null

	var listOfDetections = mutableStateListOf<DetectionResultImagePath>()

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
	}

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?
	): View? {
		return ComposeView(requireContext()).apply {
			setContent {
				Column {
					Column {
						if (isProcessing) {
							Row(
								modifier = Modifier
									.align(Alignment.CenterHorizontally)
									.padding(12.dp),
								verticalAlignment = Alignment.CenterVertically,
							) {
								CircularProgressIndicator(
									modifier = Modifier.size(32.dp)
								)
								Spacer(modifier = Modifier.width(26.dp))
								Text(
									text = "$currentProcessing...",
									fontSize = 16.sp
								)
							}
						}
						Row(
							modifier = Modifier
								.padding(12.dp)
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


		// Add processed images directory
		val processedImagesDir = File(requireContext().cacheDir, "ImageFramesResult")
		if (processedImagesDir.exists()) {
			itemsToZip.add(processedImagesDir)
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
					processedImagesDir.deleteRecursively()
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

		// Create JSON after all processing is complete
		withContext(Dispatchers.Main) {
			currentProcessing = "Zipping everything"
		}
		createZipWithResults()
		isProcessing = false
//		cancel()
	}


	suspend fun CoroutineScope.processImages() {
		withContext(Dispatchers.Main) {
			currentProcessing = "Spawning Data"
		}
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
					// Load with proper options to avoid OOM
					val options = BitmapFactory.Options().apply {
						inJustDecodeBounds = true
					}
					options.inSampleSize = calculateInSampleSize(options, 640, 640)

					// Calculate sample size to reduce memory usage
					options.inJustDecodeBounds = false
					options.inMutable = true // Make it mutable for Canvas

					bitmap = BitmapFactory.decodeFile(file.absolutePath, options)

					bitmap?.let {
						val bitmapCopy = it.copy(it.config!!, true)
						detectObject(bitmap = bitmapCopy, fileName = file.nameWithoutExtension)


					}

				} catch (e: OutOfMemoryError) {
					Log.e("ImageProcessing", "OOM loading ${file.name}", e)
				} finally {
					// Always recycle to free memory
					bitmap?.recycle()
				}
			}
		}

		// Create JSON after all processing is complete

		withContext(Dispatchers.Main) {
			currentProcessing = "Zipping everything"
		}
		createZipWithResults()
		currentProcessing
		isProcessing = false
//        imagesDir.deleteRecursively()
//		cancel()
	}

	suspend fun CoroutineScope.processTestImage() {
		withContext(Dispatchers.Main) {
			currentProcessing = "Processing Image"
		}
		System.loadLibrary("opencv_java4")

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

		withContext(Dispatchers.Main) {
			currentProcessing = "Zipping everything"
		}
		createZipWithResults()
		isProcessing = false

	}

	fun CoroutineScope.processVideo(videoPath: String) {
		listOfDetections.clear()
		System.loadLibrary("opencv_java4") // Load OpenCV

		val videoCapture = VideoCapture(videoPath)
		val frame = Mat()
		var frameCount = 0L

		while (videoCapture.read(frame)) {
			//only process every nth frame
			if (frameCount++ % DEFAULT_FPS != 0L) {
				continue
			}
			val aspectRatio = frame.height().toFloat() / frame.width().toFloat()

			Log.d("ObjectDetection", "Frame count: $frameCount, Frame size: ${frame.size()}")
			// Resize frame for TFLite
			Imgproc.resize(frame, frame, org.opencv.core.Size(1280.0, 1280.0 * aspectRatio))
			// Pass frame to TensorFlow Lite for object detection
			detectObject(convertMatToBitmap(frame))
		}

		videoCapture.release()
		cancel()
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
		Log.d("detectionbgmi", results.joinToString { it.toString() + "\n" })
		val completeResults = if (results.isNotEmpty()) results + (objectDetections) else results
		val ocrRegions = completeResults
			.filter { it.category.label in ocrClasses }
			.map { it.boundingBox }
		var resultsWithOcr: List<ObjectDetection> = listOf()
//
//		if (ocrRegions.isEmpty()) {
////			val bitmapPath = drawDetections(bitmap, completeResults, fileName)
//			val bitmapPath = ""
//
//			listOfDetections.add(
//				DetectionResultImagePath(
//					fileName,
//					bitmapPath,
//					completeResults,
//					imageWidth,
//					imageHeight,
//					inferenceTime = inferenceTime
//				)
//			)
//			return
//		}
//
//		ocrHelper.extractTextFromRegions(
//			requireContext(),
//			bitmap,
//			ocrRegions,
//			results.any {
//				it.category.label.equals(
//					"Player Profile",
//					ignoreCase = true
//				)
//			}
//		) { it, textBlocks ->
//			resultsWithOcr = completeResults.zip(it).map { (detection, text) ->
//				detection.copy(
//					ocrText = text,
//					ocrBlocks = textBlocks.map {
//						OcrBlock(
//							it.text,
//							it.boundingBox?.toRectF() ?: RectF()
//						)
//					})
//			}

		val ocrDetections = paddleOCRHelper?.runOCR(bitmap)

		activity?.runOnUiThread {
//				val bitmapPath = drawDetections(bitmap, completeResults, fileName)
			val bitmapPath = ""

			listOfDetections.add(
				DetectionResultImagePath(
					fileName,
					bitmapPath,
					completeResults,
					ocrDetections?.second ?: emptyList(),
					imageWidth,
					imageHeight,
					inferenceTime = inferenceTime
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
