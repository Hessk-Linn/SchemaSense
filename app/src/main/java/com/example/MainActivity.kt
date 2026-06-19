package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.example.data.local.DiagnosticScan
import com.example.ui.DiagnosticViewModel
import com.example.ui.UiState
import com.example.ui.InAppCameraCaptureView
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.AmberAlert
import com.example.ui.theme.GreenSafe
import com.example.ui.theme.SlateDarkBg
import com.example.ui.theme.SlateDarkSurface
import com.example.ui.theme.CardDarkItem
import com.example.ui.theme.TextSlateWhite
import com.example.ui.theme.TextSlateGray
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                Scaffold(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("main_scaffold")
                ) { innerPadding ->
                    SchemaSenseApp(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun SchemaSenseApp(
    modifier: Modifier = Modifier,
    viewModel: DiagnosticViewModel = viewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val historyScans by viewModel.historyScans.collectAsState()
    val symptomText by viewModel.symptomText.collectAsState()
    val selectedBitmap by viewModel.selectedBitmap.collectAsState()
    val currentReport by viewModel.currentReport.collectAsState()

    var activeTab by remember { mutableStateOf("analyzer") } // "analyzer" or "history"
    var showInAppCamera by remember { mutableStateOf(false) }
    var attemptedCameraOpen by remember { mutableStateOf(false) }

    // Dynamic blueprint/specifications file loader launcher (supporting photos, pdfs, txt, docx)
    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            val contentResolver = context.contentResolver
            val mimeType = contentResolver.getType(it) ?: ""
            val name = getFileName(context, it) ?: "blueprint.file"
            
            when {
                mimeType.startsWith("image/") || name.lowercase().endsWith(".jpg") || name.lowercase().endsWith(".jpeg") || name.lowercase().endsWith(".png") || name.lowercase().endsWith(".webp") -> {
                    val bitmap = loadUriBitmap(context, it)
                    if (bitmap != null) {
                        viewModel.setDocument(name, bitmap, null)
                    } else {
                        Toast.makeText(context, "Failed to decode blueprint image.", Toast.LENGTH_SHORT).show()
                    }
                }
                mimeType == "application/pdf" || name.lowercase().endsWith(".pdf") -> {
                    val bitmap = com.example.util.DocumentParser.parsePdfToBitmap(context, it)
                    if (bitmap != null) {
                        viewModel.setDocument(name, bitmap, null)
                    } else {
                        Toast.makeText(context, "Failed to render PDF page. Make sure the PDF is not password-protected.", Toast.LENGTH_LONG).show()
                    }
                }
                mimeType.startsWith("text/") || mimeType.contains("word") || name.lowercase().endsWith(".txt") || name.lowercase().endsWith(".docx") || name.lowercase().endsWith(".doc") || name.lowercase().endsWith(".csv") -> {
                    val textContent = com.example.util.DocumentParser.parseTextFromUri(context, it)
                    if (textContent != null && textContent.isNotBlank()) {
                        viewModel.setDocument(name, null, textContent)
                    } else {
                        Toast.makeText(context, "Failed to parse text-based specifications from document.", Toast.LENGTH_SHORT).show()
                    }
                }
                else -> {
                    // fallback to try loading as text
                    val textContent = com.example.util.DocumentParser.parseTextFromUri(context, it)
                    if (textContent != null && textContent.isNotBlank()) {
                        viewModel.setDocument(name, null, textContent)
                    } else {
                        Toast.makeText(context, "Unsupported file format. Please upload PDF, images, or text specs.", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    // Camera permission setup
    val cameraPermissionState = rememberPermissionState("android.permission.CAMERA")

    // Automatically trigger custom viewfinder once permission is granted
    LaunchedEffect(cameraPermissionState.status.isGranted) {
        if (cameraPermissionState.status.isGranted && attemptedCameraOpen) {
            showInAppCamera = true
            attemptedCameraOpen = false
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .background(SlateDarkBg)
                .fillMaxSize()
        ) {
            // App Header Bar with Grid Pattern overlay effect
            SchemaHeader()

            // Tab selection (Industrial style Buttons)
            TabControls(
                activeTab = activeTab,
                onTabSelected = { activeTab = it }
            )

            Divider(color = Color(0xFF2E3545), thickness = 1.dp)

            Surface(
                modifier = Modifier
                    .weight(1.0f)
                    .fillMaxWidth(),
                color = SlateDarkBg
            ) {
                AnimatedContent(
                    targetState = activeTab,
                    transitionSpec = {
                        fadeIn(animationSpec = tween(220)) togetherWith fadeOut(animationSpec = tween(220))
                    },
                    label = "tab_content_animation"
                ) { targetTab ->
                    if (targetTab == "analyzer") {
                        AnalyzerScreen(
                            viewModel = viewModel,
                            uiState = uiState,
                            symptomText = symptomText,
                            selectedBitmap = selectedBitmap,
                            currentReport = currentReport,
                            onSelectDocument = {
                                documentPickerLauncher.launch(
                                    arrayOf(
                                        "image/*",
                                        "application/pdf",
                                        "text/plain",
                                        "application/msword",
                                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                                    )
                                )
                            },
                            onSelectCamera = {
                                if (cameraPermissionState.status.isGranted) {
                                    showInAppCamera = true
                                } else {
                                    attemptedCameraOpen = true
                                    cameraPermissionState.launchPermissionRequest()
                                }
                            }
                        )
                    } else {
                        HistoryScreen(
                            historyScans = historyScans,
                            onSelectItem = { scan ->
                                viewModel.selectHistoryItem(scan)
                                activeTab = "analyzer"
                            },
                            onDeleteScan = { id ->
                                viewModel.deleteHistoryItem(id)
                            },
                            onClearAll = {
                                viewModel.clearAllHistory()
                            }
                        )
                    }
                }
            }
        }

        if (showInAppCamera) {
            InAppCameraCaptureView(
                onImageCaptured = { bitmap ->
                    viewModel.setBitmap(bitmap)
                    showInAppCamera = false
                },
                onClose = {
                    showInAppCamera = false
                }
            )
        }
    }
}

@Composable
fun SchemaHeader() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF1E222B), Color(0xFF12151B))
                )
            )
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        // Decorative background grid lines for engineering visual theme
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .align(Alignment.Center)
        ) {
            val stepX = 24.dp.toPx()
            val stepY = 12.dp.toPx()
            for (i in 0..(size.width / stepX).toInt()) {
                drawLine(
                    color = Color(0x3300D2FF),
                    start = Offset(i * stepX, 0f),
                    end = Offset(i * stepX, size.height),
                    strokeWidth = 0.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f), 0f)
                )
            }
            for (i in 0..(size.height / stepY).toInt()) {
                drawLine(
                    color = Color(0x3300D2FF),
                    start = Offset(0f, i * stepY),
                    end = Offset(size.width, i * stepY),
                    strokeWidth = 0.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f), 0f)
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.align(Alignment.CenterStart)
        ) {
            // Cool Industrial Grid logo icon
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF1A3F4B))
                    .border(2.dp, CyanPrimary, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Troubleshoot,
                    contentDescription = "SchemaSense Logo",
                    tint = CyanPrimary,
                    modifier = Modifier.size(24.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column {
                Text(
                    text = "SchemaSense",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.testTag("header_app_label")
                )
                Text(
                    text = "Industrial Diagnostic & Troubleshooting AI",
                    color = TextSlateGray,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.SansSerif,
                    letterSpacing = 0.5.sp
                )
            }
        }

        // Live connection indicator
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xFF1A2624))
                .border(1.dp, GreenSafe, RoundedCornerShape(4.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(GreenSafe)
                )
                Text(
                    text = "SYS ONLINE",
                    color = GreenSafe,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

@Composable
fun TabControls(
    activeTab: String,
    onTabSelected: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Button(
            onClick = { onTabSelected("analyzer") },
            colors = ButtonDefaults.buttonColors(
                containerColor = if (activeTab == "analyzer") Color(0xFF1E3F4B) else SlateDarkSurface,
                contentColor = if (activeTab == "analyzer") CyanPrimary else Color.White
            ),
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(
                1.dp,
                if (activeTab == "analyzer") CyanPrimary else Color(0xFF2E3545)
            ),
            contentPadding = PaddingValues(horizontal = 8.dp),
            modifier = Modifier
                .weight(1f)
                .height(44.dp)
                .testTag("tab_button_analyzer")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Analytics,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "DIAGNOSTICS BOARD",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        Button(
            onClick = { onTabSelected("history") },
            colors = ButtonDefaults.buttonColors(
                containerColor = if (activeTab == "history") Color(0xFF1E3F4B) else SlateDarkSurface,
                contentColor = if (activeTab == "history") CyanPrimary else Color.White
            ),
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(
                1.dp,
                if (activeTab == "history") CyanPrimary else Color(0xFF2E3545)
            ),
            contentPadding = PaddingValues(horizontal = 8.dp),
            modifier = Modifier
                .weight(1f)
                .height(44.dp)
                .testTag("tab_button_history")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.History,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "RUN ARCHIVES",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnalyzerScreen(
    viewModel: DiagnosticViewModel,
    uiState: UiState,
    symptomText: String,
    selectedBitmap: Bitmap?,
    currentReport: String?,
    onSelectDocument: () -> Unit,
    onSelectCamera: () -> Unit
) {
    val context = LocalContext.current
    val uploadedFileName by viewModel.uploadedFileName.collectAsState()
    val extractedText by viewModel.extractedText.collectAsState()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("analyzer_column"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Quick Instructions Alert Callout
        item {
            Card(
                shape = RoundedCornerShape(8.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1D2435)),
                border = BorderStroke(1.dp, Color(0xFF2C394F))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = "Tips",
                        tint = CyanPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Scan or upload schematics (electrical drawings, hydraulic/pneumatic blueprints, P&ID loop cards) or technical sheets (PDF, Text files) to instantly map and diagnose complex machinery systems.",
                        color = TextSlateWhite,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }
            }
        }

        // Demo Scenarios Setup (extremely convenient for verification!)
        item {
            Column {
                Text(
                    text = "SELECT HIGH-FIDELITY LIVE TESTING PATTERNS (DEMO)",
                    color = AmberAlert,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { viewModel.runDemoCircuit(1) },
                        colors = ButtonDefaults.buttonColors(containerColor = CardDarkItem),
                        border = BorderStroke(1.dp, Color(0xFF333E53)),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("demo_btn_1"),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Filled.SettingsInputHdmi, "Hydraulics", tint = CyanPrimary, modifier = Modifier.size(16.dp))
                            Text("1. Hydraulic Lift", fontSize = 10.sp, color = TextSlateWhite, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }

                    Button(
                        onClick = { viewModel.runDemoCircuit(2) },
                        colors = ButtonDefaults.buttonColors(containerColor = CardDarkItem),
                        border = BorderStroke(1.dp, Color(0xFF333E53)),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("demo_btn_2"),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Filled.ElectricalServices, "Electrical", tint = AmberAlert, modifier = Modifier.size(16.dp))
                            Text("2. 3-Phase Motor", fontSize = 10.sp, color = TextSlateWhite, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }

                    Button(
                        onClick = { viewModel.runDemoCircuit(3) },
                        colors = ButtonDefaults.buttonColors(containerColor = CardDarkItem),
                        border = BorderStroke(1.dp, Color(0xFF333E53)),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("demo_btn_3"),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Filled.Air, "Pneumatic", tint = GreenSafe, modifier = Modifier.size(16.dp))
                            Text("3. Gate Cylinders", fontSize = 10.sp, color = TextSlateWhite, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            }
        }

        // Live Image Pickers & Input Section
        item {
            Card(
                shape = RoundedCornerShape(8.dp),
                colors = CardDefaults.cardColors(containerColor = SlateDarkSurface),
                border = BorderStroke(1.dp, Color(0xFF2E3545))
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "1. Blueprint / Specs Document file".uppercase(),
                        color = CyanPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )

                    // Diagnostic preview image/document details
                    if (uploadedFileName != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(CardDarkItem)
                                .border(1.dp, Color(0xFF3B4456), RoundedCornerShape(6.dp))
                        ) {
                            if (selectedBitmap != null) {
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        AsyncImage(
                                            model = selectedBitmap,
                                            contentDescription = "Schematic snapshot",
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = ContentScale.Fit
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "📎 File: $uploadedFileName",
                                        color = CyanPrimary,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            } else {
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(16.dp),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Description,
                                        contentDescription = "Text file",
                                        tint = CyanPrimary,
                                        modifier = Modifier.size(48.dp)
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = uploadedFileName ?: "specifications.txt",
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Text specification document parsed successfully.",
                                        color = TextSlateGray,
                                        fontSize = 11.sp,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }

                            // Clear Selection button
                            IconButton(
                                onClick = { viewModel.resetState() },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                                    .background(Color(0x9912151B))
                                    .size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Remove blueprint",
                                    tint = Color.Red,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    } else {
                        // Empty upload landing trigger area
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(78.dp)
                                    .background(CardDarkItem, RoundedCornerShape(6.dp))
                                    .border(1.dp, Color(0xFF3B4456), RoundedCornerShape(6.dp))
                                    .clickable { onSelectCamera() }
                                    .testTag("picker_camera"),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        imageVector = Icons.Filled.PhotoCamera,
                                        contentDescription = "Camera",
                                        tint = CyanPrimary,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text("Snap Blueprint", fontSize = 11.sp, color = TextSlateWhite)
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(78.dp)
                                    .background(CardDarkItem, RoundedCornerShape(6.dp))
                                    .border(1.dp, Color(0xFF3B4456), RoundedCornerShape(6.dp))
                                    .clickable { onSelectDocument() }
                                    .testTag("picker_gallery"),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        imageVector = Icons.Filled.CloudUpload,
                                        contentDescription = "Upload",
                                        tint = CyanPrimary,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text("Upload PDF/Image/Txt", fontSize = 11.sp, color = TextSlateWhite)
                                }
                            }
                        }
                    }

                    Text(
                        text = "2. SYSTEM SYMPTOMS / BEHAVIOR (RECOMMENDED)".uppercase(),
                        color = CyanPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )

                    OutlinedTextField(
                        value = symptomText,
                        onValueChange = { viewModel.updateSymptom(it) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(96.dp)
                            .testTag("symptom_input"),
                        placeholder = {
                            Text(
                                "e.g. Pump running but actuator won't extend, breaker keeps tripping instantly...",
                                fontSize = 11.sp,
                                color = TextSlateGray
                            )
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyanPrimary,
                            unfocusedBorderColor = Color(0xFF475569),
                            focusedContainerColor = CardDarkItem,
                            unfocusedContainerColor = CardDarkItem,
                            focusedTextColor = TextSlateWhite,
                            unfocusedTextColor = TextSlateWhite
                        ),
                        shape = RoundedCornerShape(6.dp),
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 12.sp)
                    )

                    // Execute Diagnostics Button
                    Button(
                        onClick = { viewModel.runDiagnosticDiagnostic() },
                        enabled = (uiState !is UiState.Loading),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanPrimary,
                            contentColor = SlateDarkBg,
                            disabledContainerColor = Color(0xFF22363E)
                        ),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .testTag("run_diagnostics_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Troubleshoot,
                                contentDescription = "Run",
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "ANALYZE FIELD SYSTEM",
                                color = SlateDarkBg,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp
                            )
                        }
                    }

                    // Reset state button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Text(
                            text = "Reset inputs",
                            color = TextSlateGray,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .clickable { viewModel.resetState() }
                                .padding(vertical = 4.dp, horizontal = 8.dp)
                                .testTag("reset_states_btn"),
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }

        // Active State View Handling (Error / Idle / Success / Loading representation)
        item {
            AnimatedContent(
                targetState = uiState,
                transitionSpec = {
                    expandVertically(animationSpec = tween(250)) togetherWith shrinkVertically(animationSpec = tween(250))
                },
                label = "analysis_transitions"
            ) { state ->
                when (state) {
                    is UiState.Idle -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp)
                                .border(1.dp, Color(0xFF2E3545), RoundedCornerShape(8.dp))
                                .background(SlateDarkSurface),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Outlined.Analytics, null, tint = TextSlateGray, modifier = Modifier.size(36.dp))
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    "No Active System Diagnostic Run Engine",
                                    color = TextSlateGray,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                    is UiState.Loading -> {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            colors = CardDefaults.cardColors(containerColor = SlateDarkSurface),
                            border = BorderStroke(1.dp, CyanPrimary)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                CircularProgressIndicator(color = CyanPrimary)
                                Spacer(modifier = Modifier.height(16.dp))
                                Text(
                                    text = "SchemaSense Logic Engine Active...".uppercase(),
                                    color = CyanPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Analyzing components, scanning connectors, and formulating safety overrides...",
                                    color = TextSlateGray,
                                    fontSize = 11.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                    is UiState.Error -> {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF3F1919)),
                            border = BorderStroke(1.dp, Color.Red)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(Icons.Filled.Error, null, tint = Color.Red, modifier = Modifier.size(24.dp))
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "DIAGNOSTIC FAULT DETECTED",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = state.message,
                                        color = Color(0xFFFFBABA),
                                        fontSize = 12.sp
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = "Please verify your active GEMINI_API_KEY inside the Secrets panel of google AI Studio.",
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                    is UiState.Success -> {
                        DiagnosticReportView(reportText = state.report)
                    }
                }
            }
        }
    }
}

@Composable
fun DiagnosticReportView(reportText: String) {
    // If fallback string encountered, represent exactly as user guidelines request
    if (reportText.contains("ERROR: Schematic is illegible", ignoreCase = true) || reportText.contains("ERROR: Schematic", ignoreCase = true)) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("illegible_error_card"),
            shape = RoundedCornerShape(8.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF332014)),
            border = BorderStroke(1.dp, AmberAlert)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = "Alert",
                        tint = AmberAlert,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "UNRECOGNIZED SCHEMA FLOW",
                        color = AmberAlert,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "ERROR: Schematic is illegible or unrecognized. Please upload a clearer image of a valid electrical, loop, hydraulic, or pneumatic diagram for processing.",
                    color = TextSlateWhite,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            }
        }
        return
    }

    // Dynamic parsing of structural fields for precise visualization
    val systemType = parseReportSection(reportText, "Type:")
    val primaryComponents = parseReportSection(reportText, "Primary Components Identified:")
    val criticalSafetySection = parseReportSection(reportText, "Critical Safety Warnings")
    val potentialFailuresSection = parseReportSection(reportText, "Potential Failure Points")
    val stepsSection = parseReportSection(reportText, "Step-by-Step Troubleshooting Guide")

    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("diagnostic_report_card"),
            shape = RoundedCornerShape(8.dp),
            colors = CardDefaults.cardColors(containerColor = SlateDarkSurface),
            border = BorderStroke(1.dp, CyanPrimary)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Title & Identified category tag
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "DIAGNOSTIC ASSESSMENT",
                        color = CyanPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )

                    val tagColor = when {
                        systemType.contains("Hydraulic", ignoreCase = true) -> CyanPrimary
                        systemType.contains("Electrical", ignoreCase = true) -> AmberAlert
                        systemType.contains("Pneumatic", ignoreCase = true) -> GreenSafe
                        else -> Color(0xFFC084FC)
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(tagColor.copy(alpha = 0.2f))
                            .border(1.dp, tagColor, RoundedCornerShape(4.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = systemType.ifBlank { "Industrial System" }.uppercase(),
                            color = tagColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                Divider(color = Color(0xFF2E3545))

                // Primary Components Identified
                if (primaryComponents.isNotBlank()) {
                    Column {
                        Text(
                            text = "Primary Components Map",
                            color = TextSlateGray,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = primaryComponents,
                            color = TextSlateWhite,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                }

                // CRITICAL SAFETY BANNER
                if (criticalSafetySection.isNotBlank()) {
                    Surface(
                        color = Color(0xFF2A1F1B),
                        border = BorderStroke(1.dp, Color(0xFFEF5350)),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.Warning,
                                    contentDescription = "Safety Alert",
                                    tint = Color(0xFFEF5350),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "⚠️ CRITICAL SAFETY PROTOCOLS",
                                    color = Color(0xFFEF5350),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = cleanListItems(criticalSafetySection),
                                color = TextSlateWhite,
                                fontSize = 11.sp,
                                lineHeight = 15.sp
                            )
                        }
                    }
                }

                // POTENTIAL FAILURE POINTS
                if (potentialFailuresSection.isNotBlank()) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.PriorityHigh, null, tint = AmberAlert, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Potential Failure Points (Ranked)",
                                color = AmberAlert,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = cleanListItems(potentialFailuresSection),
                            color = TextSlateWhite,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                }

                // STEP TROUBLESHOOTING GUIDE
                if (stepsSection.isNotBlank()) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Task, null, tint = GreenSafe, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Step-by-Step Troubleshooting Guide",
                                color = GreenSafe,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))

                        val rawSteps = splitReportSteps(stepsSection)
                        if (rawSteps.isEmpty()) {
                            Text(
                                text = stepsSection,
                                color = TextSlateWhite,
                                fontSize = 12.sp,
                                lineHeight = 16.sp
                            )
                        } else {
                            rawSteps.forEachIndexed { index, stepBlock ->
                                DiagnosticStepItem(
                                    stepNumber = index + 1,
                                    rawText = stepBlock
                                )
                            }
                        }
                    }
                }
            }
        }

        // Manufacturer grounding search module integration
        ManufactureSearchGroundingView(
            systemType = systemType,
            componentsText = primaryComponents.ifBlank { reportText }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ManufactureSearchGroundingView(
    systemType: String,
    componentsText: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var forcePdfByExtension by remember { mutableStateOf(true) }

    // Dynamically extract suggested keywords/manufacturer models from identified components
    val suggestedChips = remember(componentsText) {
        val list = mutableListOf<String>()
        // Match standard parts, designators, or alphanumeric segments (e.g. 1N4007, SMC-12V, PV-40)
        val partRegex = Regex("([A-Za-z]+[0-9-_]+[A-Za-z0-9-_]*|[0-9]+[A-Za-z-_]+[A-Za-z0-9-_]*)")
        partRegex.findAll(componentsText).forEach { match ->
            val part = match.value.trim()
            if (part.length in 4..15 && !part.contains("http") && !part.contains("step")) {
                list.add(part)
            }
        }

        // Add cleaner parsed items from sentences
        componentsText.replace("\n", ",").split(",").forEach { raw ->
            val cleaned = raw.trim()
                .replace(Regex("^•|^-"), "")
                .replace(Regex("\\[|\\]"), "")
                .trim()
            if (cleaned.isNotBlank() && cleaned.length in 5..25 && !cleaned.contains("primary", ignoreCase = true) && !cleaned.contains("components", ignoreCase = true)) {
                list.add(cleaned)
            }
        }

        if (list.isEmpty()) {
            when {
                systemType.contains("Hydraulic", ignoreCase = true) -> {
                    list.add("Rexroth Spool Valve")
                    list.add("SMC Pressure Relief Valve")
                }
                systemType.contains("Electrical", ignoreCase = true) -> {
                    list.add("Siemens Overload Relay")
                    list.add("3-Phase AC Contactor")
                }
                systemType.contains("Pneumatic", ignoreCase = true) -> {
                    list.add("Festo 5/2 Pilot Valve")
                    list.add("FRL Air Regulator Manual")
                }
                else -> {
                    list.add("Electronic Component Manual")
                    list.add("Control Loop Diagram Specs")
                }
            }
        }
        list.distinct().take(4)
    }

    // Auto-prepopulate search queries with the first suggestion badge
    LaunchedEffect(suggestedChips) {
        if (searchQuery.isBlank() && suggestedChips.isNotEmpty()) {
            searchQuery = suggestedChips.first()
        }
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF161F30)),
        border = BorderStroke(1.dp, Color(0xFF263C5A))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Language,
                    contentDescription = null,
                    tint = CyanPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "MANUFACTURER GROUNDING LOOKUP",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }

            Text(
                text = "Retrieve verified blueprints, part datasheets, or manuals from official manufacturer directories.",
                color = TextSlateGray,
                fontSize = 10.sp,
                lineHeight = 14.sp
            )

            // Chips section
            Text(
                text = "EXTRACTED MODEL TARGETS / SUGGESTIONS:",
                color = TextSlateGray,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                suggestedChips.forEach { chipText ->
                    val isSelected = searchQuery.equals(chipText, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (isSelected) CyanPrimary.copy(alpha = 0.25f) else Color(0xFF121824))
                            .border(1.dp, if (isSelected) CyanPrimary else Color(0xFF2B3A54), RoundedCornerShape(4.dp))
                            .clickable { searchQuery = chipText }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = chipText,
                            color = if (isSelected) CyanPrimary else TextSlateWhite,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Input query field
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("grounding_search_input"),
                placeholder = { Text("Enter manufacturer part number/model...", fontSize = 11.sp, color = TextSlateGray) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CyanPrimary,
                    unfocusedBorderColor = Color(0xFF2B3A54),
                    focusedContainerColor = SlateDarkBg,
                    unfocusedContainerColor = SlateDarkBg,
                    focusedTextColor = TextSlateWhite,
                    unfocusedTextColor = TextSlateWhite
                ),
                shape = RoundedCornerShape(4.dp),
                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 12.sp)
            )

            // Filter options row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { forcePdfByExtension = !forcePdfByExtension },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Checkbox(
                    checked = forcePdfByExtension,
                    onCheckedChange = { forcePdfByExtension = it },
                    colors = CheckboxDefaults.colors(
                        checkedColor = CyanPrimary,
                        uncheckedColor = Color(0xFF2B3A54)
                    ),
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = "Request official technical document PDF (adds 'datasheet manual pdf')",
                    color = TextSlateWhite,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.SansSerif
                )
            }

            // Trigger action search button
            Button(
                onClick = {
                    if (searchQuery.isNotBlank()) {
                        val fullQuery = if (forcePdfByExtension) {
                            "$searchQuery datasheet manual pdf"
                        } else {
                            searchQuery
                        }
                        val intent = Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://www.google.com/search?q=${Uri.encode(fullQuery)}")
                        )
                        context.startActivity(intent)
                    }
                },
                enabled = searchQuery.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GreenSafe,
                    contentColor = SlateDarkBg,
                    disabledContainerColor = Color(0xFF13221E)
                ),
                shape = RoundedCornerShape(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .testTag("grounding_lookup_btn")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Launch,
                        contentDescription = "Search",
                        modifier = Modifier.size(16.dp),
                        tint = SlateDarkBg
                    )
                    Text(
                        text = "GROUNDING DATASHEET SEARCH",
                        color = SlateDarkBg,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

@Composable
fun DiagnosticStepItem(stepNumber: Int, rawText: String) {
    val lines = rawText.lines().map { it.trim() }.filter { it.isNotBlank() }
    var title = "Verify Circuit Signal State"
    var action = ""
    var expected = ""
    var ifGood = ""
    var ifBad = ""

    lines.forEach { line ->
        when {
            line.startsWith("Step", ignoreCase = true) -> {
                val cut = line.indexOf(":")
                title = if (cut != -1) line.substring(cut + 1).trim() else line
            }
            line.startsWith("Action:", ignoreCase = true) -> {
                action = line.removePrefix("Action:").trim()
            }
            line.startsWith("Expected Result:", ignoreCase = true) -> {
                expected = line.removePrefix("Expected Result:").trim()
            }
            line.startsWith("If Good:", ignoreCase = true) -> {
                ifGood = line.removePrefix("If Good:").trim()
            }
            line.startsWith("If Bad:", ignoreCase = true) -> {
                ifBad = line.removePrefix("If Bad:").trim()
            }
            else -> {
                if (action.isBlank()) action = line
            }
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = CardDarkItem),
        border = BorderStroke(1.dp, Color(0xFF333E53))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            // Header index and Title
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(CyanPrimary),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stepNumber.toString(),
                        color = SlateDarkBg,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = title.uppercase(),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Action line
            if (action.isNotBlank()) {
                Text(
                    text = buildAnnotatedString {
                        withStyle(style = SpanStyle(color = CyanPrimary, fontWeight = FontWeight.Bold)) {
                            append("Action: ")
                        }
                        append(action)
                    },
                    color = TextSlateWhite,
                    fontSize = 11.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
            }

            // Expected line
            if (expected.isNotBlank()) {
                Text(
                    text = buildAnnotatedString {
                        withStyle(style = SpanStyle(color = GreenSafe, fontWeight = FontWeight.Bold)) {
                            append("Expected Result: ")
                        }
                        append(expected)
                    },
                    color = TextSlateWhite,
                    fontSize = 11.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
            }

            // Direction pathways
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (ifGood.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .background(Color(0xFF132A1C), RoundedCornerShape(4.dp))
                            .border(0.5.dp, GreenSafe.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                            .padding(8.dp)
                    ) {
                        Text(
                            text = "IF OK: $ifGood",
                            color = Color(0xFFA3E635),
                            fontSize = 10.sp,
                            lineHeight = 13.sp
                        )
                    }
                }

                if (ifBad.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .background(Color(0xFF331B1B), RoundedCornerShape(4.dp))
                            .border(0.5.dp, Color(0xFFEF5350).copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                            .padding(8.dp)
                    ) {
                        Text(
                            text = "IF FAIL: $ifBad",
                            color = Color(0xFFFCA5A5),
                            fontSize = 10.sp,
                            lineHeight = 13.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun HistoryScreen(
    historyScans: List<DiagnosticScan>,
    onSelectItem: (DiagnosticScan) -> Unit,
    onDeleteScan: (Int) -> Unit,
    onClearAll: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .testTag("history_screen_root"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "LOGGED ARCHIVES (${historyScans.size})",
                color = TextSlateGray,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )

            if (historyScans.isNotEmpty()) {
                Text(
                    text = "Clear All",
                    color = Color.Red,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .clickable { onClearAll() }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("clear_history_btn")
                )
            }
        }

        if (historyScans.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.HistoryToggleOff,
                        contentDescription = "Empty",
                        tint = TextSlateGray,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "History Logs is Clean",
                        color = TextSlateWhite,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Run diagnostic analysis to record systems metrics offline.",
                        color = TextSlateGray,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(historyScans) { scan ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectItem(scan) }
                            .testTag("history_item_${scan.id}"),
                        shape = RoundedCornerShape(6.dp),
                        colors = CardDefaults.cardColors(containerColor = SlateDarkSurface),
                        border = BorderStroke(1.dp, Color(0xFF2E3340))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val indicatorColor = when {
                                scan.systemType.contains("Hydraulic", ignoreCase = true) -> CyanPrimary
                                scan.systemType.contains("Electrical", ignoreCase = true) -> AmberAlert
                                scan.systemType.contains("Pneumatic", ignoreCase = true) -> GreenSafe
                                else -> Color(0xFFC084FC)
                            }

                            // Dynamic Indicator block
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(indicatorColor)
                            )

                            Spacer(modifier = Modifier.width(10.dp))

                            Column(modifier = Modifier.weight(1.0f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = scan.systemType.uppercase(Locale.ROOT),
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                    Text(
                                        text = SimpleDateFormat("HH:mm - MM/dd", Locale.getDefault()).format(Date(scan.timestamp)),
                                        color = TextSlateGray,
                                        fontSize = 10.sp
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = scan.symptom,
                                    color = TextSlateGray,
                                    fontSize = 12.sp,
                                    maxLines = 1
                                )
                            }

                            Spacer(modifier = Modifier.width(10.dp))

                            IconButton(
                                onClick = { onDeleteScan(scan.id) },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Delete,
                                    contentDescription = "Delete run logs",
                                    tint = Color(0xFFEF5350),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// Utility Parser Functions to decode structured Gemini markdown layout safely
private fun parseReportSection(fullMarkdown: String, sectionName: String): String {
    val lines = fullMarkdown.lines()
    val stringBuilder = StringBuilder()
    var isReading = false

    // Handle distinct single-value inline prefixes like "Type:" or "Primary Components Identified:"
    if (sectionName.endsWith(":")) {
        lines.forEach { line ->
            if (line.contains(sectionName, ignoreCase = true)) {
                return line.substringAfter(sectionName).trim()
            }
        }
    }

    // Handle large blocks like safety lists or failure maps
    lines.forEach { line ->
        val isHeader = line.startsWith("#") || line.trim().startsWith("⚠️") || line.trim().startsWith("Potential") || line.trim().startsWith("Step-by-Step") || line.trim().startsWith("System")
        
        if (isReading) {
            // Stop if we hit another header line of different section
            if (isHeader && !line.contains(sectionName, ignoreCase = true)) {
                return stringBuilder.toString().trim()
            }
            stringBuilder.append(line).append("\n")
        } else {
            if (line.contains(sectionName, ignoreCase = true)) {
                isReading = true
            }
        }
    }

    return stringBuilder.toString().trim()
}

// Custom parser to slice step items cleanly
private fun splitReportSteps(stepsMarkdown: String): List<String> {
    val steps = mutableListOf<String>()
    var currentStep = StringBuilder()

    stepsMarkdown.lines().forEach { line ->
        if (line.trim().startsWith("Step ", ignoreCase = true)) {
            if (currentStep.isNotEmpty()) {
                steps.add(currentStep.toString().trim())
                currentStep = StringBuilder()
            }
            currentStep.append(line).append("\n")
        } else {
            if (currentStep.isNotEmpty()) {
                currentStep.append(line).append("\n")
            }
        }
    }

    if (currentStep.isNotEmpty()) {
        steps.add(currentStep.toString().trim())
    }

    return steps
}

// Format double underscores and list markers beautifully
private fun cleanListItems(text: String): String {
    return text.lines()
        .map { it.replace("^-".toRegex(), "• ").trim() }
        .filter { it.isNotBlank() }
        .joinToString("\n")
}

private fun loadUriBitmap(context: Context, uri: Uri): Bitmap? {
    return try {
        val inputStream: InputStream? = context.contentResolver.openInputStream(uri)
        BitmapFactory.decodeStream(inputStream)
    } catch (e: Exception) {
        null
    }
}

private fun getFileName(context: Context, uri: Uri): String? {
    var result: String? = null
    if (uri.scheme == "content") {
        val cursor = context.contentResolver.query(uri, null, null, null, null)
        try {
            if (cursor != null && cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (index != -1) {
                    result = cursor.getString(index)
                }
            }
        } finally {
            cursor?.close()
        }
    }
    if (result == null) {
        result = uri.path
        val cut = result?.lastIndexOf('/') ?: -1
        if (cut != -1) {
            result = result?.substring(cut + 1)
        }
    }
    return result
}

