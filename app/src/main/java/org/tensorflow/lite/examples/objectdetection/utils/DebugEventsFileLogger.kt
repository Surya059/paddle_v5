package org.tensorflow.lite.examples.objectdetection.utils

import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import java.io.File
import java.io.FileWriter
import java.time.LocalDateTime

object DebugEventsFileLogger {

    private val fileWriter: IFileWriter = DebugEventsFileWriterImpl()
    private lateinit var bgHandler: Handler
    private var secondsWRTSessionStart = 0


    fun prepareToLog() {
        val handlerThread = HandlerThread("debug-events-logger-thread")
        handlerThread.start()

        bgHandler = Handler(handlerThread.looper)

        bgHandler.post {
            fileWriter.setFileName(getFileName())
        }
    }

    fun log(tag: String, message: String) {
        bgHandler.post {
            fileWriter.logMessage(tag, message, getCurrentDateTime())
        }
    }

    private fun startTicker() {
        // we try to read/write this variable on the same thread to avoid concurrency issues.
        secondsWRTSessionStart++

        bgHandler.postDelayed({
            startTicker()
        }, 1000L)
    }

    private fun getFileName(): String {
        return "LOG-" + (0..100).random() + ".txt"
    }

    private fun getCurrentDateTime(): String {
        return LocalDateTime.now().toString()
    }


}

interface IFileWriter {
    fun logMessage(tag: String, message: String, timestamp: String)
    fun setFileName(fileName: String)
}

class DebugEventsFileWriterImpl : IFileWriter {

    private var fileWriter: FileWriter? = null
    private lateinit var fileName: String

    override fun setFileName(fileName: String) {
        this.fileName = fileName
    }

    override fun logMessage(tag: String, message: String, timeStamp: String) {
        val root = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath + "/opencv/${tag}")

        if (!root.exists()) {
            root.mkdirs()
        }

        val logFile = File(root, fileName)
        fileWriter = FileWriter(logFile, true)

        fileWriter?.append("$tag | $message | $timeStamp")
        fileWriter?.appendLine()
        fileWriter?.appendLine()
        fileWriter?.appendLine()
        fileWriter?.appendLine()
        fileWriter?.flush()
    }
}
