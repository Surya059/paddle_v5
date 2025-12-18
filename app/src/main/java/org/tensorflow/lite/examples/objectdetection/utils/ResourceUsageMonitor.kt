package org.tensorflow.lite.examples.objectdetection.utils

import android.app.ActivityManager
import android.content.Context
import android.os.Debug
import android.os.Process
import android.util.Log
import java.io.BufferedReader
import java.io.FileReader
import java.io.InputStreamReader
import java.io.RandomAccessFile

object ResourceUsageMonitor {

	private const val SAMPLE_DELAY_MS = 360L

	fun logCpuAndRamUsage(context: Context): Pair<Float, Float> {
		val cpuUsage = getAppCpuUsagePercent()
		val memoryUsage = getAppMemoryUsageMB(context)
		return cpuUsage to memoryUsage
	}

	// RAM usage in MB
	fun getAppMemoryUsageMB(context: Context): Float {
		val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
		val pid = android.os.Process.myPid()

		val memoryInfoArray = activityManager.getProcessMemoryInfo(intArrayOf(pid))
		val memoryInfo = memoryInfoArray[0]

		val totalPss = memoryInfo.totalPss // in KB
		return totalPss / 1024f // Convert to MB
	}

	fun getAppCpuUsagePercent(): Float {
		try {
			val reader = RandomAccessFile("/proc/stat", "r")
			val load = reader.readLine().split(" ")
			reader.close()

			val idle1 = load[5].toLong()
			val total1 = load.subList(2, 10).sumOf { it.toLong() }

			Thread.sleep(100)

			val reader2 = RandomAccessFile("/proc/stat", "r")
			val load2 = reader2.readLine().split(" ")
			reader2.close()

			val idle2 = load2[5].toLong()
			val total2 = load2.subList(2, 10).sumOf { it.toLong() }

			return ((total2 - total1) - (idle2 - idle1)) / (total2 - total1).toFloat() * 100
		} catch (e: Exception) {
			e.printStackTrace()
			return 0f
		}
	}

}

//monitor cpu usage

//pid=$(adb shell ps | grep org.tensorflow.lite.examples.objectdetection | awk '{print $2}')
//adb shell top -o PID,%CPU,RES -p $pid -d 1 -n 30 | awk -v ts="$(date +%s)" '
///PID/ {next}
//NF && $1 ~ /^[0-9]+$/ {
//	cmd = "date +%Y-%m-%d_%H:%M:%S"
//	cmd | getline t
//	close(cmd)
//	print t, $1, $2, $3
//}
//' > /Users/rooter/Downloads/app_perf.txt
