package org.tensorflow.lite.examples.objectdetection

import android.R.attr.height
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Binder
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.delay
import org.tensorflow.lite.examples.objectdetection.detectors.ObjectDetection

class ScreenCaptureService : Service() {
	private val supervisorJob = SupervisorJob()
	private val serviceScope = CoroutineScope(Dispatchers.IO + supervisorJob)
	private var mediaProjection: MediaProjection? = null
	private var mediaRecorder: MediaRecorder? = null
	private var virtualDisplay: VirtualDisplay? = null
	private var videoFile: File? = null
	private val binder: IBinder = ScreenCaptureBinder()
	private var screenDataProvider: ScreenDataProvider? = null
	private lateinit var bitmap: Bitmap
	private var imageReader: ImageReader? = null
	private var objectDetectorHelper: ObjectDetectorHelper? = null

	companion object {
		const val ACTION_STOP_SERVICE = "ACTION_STOP_SERVICE"
	}


	override fun onBind(intent: Intent?): IBinder = binder

	override fun onCreate() {
		super.onCreate()
		createNotificationChannel()
		val notification = createNotification()
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
			startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
		} else {
			startForeground(1, notification)
		}
	}
	inner class ScreenCaptureBinder : Binder() {
		fun getService(): ScreenCaptureService = this@ScreenCaptureService
		fun setScreenDataProvider(provider: ScreenDataProvider) {
			screenDataProvider = provider
		}
	}
	override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
		val resultCode = intent?.getIntExtra("resultCode", Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
		val data = intent?.getParcelableExtra<Intent>("data")
		if(intent?.action == ACTION_STOP_SERVICE) {
			stopForeground(STOP_FOREGROUND_REMOVE)
			stopSelf()
			return START_NOT_STICKY
		}
		if (resultCode == Activity.RESULT_OK && data != null) {
			startRecording(resultCode, data)
		}
		return START_NOT_STICKY
	}

	override fun onConfigurationChanged(newConfig: Configuration) {
		super.onConfigurationChanged(newConfig)
		virtualDisplay?.release() // Release old virtual display
		setupVirtualDisplay() // Wait for UI update before recreating VirtualDisplay
	}

	override fun onDestroy() {
		super.onDestroy()
		supervisorJob.cancel()
		stopRecording()
	}

	private fun startRecording(resultCode: Int, data: Intent) {
		val metrics = resources.displayMetrics
		val density = metrics.densityDpi

		objectDetectorHelper = ObjectDetectorHelper(
			context = this,
			objectDetectorListener = object: ObjectDetectorHelper.DetectorListener {
				override fun onError(error: String) {
				}

				override fun onResults(
					results: List<ObjectDetection>,
					inferenceTime: Long,
					imageHeight: Int,
					imageWidth: Int,
					bitmap: Bitmap,
					fileName: String
				) {
					screenDataProvider?.onScreenFrameAvailable(results, imageHeight, imageWidth, bitmap)
				}

			}
		)

		videoFile = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "screen_record_${System.currentTimeMillis()}.mp4")
		Log.d("ScreenRecordService", "Video file path: ${videoFile?.absolutePath}")
//		Log.d("ScreenRecordService", "Width: $width, Height: $height, Density: $density")
		val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
		mediaProjection = projectionManager.getMediaProjection(resultCode, data)
		setupVirtualDisplay()
		startProcessing()
	}

	private fun startProcessing() {
		serviceScope.launch {
			while (isActive) {
				val image = imageReader?.acquireLatestImage()
				image?.let {
					val width = it.width
					val height = it.height
					val plane = it.planes[0]
					val buffer = plane.buffer
					val pixelStride = plane.pixelStride
					val rowStride = plane.rowStride
					val rowPadding = rowStride - pixelStride * width

					// Create bitmap
					bitmap = createBitmap(width + rowPadding / pixelStride, height)
					bitmap.copyPixelsFromBuffer(buffer)

					// Optionally crop to remove padding
					val croppedBitmap = Bitmap.createBitmap(bitmap, 0, 0, width, height)

					detectObject(croppedBitmap)

					image.close()

					delay(5_000)
				}
			}
		}
	}

	private fun detectObject(bitmap: Bitmap) {
		objectDetectorHelper?.detect(bitmap, 0)
	}

	private fun setupVirtualDisplay() {
		val width = resources.displayMetrics.widthPixels
		val height = resources.displayMetrics.heightPixels
		imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
		val density = resources.displayMetrics.densityDpi

		virtualDisplay = mediaProjection?.createVirtualDisplay(
			"ScreenCapture",
			width, height, density,
			DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
			imageReader?.surface, null, null
		)

	}
	private fun stopRecording() {
		try {
			mediaRecorder?.stop()
			mediaRecorder?.reset()
		} catch (e: Exception) {
			e.printStackTrace()
		}
		virtualDisplay?.release()
		mediaProjection?.stop()
		mediaRecorder?.release()
		mediaRecorder = null
		virtualDisplay = null
		mediaProjection = null

		// TODO: Notify fragment or activity of completion (e.g., via BroadcastReceiver)
		Log.d("ScreenRecordService", "Recording stopped. Video saved at: ${videoFile?.absolutePath}")
		// Optionally, you can send a broadcast or use a callback to notify the UI
		val intent = Intent("org.tensorflow.lite.examples.objectdetection.SCREEN_RECORD_COMPLETE")
		intent.putExtra("videoPath", videoFile?.absolutePath)
		sendBroadcast(intent)
		stopSelf()
	}

	private fun createNotificationChannel() {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
			val channel = NotificationChannel(
				"screen_record_channel",
				"Screen Recording",
				NotificationManager.IMPORTANCE_LOW
			)
			val manager = getSystemService(NotificationManager::class.java)
			manager.createNotificationChannel(channel)
		}
	}



	private fun createNotification(): Notification {
		val intent = Intent(this, ScreenCaptureService::class.java).apply {
			action = ACTION_STOP_SERVICE
		}
		val pendingIntent = PendingIntent.getService(
			this,
			0,
			intent,
			PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
		)
		return NotificationCompat.Builder(this, "screen_record_channel")
			.setContentTitle("Screen Recording")
			.setContentText("Recording your screen...")
			.setSmallIcon(android.R.drawable.ic_btn_speak_now)
			.setOngoing(true)
			.addAction(R.drawable.ic_plus, "Stop", pendingIntent)
			.build()
	}
}

interface ScreenDataProvider {
	fun onScreenFrameAvailable(
		results: List<ObjectDetection>,
		imageHeight: Int,
		imageWidth: Int,
		bitmap: Bitmap
	)
}
