package org.tensorflow.lite.examples.objectdetection

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
            //Display bitmap according to size
            AsyncImage(
                model = detectionResult.imagePath,
                contentScale = ContentScale.Fit,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 200.dp, max = 640.dp)
                    .background(Color.Black)
                    .border(width = 1.dp, color = androidx.compose.ui.graphics.Color.Gray)
            )
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(20.dp)
            )
        }
    }
}
