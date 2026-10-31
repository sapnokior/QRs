package com.pluto.qrs

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import com.pluto.qrs.util.ScreenshotOcrScanner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.pluto.qrs.ui.BarcodeSlideView
import com.pluto.qrs.ui.theme.QRsTheme
import com.pluto.qrs.util.AwbUtils
import com.pluto.qrs.util.CodeType

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            QRsTheme {
                MainAppScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun MainAppScreen() {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current

    var awbInputText by remember { mutableStateOf("") }
    var selectedCodeType by remember { mutableStateOf(CodeType.QR_CODE) }
    var isShowingSlideView by remember { mutableStateOf(false) }
    var initialSlideIndex by remember { mutableIntStateOf(0) }

    val extractedAwbs = remember(awbInputText) {
        AwbUtils.extractAwbs(awbInputText)
    }

    // Camera Barcode Scanner launcher
    val scannerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val scannedText = result.data?.getStringExtra(ScannerActivity.EXTRA_AWB_TEXT) ?: ""
            if (scannedText.isNotBlank()) {
                val existingList = AwbUtils.extractAwbs(awbInputText).toMutableList()
                val newList = AwbUtils.extractAwbs(scannedText)
                for (item in newList) {
                    if (!existingList.contains(item)) {
                        existingList.add(item)
                    }
                }
                awbInputText = AwbUtils.formatAwbsForSharing(existingList)
                Toast.makeText(context, "Scanned AWBs merged!", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun launchScanner() {
        val intent = Intent(context, ScannerActivity::class.java).apply {
            putExtra(ScannerActivity.EXTRA_AWB_TEXT, awbInputText)
        }
        scannerLauncher.launch(intent)
    }

    val coroutineScope = rememberCoroutineScope()
    var isScanningOcr by remember { mutableStateOf(false) }
    var ocrProgressText by remember { mutableStateOf("") }
    var ocrFileCount by remember { mutableIntStateOf(2) }
    var scannedScreenshotItems by remember { mutableStateOf<List<com.pluto.qrs.util.ScreenshotItem>>(emptyList()) }

    val mediaPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_IMAGES
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    fun loadScreenshotList() {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            mediaPermission
        ) == PackageManager.PERMISSION_GRANTED

        if (hasPermission) {
            coroutineScope.launch {
                val items = ScreenshotOcrScanner.fetchRecentScreenshotDetails(context, limit = ocrFileCount)
                scannedScreenshotItems = items
            }
        }
    }

    LaunchedEffect(ocrFileCount) {
        loadScreenshotList()
    }

    fun runScreenshotOcr() {
        coroutineScope.launch {
            isScanningOcr = true
            ocrProgressText = "Fetching $ocrFileCount delivery screenshots..."
            val items = ScreenshotOcrScanner.fetchRecentScreenshotDetails(context, limit = ocrFileCount)
            if (items.isEmpty()) {
                scannedScreenshotItems = emptyList()
                Toast.makeText(context, "No 'Amazon Mobile Delivery' screenshots found", Toast.LENGTH_SHORT).show()
                isScanningOcr = false
                return@launch
            }

            scannedScreenshotItems = items

            val scannedItems = ScreenshotOcrScanner.scanScreenshotItemsForAwbs(
                context = context,
                items = items,
                onProgress = { scanned, total ->
                    ocrProgressText = "Scanning $scanned/$total..."
                }
            )

            scannedScreenshotItems = scannedItems

            val allExtractedAwbs = scannedItems.flatMap { it.extractedAwbs }.distinct()
            if (allExtractedAwbs.isNotEmpty()) {
                val existingList = AwbUtils.extractAwbs(awbInputText).toMutableList()
                var addedCount = 0
                for (awb in allExtractedAwbs) {
                    if (!existingList.contains(awb)) {
                        existingList.add(awb)
                        addedCount++
                    }
                }
                awbInputText = AwbUtils.formatAwbsForSharing(existingList)
                Toast.makeText(
                    context,
                    "Found $addedCount 12-digit AWBs across ${scannedItems.size} screenshots!",
                    Toast.LENGTH_LONG
                ).show()
            } else {
                Toast.makeText(context, "No 12-digit AWBs found in selected screenshots", Toast.LENGTH_SHORT).show()
            }
            isScanningOcr = false
        }
    }

    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            runScreenshotOcr()
        } else {
            Toast.makeText(context, "Permission required to access screenshots", Toast.LENGTH_SHORT).show()
        }
    }

    fun startOcrScan() {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            mediaPermission
        ) == PackageManager.PERMISSION_GRANTED

        if (hasPermission) {
            runScreenshotOcr()
        } else {
            mediaPermissionLauncher.launch(mediaPermission)
        }
    }

    if (isShowingSlideView) {
        BarcodeSlideView(
            awbs = extractedAwbs,
            initialIndex = initialSlideIndex,
            initialCodeType = selectedCodeType,
            onBack = { isShowingSlideView = false }
        )
    } else {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("AWB Generator & Barcode Tools", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            Text("12-Digit QR & Barcode Generator", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    actions = {
                        IconButton(onClick = { launchScanner() }) {
                            Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan Barcodes")
                        }
                        IconButton(onClick = {
                            val formatted = AwbUtils.formatAwbsForSharing(extractedAwbs)
                            AwbUtils.shareToWhatsApp(context, formatted)
                        }) {
                            Icon(Icons.Default.Share, contentDescription = "Share to WhatsApp")
                        }
                        IconButton(onClick = {
                            context.startActivity(Intent(context, AboutActivity::class.java))
                        }) {
                            Icon(Icons.Default.Info, contentDescription = "About App")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {

                // Top Header Card with Scanner shortcut
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Camera Scanner",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "Scan 12-digit barcodes only & collect AWBs automatically",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                            )
                        }

                        Button(
                            onClick = { launchScanner() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary
                            )
                        ) {
                            Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Scan")
                        }
                    }
                }

                // OCR Screenshot Scanner Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "OCR Screenshot Scanner",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                Text(
                                    text = if (isScanningOcr) ocrProgressText else "Scan recent screenshots & extract 12-digit AWBs",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            // File Count Stepper [- count +]
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Files:",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(end = 6.dp)
                                )

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    shadowElevation = 1.dp
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                    ) {
                                        IconButton(
                                            onClick = { if (ocrFileCount > 1) ocrFileCount-- },
                                            modifier = Modifier.size(32.dp),
                                            enabled = !isScanningOcr
                                        ) {
                                            Icon(
                                                Icons.Default.Remove,
                                                contentDescription = "Decrease file count",
                                                modifier = Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.tertiary
                                            )
                                        }

                                        Text(
                                            text = "$ocrFileCount",
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 15.sp,
                                            modifier = Modifier.padding(horizontal = 6.dp)
                                        )

                                        IconButton(
                                            onClick = { if (ocrFileCount < 35) ocrFileCount++ },
                                            modifier = Modifier.size(32.dp),
                                            enabled = !isScanningOcr
                                        ) {
                                            Icon(
                                                Icons.Default.Add,
                                                contentDescription = "Increase file count",
                                                modifier = Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.tertiary
                                            )
                                        }
                                    }
                                }
                            }

                            // Scan Button
                            if (isScanningOcr) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(end = 8.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(24.dp),
                                        strokeWidth = 2.5.dp,
                                        color = MaterialTheme.colorScheme.tertiary
                                    )
                                }
                            } else {
                                Button(
                                    onClick = { startOcrScan() },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.tertiary
                                    )
                                ) {
                                    Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Scan")
                                }
                            }
                        }

                        // List of Scanned Screenshots with File Paths & View Photo buttons
                        if (scannedScreenshotItems.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Scanned Screenshots (${scannedScreenshotItems.size}):",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )

                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    scannedScreenshotItems.forEachIndexed { index, item ->
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.surface,
                                            shadowElevation = 1.dp
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .combinedClickable(
                                                            onClick = {
                                                                if (item.extractedAwbs.isNotEmpty()) {
                                                                    val awbText = item.extractedAwbs.joinToString("\n")
                                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                    AwbUtils.copyToClipboard(context, awbText, "Copied AWB: ${item.extractedAwbs.joinToString(", ")}")

                                                                    val existingList = AwbUtils.extractAwbs(awbInputText).toMutableList()
                                                                    var added = false
                                                                    item.extractedAwbs.forEach { awb ->
                                                                        if (!existingList.contains(awb)) {
                                                                            existingList.add(awb)
                                                                            added = true
                                                                        }
                                                                    }
                                                                    if (added) {
                                                                        awbInputText = AwbUtils.formatAwbsForSharing(existingList)
                                                                    }
                                                                }
                                                            },
                                                            onLongClick = {
                                                                if (item.extractedAwbs.isNotEmpty()) {
                                                                    val awbText = item.extractedAwbs.joinToString("\n")
                                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                    AwbUtils.copyToClipboard(context, awbText, "Copied AWB: ${item.extractedAwbs.joinToString(", ")}")

                                                                    val existingList = AwbUtils.extractAwbs(awbInputText).toMutableList()
                                                                    var added = false
                                                                    item.extractedAwbs.forEach { awb ->
                                                                        if (!existingList.contains(awb)) {
                                                                            existingList.add(awb)
                                                                            added = true
                                                                        }
                                                                    }
                                                                    if (added) {
                                                                        awbInputText = AwbUtils.formatAwbsForSharing(existingList)
                                                                    }
                                                                }
                                                            }
                                                        )
                                                ) {
                                                    Text(
                                                        text = "${index + 1}. ${item.formattedTime}",
                                                        fontWeight = FontWeight.Bold,
                                                        fontFamily = FontFamily.Monospace,
                                                        fontSize = 13.sp,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    if (item.extractedAwbs.isNotEmpty()) {
                                                        Text(
                                                            text = "AWBs Found: ${item.extractedAwbs.joinToString(", ")}",
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.padding(top = 2.dp)
                                                        )
                                                    } else {
                                                        Text(
                                                            text = "No 12-digit AWB found",
                                                            fontSize = 11.sp,
                                                            color = MaterialTheme.colorScheme.outline,
                                                            modifier = Modifier.padding(top = 2.dp)
                                                        )
                                                    }
                                                }

                                                Spacer(modifier = Modifier.width(8.dp))

                                                OutlinedButton(
                                                    onClick = {
                                                        ScreenshotOcrScanner.openPhotoViewer(context, item.uri)
                                                    },
                                                    modifier = Modifier.height(34.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Default.Visibility,
                                                        contentDescription = "View Photo",
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text("View Photo", fontSize = 11.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Multiline Input Field for 12-Digit AWBs
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.QrCode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Enter 12-Digit AWBs",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }

                            if (extractedAwbs.isNotEmpty()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(
                                        text = "${extractedAwbs.size} Valid AWBs",
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = awbInputText,
                            onValueChange = { awbInputText = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp),
                            placeholder = {
                                Text("Enter or paste 12-digit AWB numbers (one per line, e.g. 123456789012)...")
                            },
                            textStyle = androidx.compose.ui.text.TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 15.sp
                            ),
                            trailingIcon = {
                                if (awbInputText.isNotEmpty()) {
                                    IconButton(onClick = { awbInputText = "" }) {
                                        Icon(Icons.Default.Clear, contentDescription = "Clear Text")
                                    }
                                }
                            },
                            maxLines = 15
                        )

                        // Quick Action Buttons (Paste, Extract, Clear)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val clipText = clipboardManager.getText()?.text ?: ""
                                    if (clipText.isNotBlank()) {
                                        awbInputText = if (awbInputText.isBlank()) clipText else "$awbInputText\n$clipText"
                                    } else {
                                        Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Paste", fontSize = 12.sp)
                            }

                            OutlinedButton(
                                onClick = {
                                    val cleaned = AwbUtils.formatAwbsForSharing(extractedAwbs)
                                    awbInputText = cleaned
                                    Toast.makeText(context, "Filtered ${extractedAwbs.size} 12-digit AWBs", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.weight(1.3f)
                            ) {
                                Icon(Icons.Default.FilterAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Clean AWBs", fontSize = 12.sp)
                            }

                            OutlinedButton(
                                onClick = { awbInputText = "" },
                                modifier = Modifier.weight(0.9f)
                            ) {
                                Text("Clear", fontSize = 12.sp)
                            }
                        }
                    }
                }

                // Code Format Choice (QR Code vs 1D Barcode)
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Code Format for Slide View",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )

                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = selectedCodeType == CodeType.QR_CODE,
                            onClick = { selectedCodeType = CodeType.QR_CODE },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                        ) {
                            Text("QR Code")
                        }
                        SegmentedButton(
                            selected = selectedCodeType == CodeType.BARCODE_128,
                            onClick = { selectedCodeType = CodeType.BARCODE_128 },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                        ) {
                            Text("1D Barcode (Code 128)")
                        }
                    }
                }

                // Primary Generate / Slide View Action Button
                Button(
                    onClick = {
                        if (extractedAwbs.isEmpty()) {
                            Toast.makeText(context, "Please enter at least one 12-digit AWB number", Toast.LENGTH_SHORT).show()
                        } else {
                            initialSlideIndex = 0
                            isShowingSlideView = true
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                    shape = RoundedCornerShape(14.dp),
                    enabled = extractedAwbs.isNotEmpty()
                ) {
                    Icon(Icons.Default.Slideshow, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Generate & View Slides (${extractedAwbs.size})",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Action Bar: Copy All & Share to WhatsApp
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ElevatedButton(
                        onClick = {
                            val formatted = AwbUtils.formatAwbsForSharing(extractedAwbs)
                            AwbUtils.copyToClipboard(context, formatted, "Copied ${extractedAwbs.size} AWBs")
                        },
                        modifier = Modifier.weight(1f),
                        enabled = extractedAwbs.isNotEmpty()
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copy All")
                    }

                    ElevatedButton(
                        onClick = {
                            val formatted = AwbUtils.formatAwbsForSharing(extractedAwbs)
                            AwbUtils.shareToWhatsApp(context, formatted)
                        },
                        modifier = Modifier.weight(1.3f),
                        enabled = extractedAwbs.isNotEmpty(),
                        colors = ButtonDefaults.elevatedButtonColors(
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share to WhatsApp")
                    }
                }

                // Extracted AWBs List preview with tap to view slide
                if (extractedAwbs.isNotEmpty()) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Detected 12-Digit AWBs (Tap to open slide):",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodyMedium
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                extractedAwbs.forEachIndexed { index, awb ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        shadowElevation = 2.dp,
                                        modifier = Modifier.clickable {
                                            initialSlideIndex = index
                                            isShowingSlideView = true
                                        }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                Icons.Default.QrCode,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp),
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = awb,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
