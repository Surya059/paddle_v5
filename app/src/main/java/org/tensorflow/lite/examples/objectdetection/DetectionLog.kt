package org.tensorflow.lite.examples.objectdetection

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import org.tensorflow.lite.examples.objectdetection.detectors.DetectionResultImagePath

@Composable
fun DetectionLog(listOfDetections: SnapshotStateList<DetectionResultImagePath>) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 16.dp, end = 16.dp, bottom = 40.dp)
    ) {
        item(contentType = "START") {
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
            )
        }
        itemsIndexed(listOfDetections) {
                index, detectionResult ->

            detectionResult.detections.forEach{ detection ->

                Text("Detected: ${detection.category.label}, Confidence: ${detection.category.confidence}, Box: ${detection.boundingBox}, OCR: ${detection.ocrText} \n")
            }
//                            items(
//                                detections,
//                                contentType = { "CONTENT" },
//                            ){ detection ->
//                                Text("Detected: ${detection.category.label}, Confidence: ${detection.category.confidence}, Box: ${detection.boundingBox}")
//                            }
//                            item(contentType = "END") {
            Text("--------------------------------------------------------------------------------")
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(20.dp)
            )
//                            }
        }
    }
}

@Composable
fun DetectionLogWithImages(listOfDetections: SnapshotStateList<DetectionResultImagePath>){
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 16.dp, end = 16.dp, bottom = 40.dp)
    ) {
        item {
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
            )
        }
        items(listOfDetections) { detectionResult ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            ) {
                // Display object detection visualization
                AsyncImage(
                    model = detectionResult.imagePath,
                    contentScale = ContentScale.Fit,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 200.dp, max = 640.dp)
                        .background(Color.Black)
                        .border(width = 1.dp, color = Color.Gray)
                )

                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                )

                // Display OCR visualization (if available)
                if (detectionResult.ocrImagePath.isNotEmpty()) {
                    Spacer(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                    )
                    AsyncImage(
                        model = detectionResult.ocrImagePath,
                        contentScale = ContentScale.Fit,
                        contentDescription = null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 200.dp, max = 640.dp)
                            .background(Color.Black)
                            .border(width = 1.dp, color = Color.Gray)
                    )
                }

                Text(
                    text = "Total time taken to process: ${detectionResult.totalTime} ms",
                    modifier = Modifier.padding(top = 2.dp)
                )
                Text(
                    text = "Object detection time: ${detectionResult.inferenceTime} ms",
                    modifier = Modifier.padding(top = 2.dp)
                )
                Text(
                    text = "Total OCR time: ${detectionResult.ocrTime} ms",
                    modifier = Modifier.padding(top = 2.dp)
                )
                Text(
                    text = "OCR detection time: ${detectionResult.ocrDetTime} ms",
                    modifier = Modifier.padding(top = 2.dp)
                )
                Text(
                    text = "OCR rotation time: ${detectionResult.ocrRotateTime} ms",
                    modifier = Modifier.padding(top = 2.dp)
                )
                Text(
                    text = "OCR classification time: ${detectionResult.ocrClsTime} ms",
                    modifier = Modifier.padding(top = 2.dp)
                )
                Text(
                    text = "OCR recognition (CRNN) time: ${detectionResult.ocrRecTime} ms",
                    modifier = Modifier.padding(top = 2.dp)
                )

                // Detection crops
                if (detectionResult.detectionCropPaths.isNotEmpty()) {
                    Spacer(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                    )
                    Text(
                        text = "Detection patches:",
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    detectionResult.detections.forEachIndexed { index, det ->
                        val cropPath = detectionResult.detectionCropPaths.getOrNull(index)
                        if (!cropPath.isNullOrEmpty()) {
                            Spacer(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                            )
                            AsyncImage(
                                model = cropPath,
                                contentScale = ContentScale.Fit,
                                contentDescription = null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 80.dp, max = 200.dp)
                                    .background(Color.Black)
                                    .border(width = 1.dp, color = Color.Gray)
                            )
                            Text(
                                text = "Det ${index + 1}: ${det.category.label} (%.2f)".format(det.category.confidence),
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                    }
                }

                // OCR crops
                if (detectionResult.ocrCropPaths.isNotEmpty()) {
                    Spacer(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                    )
                    Text(
                        text = "OCR patches:",
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    detectionResult.ocrDetections.forEachIndexed { index, r ->
                        val cropPath = detectionResult.ocrCropPaths.getOrNull(index)
                        if (!cropPath.isNullOrEmpty()) {
                            Spacer(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                            )
                            AsyncImage(
                                model = cropPath,
                                contentScale = ContentScale.Fit,
                                contentDescription = null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 80.dp, max = 200.dp)
                                    .background(Color.Black)
                                    .border(width = 1.dp, color = Color.Gray)
                            )
                            Text(
                                text = "Text: ${r.label} (%.2f)".format(r.confidence),
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                    }
                }
            }
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(20.dp)
            )
        }
    }
}
