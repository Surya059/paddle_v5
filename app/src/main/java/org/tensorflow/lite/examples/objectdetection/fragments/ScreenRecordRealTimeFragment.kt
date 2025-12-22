package org.tensorflow.lite.examples.objectdetection.fragments

import android.Manifest
import android.app.Activity
import android.app.ProgressDialog.show
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.hardware.display.VirtualDisplay
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.util.Log
import android.view.LayoutInflater
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContentProviderCompat.requireContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import org.tensorflow.lite.examples.objectdetection.ScreenImageRecordService
import org.tensorflow.lite.examples.objectdetection.ScreenDataProvider
import org.tensorflow.lite.examples.objectdetection.ScreenRecordService
import org.tensorflow.lite.examples.objectdetection.detectors.DetectionResultImagePath
import org.tensorflow.lite.examples.objectdetection.detectors.ObjectDetection

class ScreenRecordRealTimeFragment : BaseDetectionFragment(), ScreenDataProvider {

	private lateinit var mediaProjection: MediaProjection
	private lateinit var virtualDisplay: VirtualDisplay
	private lateinit var surfaceView: SurfaceView
	private lateinit var projectionManager: MediaProjectionManager

	private val NUM_CLASSES = 80  // Adjust based on your model

	private val isServiceStarted = AtomicBoolean(false)
	private val res = mutableListOf<String>()



	private val mediaProjectionManager by lazy {
		requireContext().getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
	}

	// DON'T leave this in production - just for testing
	private fun testOOM() {
		try {
			val bigArray = mutableListOf<ByteArray>()
			while (true) {
				bigArray.add(ByteArray(1024 * 1024)) // 1MB chunks
			}
		} catch (e: OutOfMemoryError) {
			Log.e("OOM_TEST", "OOM caught: ${e.message}")
			throw e
		}
	}


	override fun onButtonClick() {
		if (isServiceStarted.get())
			stopRecording()
		else
			startScreenRecording()
	}

	private val pickVideo =
		registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
			if (uri != null) {
				viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
					try {
						// Indicate we started handling the selected video
						launch(Dispatchers.Main) {
							isProcessing = true
							currentProcessing = "Preparing selected video..."
						}
						Log.d("ObjectDetection", "Selected video URI: ${uri.path}")
						val flag = Intent.FLAG_GRANT_READ_URI_PERMISSION
						context?.contentResolver?.takePersistableUriPermission(uri, flag)
					} catch (_: Exception) {
						// Some providers don't support persistable permissions; ignore
					}

					try {
						// Copy video from picker URI to local cache; this can take time
						launch(Dispatchers.Main) {
							currentProcessing = "Copying selected video to app storage..."
						}
						val videoFile = copyContentToFile(requireContext(), uri, "selected_video.mp4")
						val videoPath = videoFile.absolutePath
						lastVideoPath = videoPath
						launch(Dispatchers.Main) {
							currentProcessing =
								"Video selected. Press Extract Frames to sample frames, then Benchmark."
						}
					} catch (e: Exception) {
						Log.e("ObjectDetection", "Error processing selected video: ${e.message}")
					} finally {
						launch(Dispatchers.Main) {
							isProcessing = false
						}
					}
				}
			} else {
				Log.d("ObjectDetection", "No media selected")
			}
		}

	override fun onSelectVideoClick() {
		pickVideo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
	}

	override fun onExtractFramesClick(fragmentScope: CoroutineScope) {
		if (isProcessing) return
		val path = lastVideoPath
		fragmentScope.launch(Dispatchers.IO) {
			if (path == null) {
				launch(Dispatchers.Main) {
					currentProcessing = "No video selected. Please press Select Video first."
				}
				return@launch
			}
			launch(Dispatchers.Main) {
				isProcessing = true
				currentProcessing = "Extracting frames from selected video..."
			}
			listOfDetections.clear()
			extractVideoFramesToCache(path)
			launch(Dispatchers.Main) {
				isProcessing = false
			}
		}
	}

	override fun onBenchmarkClick(fragmentScope: CoroutineScope) {
		if (isProcessing) return
		val path = lastVideoPath
		fragmentScope.launch(Dispatchers.IO) {
			val imagesDir = File(requireContext().cacheDir, "ImageFrames")
			if (path == null) {
				launch(Dispatchers.Main) {
					currentProcessing = "No video selected. Please press Select Video first."
				}
				return@launch
			}
			if (!imagesDir.exists() || imagesDir.listFiles()?.isEmpty() != false) {
				launch(Dispatchers.Main) {
					currentProcessing = "No extracted frames found. Please press Extract Frames first."
				}
				return@launch
			}

			launch(Dispatchers.Main) {
				isProcessing = true
				currentProcessing = "Running benchmark on extracted frames..."
				listOfDetections.clear()
			}

			processVideo(path)

			launch(Dispatchers.Main) {
				isProcessing = false
			}
		}
	}



	private val screenRecordLauncher = registerForActivityResult(
		ActivityResultContracts.StartActivityForResult()
	) { result ->
		if (result.resultCode == Activity.RESULT_OK) {
			val data = result.data
			// Start the foreground service for media projection
			val intent = Intent(requireContext(), ScreenImageRecordService::class.java).apply {
				putExtra("resultCode", result.resultCode)
				putExtra("data", data)
			}
			requireContext().startForegroundService(intent)
			isServiceStarted.set(true)
			// Listen for completion via a callback or broadcast (not shown here)
		}
	}

	private val notificationPermissionLauncher = registerForActivityResult(
		ActivityResultContracts.RequestPermission()
	) { isGranted ->
		if (isGranted) {
			actuallyStartScreenRecording()
		} else {
			// Optionally show a message to the user
		}
	}

	private val screenRecordCompleteReceiver = object : BroadcastReceiver() {
		override fun onReceive(context: Context?, intent: Intent?) {
			if (intent?.action == "org.tensorflow.lite.examples.objectdetection.SCREEN_RECORD_COMPLETE") {
				startDetection(context)
			}
		}
	}

	private fun startDetection(context: Context?) {
		listOfDetections.clear()
		isProcessing = true
		// Run image detection on the video file (replace with your detection logic)
		viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
			Log.d("ScreenRecorder", "Processing Completed in ${1000} secs")
			val t = 1
				processImages()

			withContext(Dispatchers.Main) {
				isProcessing = false
				Log.d("ScreenRecorder", "Processing Completed in ${t / 1000} secs")
				Toast.makeText(
					context,
					"Processing Completed in ${t / 1000} secs",
					Toast.LENGTH_SHORT
				).show()
			}
		}
	}

	private fun startScreenRecording() {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
			if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS)
				!= PackageManager.PERMISSION_GRANTED
			) {
				notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
				return
			}
		}
//		if(!requestOverlayPermission()) {
//			return
//		}

		actuallyStartScreenRecording()
	}


	private fun stopRecording() {
		if (isServiceStarted.get()) {
			requireContext().stopService(Intent(requireContext(), ScreenImageRecordService::class.java))
			isServiceStarted.set(false)
			ctaText = "Start Recording"
		}
	}

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?
	): View? {


		ContextCompat.registerReceiver(
			requireContext(),
			screenRecordCompleteReceiver,
			IntentFilter("org.tensorflow.lite.examples.objectdetection.SCREEN_RECORD_COMPLETE"),
			ContextCompat.RECEIVER_NOT_EXPORTED
		)
		// Create and return a programmatically created view
		return super.onCreateView(inflater, container, savedInstanceState)
	}

	private val screenCaptureLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
		if (result.resultCode == Activity.RESULT_OK && result.data != null) {

		}
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)
		// For screen-record benchmarking, disable visualization to avoid
		// extra drawing/cropping cost, but keep ZIP export so frames and
		// detections are packaged as output.
		enableVisualization = false
		enableZipExport = true
	}

	private fun requestScreenCapturePermission() {
		isServiceStarted.set(true)
		val intent = Intent(requireContext(), ScreenImageRecordService::class.java)
//		requireContext().bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
	}

	private fun actuallyStartScreenRecording() {
		val intent = Intent(requireContext(), ScreenImageRecordService::class.java)
		requireContext().startForegroundService(intent)
		isServiceStarted.set(true)
		val projectionIntent = mediaProjectionManager.createScreenCaptureIntent()
		screenRecordLauncher.launch(projectionIntent)
		ctaText = "Stop Recording"
	}


	override fun onDestroy() {
		super.onDestroy()
	}

	override fun onDestroyView() {
		super.onDestroyView()

		try {
			requireContext().unregisterReceiver(screenRecordCompleteReceiver)
		} catch (_: Exception) {}
	}
	override fun onScreenFrameAvailable(
		results: List<ObjectDetection>,
		imageHeight: Int,
		imageWidth: Int,
		bitmap: Bitmap
	) {
		val bitmapPath = drawDetections(bitmap, results)
		viewLifecycleOwner.lifecycleScope.launch(Dispatchers.Main) {
			listOfDetections.add(
				DetectionResultImagePath(
					timeStamp = "",
					imagePath = bitmapPath,
					ocrImagePath = "",
					detections = results,
					ocrDetections = emptyList(),
					width = imageWidth,
					height = imageHeight
				)
			)
			Toast.makeText(requireContext(), results.joinToString { it.category.label }, Toast.LENGTH_SHORT).show()
		}
	}




}
