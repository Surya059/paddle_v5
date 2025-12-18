package org.tensorflow.lite.examples.objectdetection.utils

import android.content.Context
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Surface
import android.view.WindowManager

object DisplayHelpers {
	fun realScreenSize(context: Context): Point {
		val windowManager =
			context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

		return Point().apply {
			when {
				Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
					// For service contexts, get display through DisplayManager or WindowManager
					val display = try {
						// Try to get display from context first (works for Activities)
						context.display
					} catch (e: UnsupportedOperationException) {
						// For service contexts, get default display through DisplayManager
						val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
						displayManager.getDisplay(0) // Get default display
					}
					
					// display.mode.physical is independent of screen orientation
					display?.mode?.let {
						when (display.rotation) {
							Surface.ROTATION_90, Surface.ROTATION_270 -> {
								y = it.physicalWidth
								x = it.physicalHeight
							}

							else -> {
								x = it.physicalWidth
								y = it.physicalHeight
							}
						}
					} ?: run {
						// windowManager.currentWindowMetrics.bounds is already adapted to screen orientation
						windowManager.currentWindowMetrics.bounds.let {
							x = it.width()
							y = it.height()
						}
					}
				}

				Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
					@Suppress("DEPRECATION")
					val display = try {
						context.display
					} catch (e: UnsupportedOperationException) {
						windowManager.defaultDisplay
					}
					display.getRealSize(this)
				}

				else -> {
					@Suppress("DEPRECATION")
					windowManager.defaultDisplay.getRealSize(this)
				}
			}
		}
	}
}
