package com.example.ui.screens.tools

import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import coil.compose.AsyncImage
import com.example.data.local.MovieDatabase
import com.example.data.local.VaultItemEntity
import com.example.data.preferences.PreferencesManager
import com.example.player.AudioPlayerManager
import com.example.ui.components.DmxEmptyState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

@Composable
fun PrivateVaultScreen(
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember(context) { PreferencesManager(context) }
    val dao = remember(context) { MovieDatabase.getDatabase(context).movieDao() }
    val vaultItems by dao.getAllVaultItems().collectAsState(initial = emptyList())

    var isUnlocked by remember { mutableStateOf(false) }
    var pinInput by remember { mutableStateOf("") }
    var confirmPinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }
    val hasExistingPin = prefs.vaultPinHash.isNotBlank()

    fun sha256(pin: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(pin.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun launchBiometricIfAvailable() {
        val activity = context as? FragmentActivity ?: return
        val bm = BiometricManager.from(context)
        if (bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL) != BiometricManager.BIOMETRIC_SUCCESS) {
            return
        }
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(context),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    isUnlocked = true
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock DMXplay Private Vault")
            .setSubtitle("Verify identity to access hidden media")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            .build()
        prompt.authenticate(info)
    }

    LaunchedEffect(Unit) {
        if (hasExistingPin && prefs.biometricVaultEnabled) {
            launchBiometricIfAvailable()
        }
    }

    suspend fun importUriToVault(uri: Uri, mediaType: String) {
        withContext(Dispatchers.IO) {
            runCatching {
                val vaultDir = File(context.filesDir, "vault").apply { if (!exists()) mkdirs() }
                val nomedia = File(vaultDir, ".nomedia")
                if (!nomedia.exists()) nomedia.createNewFile()

                val mime = context.contentResolver.getType(uri).orEmpty()
                val ext = when {
                    mime.contains("mp4") -> "mp4"
                    mime.contains("png") -> "png"
                    mime.contains("webp") -> "webp"
                    mime.contains("mpeg") -> "mp3"
                    mime.contains("audio") -> "m4a"
                    mediaType == "video" -> "mp4"
                    mediaType == "audio" -> "m4a"
                    else -> "jpg"
                }
                val displayName = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null }
                    ?: "vault_${System.currentTimeMillis()}.$ext"
                val dest = File(vaultDir, "v_${System.currentTimeMillis()}.$ext")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { out -> input.copyTo(out) }
                }
                val resolvedMime = mime.ifBlank {
                    when (mediaType.lowercase()) {
                        "video" -> "video/mp4"
                        "audio" -> "audio/mpeg"
                        else -> "image/jpeg"
                    }
                }
                dao.insertVaultItem(
                    VaultItemEntity(
                        id = java.util.UUID.randomUUID().toString(),
                        originalTitle = displayName,
                        mediaType = mediaType.lowercase(),
                        mimeType = resolvedMime,
                        internalFilePath = dest.absolutePath,
                        sizeBytes = dest.length()
                    )
                )
            }
        }
        Toast.makeText(context, "Moved safely into Private Vault", Toast.LENGTH_SHORT).show()
    }

    // Play-compliant zero-permission Photo & Video Picker + SAF Audio Picker
    val visualMediaPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val mime = context.contentResolver.getType(uri).orEmpty()
            val type = if (mime.startsWith("video")) "video" else "image"
            scope.launch { importUriToVault(uri, type) }
        }
    }

    val audioPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch { importUriToVault(uri, "audio") }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column {
                    Text("Private Media Vault", fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text("Hidden from system gallery (.nomedia)", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (isUnlocked) {
                IconButton(onClick = { isUnlocked = false }) {
                    Icon(Icons.Filled.Lock, contentDescription = "Lock Vault")
                }
            }
        }

        if (!isUnlocked) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    shape = RoundedCornerShape(26.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.EnhancedEncryption,
                            contentDescription = "Vault Lock",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = if (hasExistingPin) "Enter 4-Digit Vault PIN" else "Create 4-Digit Vault PIN",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        OutlinedTextField(
                            value = pinInput,
                            onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) pinInput = it },
                            label = { Text("PIN") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                            shape = CircleShape,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (!hasExistingPin) {
                            OutlinedTextField(
                                value = confirmPinInput,
                                onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) confirmPinInput = it },
                                label = { Text("Confirm PIN") },
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                singleLine = true,
                                shape = CircleShape,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (!pinError.isNullOrBlank()) {
                            Text(pinError!!, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                        }
                        Button(
                            onClick = {
                                if (!hasExistingPin) {
                                    if (pinInput.length < 4) {
                                        pinError = "PIN must be at least 4 digits."
                                    } else if (pinInput != confirmPinInput) {
                                        pinError = "PINs do not match."
                                    } else {
                                        prefs.vaultPinHash = sha256(pinInput)
                                        pinError = null
                                        isUnlocked = true
                                    }
                                } else {
                                    if (sha256(pinInput) == prefs.vaultPinHash) {
                                        pinError = null
                                        isUnlocked = true
                                    } else {
                                        pinError = "Incorrect PIN."
                                    }
                                }
                            },
                            shape = CircleShape,
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text(if (hasExistingPin) "Unlock Vault" else "Set PIN & Unlock", fontWeight = FontWeight.Bold)
                        }
                        if (hasExistingPin && prefs.biometricVaultEnabled) {
                            OutlinedButton(
                                onClick = { launchBiometricIfAvailable() },
                                shape = CircleShape,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Filled.Fingerprint, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Use Biometrics / Device Lock")
                            }
                        }
                    }
                }
            }
        } else {
            // Unlocked Vault UI
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        visualMediaPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                        )
                    },
                    shape = CircleShape,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Hide Photo/Video", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = { audioPicker.launch(arrayOf("audio/*")) },
                    shape = CircleShape,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.MusicNote, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Hide Audio", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (vaultItems.isEmpty()) {
                DmxEmptyState(
                    title = "Vault is Empty",
                    subtitle = "Hide private videos, photos, and songs securely inside DMXplay+.",
                    actionLabel = "Add Photo or Video",
                    onAction = {
                        visualMediaPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                        )
                    }
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 100.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(vaultItems, key = { it.id }) { item ->
                        val file = File(item.internalFilePath)
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (!file.exists()) return@clickable
                                    if (item.mediaType.equals("audio", true)) {
                                        AudioPlayerManager.playSingleUri(context, Uri.fromFile(file), item.originalTitle)
                                    } else {
                                        runCatching {
                                            val contentUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                                                setDataAndType(contentUri, if (item.mediaType.equals("video", true)) "video/*" else "image/*")
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(viewIntent)
                                        }
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (item.mediaType.equals("image", true) && file.exists()) {
                                        AsyncImage(
                                            model = file,
                                            contentDescription = item.originalTitle,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(
                                            imageVector = if (item.mediaType.equals("video", true)) Icons.Filled.Movie else Icons.Filled.AudioFile,
                                            contentDescription = item.mediaType,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.originalTitle, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${item.mediaType.uppercase()} • ${(item.sizeBytes / 1024L)} KB", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            if (file.exists()) {
                                                val destDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                                                val dest = File(destDir, item.originalTitle)
                                                file.copyTo(dest, overwrite = true)
                                                file.delete()
                                                MediaScannerConnection.scanFile(context, arrayOf(dest.absolutePath), null, null)
                                            }
                                            dao.deleteVaultItem(item.id)
                                        }
                                        Toast.makeText(context, "Restored to Downloads", Toast.LENGTH_SHORT).show()
                                    }
                                }) {
                                    Icon(Icons.Filled.LockOpen, contentDescription = "Restore")
                                }
                                IconButton(onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            if (file.exists()) file.delete()
                                            dao.deleteVaultItem(item.id)
                                        }
                                    }
                                }) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete", tint = Color(0xFFFF454F))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
