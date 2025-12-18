package org.tensorflow.lite.examples.objectdetection.detectors

import android.content.Context
import android.graphics.RectF
import android.util.Log
import com.ultralytics.yolo.ImageProcessing
import com.ultralytics.yolo.models.LocalYoloModel
import com.ultralytics.yolo.predict.detect.DetectedObject
import com.ultralytics.yolo.predict.detect.TfliteDetector
import org.tensorflow.lite.support.image.TensorImage


class
YoloDetector(
    var confidenceThreshold: Float = 0.5f,
    var iouThreshold: Float = 0.3f,
    var numThreads: Int = 2,
    var maxResults: Int = 3,
    var currentDelegate: Int = 0,
    var currentModel: Int = 0,
    val context: Context
): ObjectDetector {

    private var yolo: TfliteDetector = TfliteDetector(context)
	private var ip: ImageProcessing

    init {
		yolo.setIouThreshold(iouThreshold)
        yolo.setConfidenceThreshold(confidenceThreshold)

//         val modelPath = "YOLO11n-catsdogs_float32.tflite"
//         val metadataPath = "metadata.yaml"
        val modelPath = "best_float16_7_oct.tflite"
        val metadataPath = "metadata_7_oct.yaml"

        val config = LocalYoloModel(
            "detect",
            "tflite",
            modelPath,
            metadataPath,
        )

        val useGPU = currentDelegate == 0
        yolo.loadModel(
            config,
            useGPU
        )

        ip = ImageProcessing()

    }

    override fun detect(image: TensorImage, imageRotation: Int): DetectionResult  {

        val bitmap = image.bitmap

        val ppImage = yolo.preprocess(bitmap)
//        val ppImage = bitmap
        val results = yolo.predict(ppImage)

        val detections = ArrayList<ObjectDetection>()

        Log.d("YoloDetector", "results: $results")
        // ASPECT_RATIO = 4:3
        // => imgW = imgH * 3/4
        val imgH: Int = ppImage.height
        val imgW: Int = ppImage.width
//        if (imageRotation == 90 || imageRotation == 270) {
//            imgH = ppImage.height
//            imgW = imgH * 3 / 4
//        }
//        else {
//            imgW = ppImage.width
//            imgH = imgW * 3 / 4
//
//        }


        for (result: DetectedObject in results) {
            val category = Category(
                result.label,
                result.confidence,
            )
            val yoloBox = result.boundingBox

            val left = yoloBox.left * imgW
            val top = yoloBox.top * imgH
            val right = yoloBox.right * imgW
            val bottom = yoloBox.bottom * imgH

            val bbox = RectF(
                left,
                top,
                right,
                bottom
            )
            val detection = ObjectDetection(
                bbox,
                category,
                ocrText = "",
                ocrBlocks = listOf()
            )
            detections.add(detection)
        }

        val ret = DetectionResult(ppImage, detections)
        ret.info = yolo.stats
        return ret

    }


}
