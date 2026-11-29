package com.supermobile.applock

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.LockReset
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.supermobile.applock.data.AppLockRepository
import com.supermobile.applock.model.AppItem
import com.supermobile.applock.service.LockService
import com.supermobile.applock.ui.theme.AppLockProTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private lateinit var repository: AppLockRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        repository = AppLockRepository.getInstance(this)

        setContent {
            AppLockProTheme {
                MainAppScreen(repository = repository)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Start lock service if configured and permissions granted
        if (repository.isPinSet && repository.isServiceEnabled &&
            hasUsageStatsPermission(this) && hasOverlayPermission(this)
        ) {
            LockService.startService(this)
        }
    }
}

fun hasUsageStatsPermission(context: Context): Boolean {
    val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
    val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        )
    } else {
        @Suppress("DEPRECATION")
        appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        )
    }
    return mode == AppOpsManager.MODE_ALLOWED
}

fun hasOverlayPermission(context: Context): Boolean {
    return Settings.canDrawOverlays(context)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainAppScreen(repository: AppLockRepository) {
    val context = LocalContext.current
    var isPinSet by remember { mutableStateOf(repository.isPinSet) }
    var isServiceEnabled by remember { mutableStateOf(repository.isServiceEnabled) }

    var hasUsagePermission by remember { mutableStateOf(hasUsageStatsPermission(context)) }
    var hasOverlayPermissionState by remember { mutableStateOf(hasOverlayPermission(context)) }

    var showChangePinDialog by remember { mutableStateOf(false) }

    val coroutineScope = rememberCoroutineScope()
    var appList by remember { mutableStateOf<List<AppItem>>(emptyList()) }
    var isLoadingApps by remember { mutableStateOf(true) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("All") } // All, Locked, Unlocked

    // Load installed apps
    fun reloadApps() {
        coroutineScope.launch {
            isLoadingApps = true
            val apps = withContext(Dispatchers.IO) {
                loadInstalledApps(context, repository)
            }
            appList = apps
            isLoadingApps = false
        }
    }

    LaunchedEffect(isPinSet) {
        if (isPinSet) {
            reloadApps()
        }
    }

    // Refresh permissions on lifecycle
    LaunchedEffect(Unit) {
        hasUsagePermission = hasUsageStatsPermission(context)
        hasOverlayPermissionState = hasOverlayPermission(context)
    }

    if (!isPinSet) {
        // Initial PIN Setup Screen
        PinSetupScreen(
            title = "Set Up Master PIN",
            subtitle = "Create a 4-digit PIN to secure your applications",
            onPinCreated = { pin ->
                repository.setPin(pin)
                isPinSet = true
                if (hasUsagePermission && hasOverlayPermissionState) {
                    LockService.startService(context)
                }
            }
        )
    } else {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Shield,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("AppLock Pro", fontWeight = FontWeight.Bold)
                        }
                    },
                    actions = {
                        IconButton(onClick = { showChangePinDialog = true }) {
                            Icon(
                                imageVector = Icons.Default.Key,
                                contentDescription = "Change PIN"
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            }
        ) { innerPadding ->
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                color = MaterialTheme.colorScheme.background
            ) {
                Column(
                    modifier = Modifier.fillMaxSize()
                ) {
                    // Service & Permissions Status Banner
                    ServiceStatusHeader(
                        isServiceEnabled = isServiceEnabled,
                        hasUsagePermission = hasUsagePermission,
                        hasOverlayPermission = hasOverlayPermissionState,
                        onServiceToggle = { enabled ->
                            isServiceEnabled = enabled
                            repository.isServiceEnabled = enabled
                            if (enabled && hasUsagePermission && hasOverlayPermissionState) {
                                LockService.startService(context)
                            } else if (!enabled) {
                                LockService.stopService(context)
                            }
                        },
                        onRequestUsagePermission = {
                            val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                            context.startActivity(intent)
                        },
                        onRequestOverlayPermission = {
                            val intent = Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${context.packageName}")
                            )
                            context.startActivity(intent)
                        }
                    )

                    // Search & Filter Bar
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search apps...") },
                            leadingIcon = {
                                Icon(Icons.Default.Search, contentDescription = null)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp)
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = selectedFilter == "All",
                                onClick = { selectedFilter = "All" },
                                label = { Text("All (${appList.size})") }
                            )
                            FilterChip(
                                selected = selectedFilter == "Locked",
                                onClick = { selectedFilter = "Locked" },
                                label = { Text("Locked (${appList.count { it.isLocked }})") },
                                leadingIcon = if (selectedFilter == "Locked") {
                                    { Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else null
                            )
                            FilterChip(
                                selected = selectedFilter == "Unlocked",
                                onClick = { selectedFilter = "Unlocked" },
                                label = { Text("Unlocked (${appList.count { !it.isLocked }})") }
                            )
                        }
                    }

                    // App List
                    val filteredApps = appList.filter { app ->
                        val matchesSearch = app.appName.contains(searchQuery, ignoreCase = true) ||
                                app.packageName.contains(searchQuery, ignoreCase = true)
                        val matchesFilter = when (selectedFilter) {
                            "Locked" -> app.isLocked
                            "Unlocked" -> !app.isLocked
                            else -> true
                        }
                        matchesSearch && matchesFilter
                    }

                    if (isLoadingApps) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator()
                                Spacer(modifier = Modifier.height(16.dp))
                                Text("Loading applications...")
                            }
                        }
                    } else if (filteredApps.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No applications found",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(filteredApps, key = { it.packageName }) { app ->
                                AppListItem(
                                    app = app,
                                    onToggleLock = { isLocked ->
                                        repository.setAppLocked(app.packageName, isLocked)
                                        appList = appList.map {
                                            if (it.packageName == app.packageName) it.copy(isLocked = isLocked)
                                            else it
                                        }
                                        if (isServiceEnabled && hasUsagePermission && hasOverlayPermissionState) {
                                            LockService.startService(context)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showChangePinDialog) {
        ChangePinDialog(
            repository = repository,
            onPinChanged = { newPin ->
                repository.setPin(newPin)
                showChangePinDialog = false
            },
            onDismiss = { showChangePinDialog = false }
        )
    }
}

@Composable
fun ServiceStatusHeader(
    isServiceEnabled: Boolean,
    hasUsagePermission: Boolean,
    hasOverlayPermission: Boolean,
    onServiceToggle: (Boolean) -> Unit,
    onRequestUsagePermission: () -> Unit,
    onRequestOverlayPermission: () -> Unit
) {
    val allPermissionsGranted = hasUsagePermission && hasOverlayPermission

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (allPermissionsGranted && isServiceEnabled)
                MaterialTheme.colorScheme.primaryContainer
            else
                MaterialTheme.colorScheme.errorContainer
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (allPermissionsGranted && isServiceEnabled)
                            Icons.Default.Security
                        else
                            Icons.Default.Warning,
                        contentDescription = null,
                        tint = if (allPermissionsGranted && isServiceEnabled)
                            MaterialTheme.colorScheme.onPrimaryContainer
                        else
                            MaterialTheme.colorScheme.onErrorContainer
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (allPermissionsGranted && isServiceEnabled)
                            "AppLock Protection Active"
                        else
                            "Action Required",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (allPermissionsGranted && isServiceEnabled)
                            MaterialTheme.colorScheme.onPrimaryContainer
                        else
                            MaterialTheme.colorScheme.onErrorContainer
                    )
                }

                Switch(
                    checked = isServiceEnabled,
                    onCheckedChange = onServiceToggle
                )
            }

            if (!hasUsagePermission || !hasOverlayPermission) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "AppLock needs permissions to monitor apps and display the lock screen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )

                Spacer(modifier = Modifier.height(8.dp))

                if (!hasUsagePermission) {
                    Button(
                        onClick = onRequestUsagePermission,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Grant Usage Access Permission")
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }

                if (!hasOverlayPermission) {
                    Button(
                        onClick = onRequestOverlayPermission,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Grant Overlay Permission")
                    }
                }
            }
        }
    }
}

@Composable
fun AppListItem(
    app: AppItem,
    onToggleLock: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (app.icon != null) {
            Image(
                bitmap = app.icon.toBitmap(48, 48).asImageBitmap(),
                contentDescription = app.appName,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
            )
        } else {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.width(16.dp))

        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = app.appName,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                text = app.packageName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Switch(
            checked = app.isLocked,
            onCheckedChange = onToggleLock
        )
    }
}

@Composable
fun PinSetupScreen(
    title: String,
    subtitle: String,
    onPinCreated: (String) -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var step by remember { mutableStateOf(1) } // 1: Create, 2: Confirm
    var errorMessage by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Spacer(modifier = Modifier.height(32.dp))

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Default.Shield,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(72.dp)
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = if (step == 1) title else "Confirm Master PIN",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = if (step == 1) subtitle else "Re-enter your 4-digit PIN to confirm",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(24.dp))

            // Dots indicator
            val currentInput = if (step == 1) pin else confirmPin
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(4) { index ->
                    val isFilled = index < currentInput.length
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    errorMessage != null -> MaterialTheme.colorScheme.error
                                    isFilled -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.outlineVariant
                                }
                            )
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            errorMessage?.let {
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        // Keypad
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            val keys = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf("C", "0", "DEL")
            )

            for (row in keys) {
                Row(
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    for (key in row) {
                        KeypadButton(
                            text = key,
                            onClick = {
                                errorMessage = null
                                var current = if (step == 1) pin else confirmPin
                                when (key) {
                                    "C" -> current = ""
                                    "DEL" -> if (current.isNotEmpty()) current = current.dropLast(1)
                                    else -> {
                                        if (current.length < 4) {
                                            current += key
                                            if (current.length == 4) {
                                                if (step == 1) {
                                                    pin = current
                                                    step = 2
                                                    return@KeypadButton
                                                } else {
                                                    if (current == pin) {
                                                        onPinCreated(pin)
                                                    } else {
                                                        errorMessage = "PINs do not match. Start over."
                                                        pin = ""
                                                        confirmPin = ""
                                                        step = 1
                                                        return@KeypadButton
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                if (step == 1) pin = current else confirmPin = current
                            }
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
fun ChangePinDialog(
    repository: AppLockRepository,
    onPinChanged: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var oldPinInput by remember { mutableStateOf("") }
    var newPinInput by remember { mutableStateOf("") }
    var confirmNewPinInput by remember { mutableStateOf("") }
    var step by remember { mutableStateOf(1) } // 1: Verify Old, 2: New PIN, 3: Confirm New
    var error by remember { mutableStateOf<String?>(null) }
    // VULNERABILIDAD #4 FIX: límite de intentos también en cambio de PIN
    var oldPinAttempts by remember { mutableStateOf(0) }
    val maxOldPinAttempts = 3

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(when (step) {
                1 -> "Enter Current PIN"
                2 -> "Enter New PIN"
                else -> "Confirm New PIN"
            })
        },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val input = when (step) {
                    1 -> oldPinInput
                    2 -> newPinInput
                    else -> confirmNewPinInput
                }
                // VULNERABILIDAD #3 FIX: PIN oculto con PasswordVisualTransformation
                OutlinedTextField(
                    value = input,
                    onValueChange = {
                        if (it.length <= 4 && it.all { char -> char.isDigit() }) {
                            error = null
                            when (step) {
                                1 -> oldPinInput = it
                                2 -> newPinInput = it
                                else -> confirmNewPinInput = it
                            }
                        }
                    },
                    label = { Text("PIN") },
                    singleLine = true,
                    isError = error != null,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                )

                error?.let {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                if (step == 1 && oldPinAttempts > 0) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "${maxOldPinAttempts - oldPinAttempts} attempt(s) remaining",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when (step) {
                        1 -> {
                            if (repository.isLockedOut()) {
                                error = "Too many attempts. Wait ${repository.lockoutRemainingSeconds()}s"
                                return@Button
                            }
                            if (repository.verifyPin(oldPinInput)) {
                                repository.resetFailedAttempts()
                                step = 2
                                error = null
                                oldPinInput = ""
                            } else {
                                oldPinAttempts++
                                repository.recordFailedAttempt()
                                if (oldPinAttempts >= maxOldPinAttempts) {
                                    onDismiss() // cerrar diálogo tras 3 intentos fallidos
                                } else {
                                    error = "Incorrect PIN"
                                    oldPinInput = ""
                                }
                            }
                        }
                        2 -> {
                            if (newPinInput.length == 4) {
                                // VULNERABILIDAD #5 FIX: no permitir PIN igual al anterior
                                if (repository.verifyPin(newPinInput)) {
                                    error = "New PIN must be different from current PIN"
                                } else {
                                    step = 3
                                    error = null
                                }
                            } else {
                                error = "PIN must be exactly 4 digits"
                            }
                        }
                        else -> {
                            if (confirmNewPinInput == newPinInput) {
                                onPinChanged(newPinInput)
                            } else {
                                error = "PINs do not match"
                                confirmNewPinInput = ""
                            }
                        }
                    }
                }
            ) {
                Text(when (step) { 1 -> "Next"; 2 -> "Next"; else -> "Save" })
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

private fun loadInstalledApps(context: Context, repository: AppLockRepository): List<AppItem> {
    val pm = context.packageManager
    val lockedPackages = repository.getLockedPackages()

    val intent = Intent(Intent.ACTION_MAIN, null).apply {
        addCategory(Intent.CATEGORY_LAUNCHER)
    }

    val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
    } else {
        @Suppress("DEPRECATION")
        pm.queryIntentActivities(intent, 0)
    }

    val ourPackage = context.packageName

    return resolveInfos
        .mapNotNull { resolveInfo ->
            val pkgName = resolveInfo.activityInfo.packageName
            if (pkgName == ourPackage) return@mapNotNull null

            val appName = resolveInfo.loadLabel(pm).toString()
            val icon = resolveInfo.loadIcon(pm)
            val isSystem = (resolveInfo.activityInfo.applicationInfo.flags and
                    android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0

            AppItem(
                packageName = pkgName,
                appName = appName,
                icon = icon,
                isLocked = lockedPackages.contains(pkgName),
                isSystemApp = isSystem
            )
        }
        .distinctBy { it.packageName }
        .sortedWith(compareBy({ !it.isLocked }, { it.appName.lowercase() }))
}
