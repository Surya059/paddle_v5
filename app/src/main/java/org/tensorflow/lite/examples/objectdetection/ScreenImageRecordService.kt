package org.tensorflow.lite.examples.objectdetection

import android.R.attr.bitmap
import android.R.attr.height
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Context.MEDIA_PROJECTION_SERVICE
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat.getSystemService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import kotlin.jvm.java
import org.tensorflow.lite.examples.objectdetection.ScreenCaptureService.Companion.ACTION_STOP_SERVICE
import androidx.core.graphics.createBitmap
import java.io.FileOutputStream
import android.os.HandlerThread
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import androidx.appcompat.app.AlertDialog
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicReference
import android.media.Image
import org.tensorflow.lite.examples.objectdetection.utils.DisplayHelpers

// --- Foreground Service Implementation ---

class ScreenImageRecordService : Service() {
    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var latestImageRef = AtomicReference<Image?>(null)
    private var windowManager: WindowManager? = null
    private var floatingView: View? = null
    private var floatingButton: ImageView? = null

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var isStopping = false
    private var imageReader: ImageReader? = null

    override fun onBind(intent: Intent?): IBinder? = null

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

    private fun createFloatingButton() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        // Inflate the floating button layout
        floatingView = LayoutInflater.from(this).inflate(R.layout.floating_button_layout, null)
        floatingButton = floatingView?.findViewById(R.id.floating_button)

        // Set up layout parameters
        val layoutFlag =
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, // This flag excludes it from screen recording
            PixelFormat.TRANSLUCENT
        )

        params.gravity = Gravity.TOP or Gravity.START
        params.x = 0
        params.y = 100

        // Add the view to window manager
        windowManager?.addView(floatingView, params)

        // Set up drag functionality
        setupDragListener(params)

        // Set up click listener
        floatingButton?.setOnClickListener {
            showStopDialog()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
	private fun setupDragListener(params: WindowManager.LayoutParams) {
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f

        floatingView?.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX + (event.rawX - initialTouchX).toInt()
                    params.y = initialY + (event.rawY - initialTouchY).toInt()
                    windowManager?.updateViewLayout(floatingView, params)
                    true
                }
                else -> false
            }
        }
    }

    private fun showStopDialog() {
        // Create dialog to show options
        val dialogView = LayoutInflater.from(this).inflate(R.layout.stop_service_dialog, null)

        val dialog = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog)
            .setView(dialogView)
            .create()

        // Make dialog appear over other apps
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            dialog.window?.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
        } else {
            dialog.window?.setType(WindowManager.LayoutParams.TYPE_SYSTEM_ALERT)
        }

        dialogView.findViewById<View>(R.id.btn_stop_service).setOnClickListener {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            dialog.dismiss()
            stopSelf() // Stop the floating button service
        }

        dialogView.findViewById<View>(R.id.btn_cancel).setOnClickListener {
            dialog.dismiss()
        }

        dialog.show()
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
//        virtualDisplay?.release() // Release old virtual display
//        setupVirtualDisplay() // Wait for UI update before recreating VirtualDisplay
    }

    // Kotlin
    private val imageThread = HandlerThread("ImageReaderThread").apply { start() }
    private val imageHandler = Handler(imageThread.looper)
    private val isProcessing = java.util.concurrent.atomic.AtomicBoolean(false)

    private fun startSavingImages() {
        val metrics = resources.displayMetrics

    // Set up image reader to just capture latest frames
    imageReader?.setOnImageAvailableListener({ reader ->
//        val oldImage = latestImageRef.getAndSet(null)
//        oldImage?.close()
//
//        val newImage = latestImageRef.getAndSet(reader.acquireLatestImage())
//        newImage?.close() // Close the previous image


        // Close any image we were holding from previous callback
        latestImageRef.getAndSet(null)?.close()

        // Acquire the latest image; if null, nothing to do
        val newest = reader.acquireLatestImage()
        if (newest != null) {
            latestImageRef.set(newest)
        }

    }, imageHandler)

    // Start coroutine that processes images roughly once per second
    serviceScope.launch {
        while (isActive) {
            val imageToProcess = latestImageRef.getAndSet(null)

            imageToProcess?.let { image ->
                val width = image.width
                val height = image.height

                Log.d("ScreenRecorder", "Captured image size: ${width}x${height}")

                try {
                    if (!isProcessing.compareAndSet(false, true)) {
                        image.close()
                        delay(500)
                        return@let
                    }

                    Log.d("ScreenRecorder", "Data-nomming in progress...")

                    val planes = image.planes
                    val buffer = planes[0].buffer
                    val pixelStride = planes[0].pixelStride
                    val rowStride = planes[0].rowStride
                    val rowPadding = rowStride - pixelStride * width
                    val offset =
                        (rowStride - pixelStride * image.width) / pixelStride
                    val w = image.width + offset
                    val h = image.height

                    Log.d("ScreenRecorder", "Image dimensions: ${width}x${height}")
                    Log.d("ScreenRecorder", "PixelStride: $pixelStride, RowStride: $rowStride")
                    Log.d("ScreenRecorder", "Row padding: $rowPadding pixels")

                    val tmpBitmap = createBitmap(w, h)
                    tmpBitmap.copyPixelsFromBuffer(buffer)

//                    val croppedBitmap = Bitmap.createBitmap(tmpBitmap, 0, 0, w, h)

                    // FIX: Save the CROPPED bitmap, not the padded one!
                    saveBitmapToFile(tmpBitmap)  // Changed from tmpBitmap to croppedBitmap


                    Log.d("ScreenRecorder", "Bitmap size before crop: ${tmpBitmap.width}x${tmpBitmap.height}")
//                    Log.d("ScreenRecorder", "Bitmap size after crop: ${croppedBitmap.width}x${croppedBitmap.height}")

                    tmpBitmap.recycle()
//                    croppedBitmap.recycle()

                    withContext(Dispatchers.Main) {
                        Log.d("ScreenRecorder", "Screen-slurping successful!")
                    }

                } catch (e: Throwable) {
                    Log.d("ScreenRecorder", e.message ?: "Error during frame-chomping")
                } finally {
                    isProcessing.set(false)
                    image.close()
                }
            }

            // Wait ~1 second before grabbing the next frame
            delay(1000)
        }
    }
}
    
    override fun onDestroy() {
        serviceScope.cancel()
        latestImageRef.get()?.close()
        
        imageReader?.setOnImageAvailableListener(null, null)
        imageThread.quitSafely()
        cleanupRecording()
        super.onDestroy()
        floatingView?.let { windowManager?.removeView(it) }
    }


    private fun cleanupRecording() {
        virtualDisplay?.release()
        mediaProjection?.stop()
        virtualDisplay = null
        mediaProjection = null

        // Notify UI if needed
        sendBroadcast(Intent("org.tensorflow.lite.examples.objectdetection.SCREEN_RECORD_COMPLETE"))
    }


    private fun startRecording(resultCode: Int, data: Intent) {
        val metrics = resources.displayMetrics
        val density = metrics.densityDpi

        // Clear any previous frames so each recording run processes only
        // the frames captured in this session.
        try {
            val dir = File(applicationContext.cacheDir, "ImageFrames")
            if (dir.exists()) {
                dir.deleteRecursively()
            }
            dir.mkdirs()
        } catch (_: Exception) {
        }

//        Log.d("ScreenRecordService", "Width: $width, Height: $height, Density: $density")

        val projectionManager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjection = projectionManager.getMediaProjection(resultCode, data)
        setupVirtualDisplay()
        startSavingImages()
    }

    fun saveBitmapToFile(bitmap: Bitmap) {
        Log.d("ScreenRecorder", "Saving bitmap: ${bitmap.width}x${bitmap.height}")


        val dir = File(applicationContext.cacheDir, "ImageFrames")

        if (!dir.exists()) dir.mkdirs()

        val file = File(dir, "${System.currentTimeMillis()}.jpg")

        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 50, out)
        }
        // Verify saved image dimensions
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, options)
        Log.d("ScreenRecorder", "Saved file dimensions: ${options.outWidth}x${options.outHeight}")

    }



    private fun setupVirtualDisplay() {
        val metrics = resources.displayMetrics

        val realSize = DisplayHelpers.realScreenSize(this)
        // Force landscape dimensions
        val landscapeWidth = maxOf(realSize.x, realSize.y)  // Should be 2400
        val landscapeHeight = minOf(realSize.x, realSize.y) // Should be 1080

        Log.d("ScreenRecorder", "Device metrics: ${metrics.widthPixels}x${metrics.heightPixels}")
        Log.d("ScreenRecorder", "Requesting VirtualDisplay: ${landscapeWidth}x${landscapeHeight}")

        imageReader = ImageReader.newInstance(landscapeWidth, landscapeHeight, PixelFormat.RGBA_8888, 2)
        val density = metrics.densityDpi

        virtualDisplay = mediaProjection?.createVirtualDisplay(
            "ScreenCapture",
            landscapeWidth, landscapeHeight, density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface, null, null
        )

        // Log what we actually got
        virtualDisplay?.let { vd ->
            Log.d("ScreenImageRecord", "VirtualDisplay created successfully")
        }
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

        val intent = Intent(this, ScreenImageRecordService::class.java).apply {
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
