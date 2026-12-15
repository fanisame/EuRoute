package com.courier.delivery.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.courier.delivery.util.PackagePhotos
import java.io.File

/** Small picture of the parcel; tap it to see it full screen. Shows nothing when there is no photo. */
@Composable
fun PackagePhoto(path: String?, size: Dp = 48.dp, closeText: String = "✕") {
    if (path == null || !File(path).exists()) return
    var open by remember { mutableStateOf(false) }
    val thumb = remember(path) { PackagePhotos.decode(path, 256) } ?: return
    Image(
        bitmap = thumb.asImageBitmap(),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .clickable { open = true }
    )
    if (open) {
        Dialog(
            onDismissRequest = { open = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            val big = remember(path) { PackagePhotos.decode(path, 1600) }
            Box(modifier = Modifier.fillMaxSize().background(Color.Black).clickable { open = false }) {
                if (big != null) {
                    Image(
                        bitmap = big.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                TextButton(
                    onClick = { open = false },
                    modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(8.dp)
                ) { Text(closeText, color = Color.White) }
            }
        }
    }
}
