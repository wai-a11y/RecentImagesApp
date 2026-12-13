package com.example.myapplication

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    MainScreen()
                }
            }
        }
    }
}

private fun shareImages(context: Context, uris: List<Uri>) {
    if (uris.isEmpty()) return
    val intent = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).apply {
            type = "image/*"
            putExtra(Intent.EXTRA_STREAM, uris.first())
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
    context.startActivity(Intent.createChooser(intent, "Share images"))
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun MainScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var images by remember { mutableStateOf<List<RecentImage>>(emptyList()) }
    var hasPermission by remember { mutableStateOf(false) }
    var isRefreshing by remember { mutableStateOf(false) }

    // Selection state
    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }

    val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        android.Manifest.permission.READ_MEDIA_IMAGES
    else
        android.Manifest.permission.READ_EXTERNAL_STORAGE

    suspend fun loadImages() {
        withContext(Dispatchers.IO) {
            images = queryRecentImages(context)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }

    val trashLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            selectedIds = emptySet()
            isSelectionMode = false
            scope.launch { loadImages() }
        }
    }

    LaunchedEffect(Unit) {
        hasPermission = ContextCompat.checkSelfPermission(
            context, permission
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPermission) permissionLauncher.launch(permission)
    }

    LaunchedEffect(hasPermission) {
        if (hasPermission) loadImages()
    }

    if (!hasPermission) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Need photo permission to show recent images")
            Spacer(Modifier.height(16.dp))
            Button(onClick = { permissionLauncher.launch(permission) }) {
                Text("Grant permission")
            }
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {

            // Selection-mode toolbar
            if (isSelectionMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${selectedIds.size} selected")

                    Row {
                        TextButton(onClick = {
                            isSelectionMode = false
                            selectedIds = emptySet()
                        }) {
                            Text("Cancel")
                        }

                        TextButton(
                            enabled = selectedIds.isNotEmpty(),
                            onClick = {
                                val uris = images
                                    .filter { selectedIds.contains(it.id) }
                                    .map { it.uri }
                                shareImages(context, uris)
                                selectedIds = emptySet()
                                isSelectionMode = false
                            }
                        ) {
                            Text("Share")
                        }

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            TextButton(
                                enabled = selectedIds.isNotEmpty(),
                                onClick = {
                                    // Only MediaStore URIs are valid for createTrashRequest
                                    val uris = images
                                        .filter { selectedIds.contains(it.id) }
                                        .map { it.uri }
                                        .filter { it.authority == "media" }

                                    if (uris.isNotEmpty()) {
                                        try {
                                            val request = android.provider.MediaStore
                                                .createTrashRequest(
                                                    context.contentResolver,
                                                    uris,
                                                    true
                                                )
                                            trashLauncher.launch(
                                                androidx.activity.result.IntentSenderRequest
                                                    .Builder(request.intentSender)
                                                    .build()
                                            )
                                        } catch (e: Exception) {
                                            // e.g. IllegalArgumentException for invalid URIs
                                        }
                                    }
                                }
                            ) {
                                Text("Move to Trash")
                            }
                        } else {
                            Text(
                                "Trash requires Android 11+",
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                        }
                    }
                }
            }

            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = {
                    scope.launch {
                        isRefreshing = true
                        loadImages()
                        isRefreshing = false
                    }
                }
            ) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(4.dp)
                ) {
                    items(images, key = { it.id }) { image ->
                        val isSelected = selectedIds.contains(image.id)

                        Box {
                            AsyncImage(
                                model = image.uri,
                                contentDescription = null,
                                modifier = Modifier
                                    .padding(2.dp)
                                    .aspectRatio(1f)
                                    .combinedClickable(
                                        onClick = {
                                            if (isSelectionMode) {
                                                selectedIds =
                                                    if (selectedIds.contains(image.id))
                                                        selectedIds - image.id
                                                    else
                                                        selectedIds + image.id
                                            } else {
                                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                                    setDataAndType(image.uri, "image/*")
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                context.startActivity(intent)
                                            }
                                        },
                                        onLongClick = {
                                            isSelectionMode = true
                                            selectedIds = selectedIds + image.id
                                        }
                                    ),
                                contentScale = ContentScale.Crop
                            )

                            if (isSelected) {
                                Box(
                                    modifier = Modifier
                                        .matchParentSize()
                                        .padding(2.dp)
                                ) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                                        modifier = Modifier.matchParentSize()
                                    ) {}
                                    Text(
                                        "✓",
                                        modifier = Modifier.align(Alignment.Center),
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = MaterialTheme.colorScheme.onPrimary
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