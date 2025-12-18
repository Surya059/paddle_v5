package org.tensorflow.lite.examples.objectdetection.fragments

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.tensorflow.lite.examples.objectdetection.ScreenRecordService
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.tensorflow.lite.examples.objectdetection.utils.DebugEventsFileLogger
import org.tensorflow.lite.examples.objectdetection.utils.ResourceUsageMonitor

class ScreenRecordFragment : BaseDetectionFragment() {


    private var isRecording by mutableStateOf(false)

    private val mediaProjectionManager by lazy {
        requireContext().getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
    }

    private val isServiceStarted = AtomicBoolean(false)

    private val screenRecordLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            // Start the foreground service for media projection
            val intent = Intent(requireContext(), ScreenRecordService::class.java).apply {
                putExtra("resultCode", result.resultCode)
                putExtra("data", data)
            }
            requireContext().startForegroundService(intent)
            isServiceStarted.set(true)
            // Listen for completion via a callback or broadcast (not shown here)
        }
    }

    private val screenRecordCompleteReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == "org.tensorflow.lite.examples.objectdetection.SCREEN_RECORD_COMPLETE") {
                val videoPath = intent.getStringExtra("videoPath")
                videoPath?.let {
                    // Run image detection on the video file (replace with your detection logic)
                    CoroutineScope(Dispatchers.IO).launch {
                        coroutineScope {
                            launch {
                                processVideo(it)
                                withContext(Dispatchers.Main) {
                                    Toast.makeText(
                                        context,
                                        "Processing Completed",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private suspend fun CoroutineScope.writeAppUsage(requireContext: Context) {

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

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewLifecycleOwner.lifecycleScope.launch {
            DebugEventsFileLogger.prepareToLog()
            while (isActive) {
                val (cpu, ram) = ResourceUsageMonitor.logCpuAndRamUsage(
                    requireContext()
                )
                DebugEventsFileLogger.log("SYSTEM", "CPU: $cpu%, RAM: $ram MB")
                delay(500)
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        ContextCompat.registerReceiver(
            requireContext(),
            screenRecordCompleteReceiver,
            IntentFilter("org.tensorflow.lite.examples.objectdetection.SCREEN_RECORD_COMPLETE"),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        ctaText = if (isServiceStarted.get()) "Stop Recording" else "Start Recording"
        return super.onCreateView(inflater, container, savedInstanceState)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        if (isServiceStarted.get()) {
            requireContext().stopService(Intent(requireContext(), ScreenRecordService::class.java))
            isRecording = false
            ctaText = "Start Recording"
            isServiceStarted.set(false)
        }
        try {
            requireContext().unregisterReceiver(screenRecordCompleteReceiver)
        } catch (_: Exception) {}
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
        actuallyStartScreenRecording()
    }

    private fun actuallyStartScreenRecording() {
        val intent = Intent(requireContext(), ScreenRecordService::class.java)
        requireContext().startForegroundService(intent)
        isServiceStarted.set(true)
        val projectionIntent = mediaProjectionManager.createScreenCaptureIntent()
        screenRecordLauncher.launch(projectionIntent)
        ctaText = "Stop Recording"
    }

    private fun stopRecording() {
        if (isServiceStarted.get()) {
            requireContext().stopService(Intent(requireContext(), ScreenRecordService::class.java))
            isServiceStarted.set(false)
            isRecording = false
            ctaText = "Start Recording"
        }
    }

    override fun onButtonClick() {
        if (isServiceStarted.get())
            stopRecording()
        else
            startScreenRecording()
    }
}
