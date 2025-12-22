package org.tensorflow.lite.examples.objectdetection.utils

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

/**
 * Configuration for selecting which detection labels should be sent to OCR.
 *
 * If [enabledLabels] is empty, all labels are allowed.
 */
data class OcrClassConfig(
    val enabledLabels: Set<String> = emptySet()
) {
    fun shouldRun(label: String): Boolean {
        if (enabledLabels.isEmpty()) return true
        return enabledLabels.contains(label)
    }

    companion object {
        private const val TAG = "OcrClassConfig"
        private const val DEFAULT_ASSET_NAME = "ocr_config.json"

        /**
         * Load configuration from an asset JSON file.
         *
         * Expected format:
         * {
         *   "enabled_labels": ["Label A", "Label B"]
         * }
         *
         * If the file is missing or invalid, returns a config that allows all labels.
         */
        fun loadFromAssets(
            context: Context,
            assetName: String = DEFAULT_ASSET_NAME
        ): OcrClassConfig {
            return try {
                val am = context.assets
                am.open(assetName).use { input ->
                    val jsonText = input.bufferedReader().readText()
                    val obj = JSONObject(jsonText)
                    val arr: JSONArray? = obj.optJSONArray("enabled_labels")
                    if (arr == null || arr.length() == 0) {
                        OcrClassConfig()
                    } else {
                        val labels = mutableSetOf<String>()
                        for (i in 0 until arr.length()) {
                            val v = arr.optString(i, "").trim()
                            if (v.isNotEmpty()) {
                                labels.add(v)
                            }
                        }
                        OcrClassConfig(enabledLabels = labels)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to load $assetName, defaulting to allow-all OCR", e)
                OcrClassConfig()
            }
        }
    }
}

