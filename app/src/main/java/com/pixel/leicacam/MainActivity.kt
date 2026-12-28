package com.pixel.leicacam

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.os.Bundle
import android.view.TextureView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {

    private lateinit var cameraController: PixelCameraController
    private var activeSurfaceTexture: SurfaceTexture? = null

    private val requestPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            activeSurfaceTexture?.let { cameraController.openLens(PixelLens.WIDE, it) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cameraController = PixelCameraController(this)

        setContent {
            var selectedLens by remember { mutableStateOf(PixelLens.WIDE) }
            var selectedLook by remember { mutableStateOf(LeicaLook.AUTHENTIC) }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            TextureView(ctx).apply {
                                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, w: Int, h: Int) {
                                        activeSurfaceTexture = surface
                                        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA)
                                            == PackageManager.PERMISSION_GRANTED
                                        ) {
                                            cameraController.openLens(selectedLens, surface)
                                        } else {
                                            requestPermission.launch(Manifest.permission.CAMERA)
                                        }
                                    }
                                    override fun onSurfaceTextureSizeChanged(s: SurfaceTexture, w: Int, h: Int) {}
                                    override fun onSurfaceTextureDestroyed(s: SurfaceTexture): Boolean {
                                        cameraController.closeCamera()
                                        return true
                                    }
                                    override fun onSurfaceTextureUpdated(s: SurfaceTexture) {}
                                }
                            }
                        }
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    LeicaLook.entries.forEach { look ->
                        val isSelected = look == selectedLook
                        Text(
                            text = look.title.replace("Leica ", ""),
                            color = if (isSelected) Color(0xFFE30613) else Color.LightGray,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier
                                .clickable {
                                    selectedLook = look
                                    cameraController.updateLook(look)
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .padding(bottom = 20.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0xFF1A1A1A))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PixelLens.entries.forEach { lens ->
                        val isSelected = lens == selectedLens
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(if (isSelected) Color.White else Color.Transparent)
                                .clickable {
                                    selectedLens = lens
                                    activeSurfaceTexture?.let { cameraController.openLens(lens, it) }
                                }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${lens.label} (${lens.focalMm}mm)",
                                color = if (isSelected) Color.Black else Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .padding(bottom = 36.dp)
                        .size(76.dp)
                        .border(3.dp, Color.White, CircleShape)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFE30613))
                        .clickable { cameraController.takePhoto() }
                )
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraController.closeCamera()
    }
}
