package com.palaniali13.smscallbridge

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val BgDark = Color(0xFF0B1220)
private val Panel = Color(0xFF121A2B)
private val PanelBorder = Color(0xFF1E293B)
private val FieldBg = Color(0xFF0F172A)
private val Accent = Color(0xFF38BDF8)
private val Good = Color(0xFF34D399)
private val Bad = Color(0xFFF87171)
private val Muted = Color(0xFF94A3B8)

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        NotificationHelper.ensureChannel(this)

        val config = Config(this)
        if (config.isConfigured && config.serviceEnabled && !CommandService.isRunning) {
            try {
                ContextCompat.startForegroundService(
                    this,
                    Intent(this, CommandService::class.java)
                )
            } catch (_: Exception) {
                // Ignore; user can start the service from the dashboard.
            }
        }

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Accent,
                    onPrimary = BgDark,
                    background = BgDark,
                    onBackground = Color.White,
                    surface = Panel,
                    onSurface = Color.White,
                    surfaceVariant = PanelBorder,
                    onSurfaceVariant = Muted,
                    outline = PanelBorder,
                    error = Bad
                )
            ) {
                Dashboard()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
    }

    companion object {
        var resumeTick by mutableStateOf(0)
            private set
    }
}

@Composable
private fun Dashboard() {
    val context = LocalContext.current
    val config = remember { Config(context) }
    val scope = rememberCoroutineScope()

    var token by rememberSaveable { mutableStateOf(config.botToken) }
    var chatId by rememberSaveable { mutableStateOf(config.chatId) }
    var showToken by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf("") }
    var message by remember {
        mutableStateOf(
            config.lastStatus.ifBlank {
                "Bot token aur chat ID save karke service start karein."
            }
        )
    }
    var permVersion by remember { mutableStateOf(0) }
    var serviceOn by remember { mutableStateOf(CommandService.isRunning) }
    var batteryRestricted by remember { mutableStateOf(isBatteryOptimized(context)) }
    var lastSeenStatus by remember { mutableStateOf(config.lastStatus) }
    var launcherVisible by remember { mutableStateOf(LauncherVisibility.isVisible(context)) }
    var showHideDialog by remember { mutableStateOf(false) }
    var autoPermissionRequested by rememberSaveable { mutableStateOf(false) }

    val resumeTick = MainActivity.resumeTick
    LaunchedEffect(resumeTick) {
        serviceOn = CommandService.isRunning
        batteryRestricted = isBatteryOptimized(context)
        launcherVisible = LauncherVisibility.isVisible(context)
        permVersion++
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(2500)
            serviceOn = CommandService.isRunning
            batteryRestricted = isBatteryOptimized(context)
            launcherVisible = LauncherVisibility.isVisible(context)
            val latest = config.lastStatus
            if (latest.isNotBlank() && latest != lastSeenStatus) {
                lastSeenStatus = latest
                message = latest
            }
        }
    }

    val smsGranted = remember(permVersion) {
        hasPermission(context, Manifest.permission.READ_SMS) &&
            hasPermission(context, Manifest.permission.RECEIVE_SMS)
    }
    val callGranted = remember(permVersion) {
        hasPermission(context, Manifest.permission.READ_CALL_LOG)
    }
    val notificationsGranted = remember(permVersion) {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            hasPermission(context, Manifest.permission.POST_NOTIFICATIONS)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permVersion++
        message = "Permission request complete."
    }

    fun saveConfig(): Boolean {
        val trimmedToken = token.trim()
        val trimmedChatId = chatId.trim()
        if (trimmedToken.isBlank() || trimmedChatId.isBlank()) {
            message = "Bot token aur chat ID dono zaroori hain."
            return false
        }
        if (!trimmedToken.contains(":")) {
            message = "Bot token galat lag raha hai. BotFather se poora token copy karein."
            return false
        }
        if (trimmedChatId.toLongOrNull() == null) {
            message = "Chat ID numeric hona chahiye (jaise 123456789). Auto-detect use karein."
            return false
        }
        config.botToken = trimmedToken
        config.chatId = trimmedChatId
        return true
    }

    fun requestPermissions() {
        val permissions = mutableListOf(
            Manifest.permission.READ_SMS,
            Manifest.permission.RECEIVE_SMS,
            Manifest.permission.READ_CALL_LOG
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissionLauncher.launch(permissions.toTypedArray())
    }

    // Android does not allow auto-granting runtime permissions. This asks for
    // all of them as soon as the app is opened for the first time.
    LaunchedEffect(Unit) {
        if (!autoPermissionRequested) {
            autoPermissionRequested = true
            if (!smsGranted || !callGranted || !notificationsGranted) {
                delay(600)
                requestPermissions()
            }
        }
    }

    fun toggleService() {
        if (busy.isNotEmpty()) return
        if (!serviceOn) {
            if (!saveConfig()) return
            if (!smsGranted) {
                message = "Live forwarding ke liye pehle SMS permission grant karein."
                return
            }
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, CommandService::class.java)
                )
                config.serviceEnabled = true
                serviceOn = true
                message = "Service start ho gayi. Telegram se /sms ya /calls bhejein."
            } catch (e: Exception) {
                message = "Service start nahi hui: ${e.message}"
            }
        } else {
            context.stopService(Intent(context, CommandService::class.java))
            config.serviceEnabled = false
            serviceOn = false
            message = "Service band kar di gayi."
        }
    }

    // First run: once SMS + call-log permissions are granted, start the service
    // automatically so the user only has to tap Allow in the system dialogs.
    LaunchedEffect(smsGranted, callGranted) {
        if (serviceOn) {
            config.autoStartDone = true
            return@LaunchedEffect
        }
        if (!config.autoStartDone && smsGranted && callGranted && config.isConfigured) {
            // Let the permission dialog close and the activity resume first.
            delay(700)
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, CommandService::class.java)
                )
                config.serviceEnabled = true
                config.autoStartDone = true
                serviceOn = true
                message = "Permissions granted. Service auto-start ho gayi."
            } catch (e: Exception) {
                message = "Service auto-start nahi hui: ${e.message}. Start Service dabao."
            }
        }
    }

    fun detectChat() {
        if (busy.isNotEmpty()) return
        val trimmedToken = token.trim()
        if (trimmedToken.isBlank() || !trimmedToken.contains(":")) {
            message = "Pehle BotFather ka bot token enter karein."
            return
        }
        config.botToken = trimmedToken
        busy = "Detect chat ID"
        scope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    TelegramApi(config.botToken).detectChatId()
                }
            } catch (e: Exception) {
                ChatDetectResult(null, null, e.message ?: "Network error")
            }
            busy = ""
            val found = result.chatId
            if (found != null) {
                chatId = found
                config.chatId = found
                message = buildString {
                    append("Chat ID mil gaya: ").append(found)
                    if (!result.title.isNullOrBlank()) {
                        append(" (").append(result.title).append(")")
                    }
                }
            } else {
                message = result.error
                    ?: "Chat ID nahi mila. Pehle Telegram me bot ko /start bhejein."
            }
        }
    }

    fun runAction(label: String, block: suspend () -> TgResult) {
        if (busy.isNotEmpty()) return
        if (!saveConfig()) return
        busy = label
        scope.launch {
            val result = try {
                withContext(Dispatchers.IO) { block() }
            } catch (e: Exception) {
                TgResult(false, e.message ?: e.javaClass.simpleName)
            }
            busy = ""
            message = if (result.ok) {
                "$label successful."
            } else {
                "$label failed: ${result.description}"
            }
        }
    }

    fun testConnection() {
        runAction("Test connection") {
            val api = TelegramApi(config.botToken)
            val me = api.getMe()
            if (!me.ok) {
                me
            } else {
                api.sendMessage(
                    config.chatId,
                    "✅ SMS Call Bridge connected.\nAgar yeh message mila to setup sahi hai."
                )
            }
        }
    }

    fun exportSms() {
        if (busy.isNotEmpty()) return
        if (!saveConfig()) return
        if (!smsGranted) {
            message = "SMS export ke liye pehle SMS permission grant karein."
            return
        }
        busy = "SMS export"
        scope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    ExportManager.sendSms(
                        context,
                        TelegramApi(config.botToken),
                        config.chatId
                    )
                }
            } catch (e: Exception) {
                TgResult(false, e.message ?: "Error")
            }
            busy = ""
            message = if (result.ok) {
                "SMS export Telegram par bhej diya."
            } else {
                "SMS export failed: ${result.description}"
            }
        }
    }

    fun exportCalls() {
        if (busy.isNotEmpty()) return
        if (!saveConfig()) return
        if (!callGranted) {
            message = "Call export ke liye pehle call log permission grant karein."
            return
        }
        busy = "Call export"
        scope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    ExportManager.sendCalls(
                        context,
                        TelegramApi(config.botToken),
                        config.chatId
                    )
                }
            } catch (e: Exception) {
                TgResult(false, e.message ?: "Error")
            }
            busy = ""
            message = if (result.ok) {
                "Call history Telegram par bhej di."
            } else {
                "Call export failed: ${result.description}"
            }
        }
    }

    fun openBatterySettings() {
        try {
            context.startActivity(
                Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:${context.packageName}")
                )
            )
        } catch (_: Exception) {
            try {
                context.startActivity(
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                )
            } catch (_: Exception) {
                message = "Battery settings open nahi hui. Settings se manually disable karein."
            }
        }
    }

    fun openNotificationSettings() {
        try {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            } else {
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:${context.packageName}")
                )
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            message = "Notification settings open nahi hui."
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(BgDark)
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Accent.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("💬", fontSize = 24.sp)
                }
                Column {
                    Text(
                        "SMS Call Bridge",
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Doosre phone ka SMS + call log, Telegram par",
                        color = Muted,
                        fontSize = 12.sp
                    )
                }
            }

            if (busy.isNotEmpty()) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp)),
                    color = Accent,
                    trackColor = PanelBorder
                )
            }

            SectionCard("Status") {
                StatusRow(
                    "Bridge service",
                    if (serviceOn) "Running" else "Stopped",
                    serviceOn
                )
                StatusRow(
                    "SMS permission",
                    if (smsGranted) "Granted" else "Needed",
                    smsGranted
                )
                StatusRow(
                    "Call log permission",
                    if (callGranted) "Granted" else "Needed",
                    callGranted
                )
                StatusRow(
                    "Notifications",
                    if (notificationsGranted) "Allowed" else "Blocked",
                    notificationsGranted
                )
                StatusRow(
                    "Battery",
                    if (batteryRestricted) "Optimized" else "Unrestricted",
                    !batteryRestricted
                )
                StatusRow(
                    "App icon",
                    if (launcherVisible) "Visible" else "Hidden",
                    launcherVisible
                )
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(FieldBg)
                    .border(1.dp, PanelBorder, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    "LAST ACTIVITY",
                    color = Muted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp
                )
                Text(
                    message,
                    color = Color(0xFFE2E8F0),
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = 17.sp
                )
            }

            SectionCard(
                "Telegram Setup",
                "BotFather se bot token lein. Apne bot ko Telegram par /start bhejein, phir chat ID auto-detect karein."
            ) {
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text("Bot token") },
                    placeholder = { Text("123456789:AAH...") },
                    singleLine = true,
                    visualTransformation = if (showToken) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                    trailingIcon = {
                        TextButton(onClick = { showToken = !showToken }) {
                            Text(
                                if (showToken) "Hide" else "Show",
                                color = Accent,
                                fontSize = 11.sp
                            )
                        }
                    }
                )
                OutlinedTextField(
                    value = chatId,
                    onValueChange = { chatId = it },
                    label = { Text("Chat ID") },
                    placeholder = { Text("123456789") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = { detectChat() },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = busy.isEmpty()
                ) {
                    Text("Auto-detect Chat ID")
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            if (saveConfig()) message = "Config save ho gayi."
                        },
                        modifier = Modifier.weight(1f),
                        enabled = busy.isEmpty(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Accent,
                            contentColor = BgDark
                        )
                    ) {
                        Text("Save", fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = { testConnection() },
                        modifier = Modifier.weight(1f),
                        enabled = busy.isEmpty()
                    ) {
                        Text("Test")
                    }
                }
            }

            SectionCard(
                "Permissions",
                "SMS, call log aur notification permissions zaroori hain. Battery optimization off karein taaki service background me chale."
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { requestPermissions() },
                        modifier = Modifier.weight(1f),
                        enabled = busy.isEmpty(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Accent,
                            contentColor = BgDark
                        )
                    ) {
                        Text("Grant Access", fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = { openBatterySettings() },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Battery")
                    }
                }
                OutlinedButton(
                    onClick = { openNotificationSettings() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Notification settings")
                }
                Text(
                    "Agar permission block ho jaye: App Info → 3-dot menu → Allow restricted settings, phir dobara try karein.",
                    color = Muted,
                    fontSize = 10.sp,
                    lineHeight = 14.sp
                )
            }

            SectionCard(
                "Background Service",
                "Service on rakhne se Telegram commands suni jati hain aur reboot ke baad auto-start hota hai."
            ) {
                Button(
                    onClick = { toggleService() },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = busy.isEmpty(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (serviceOn) Color(0xFF7F1D1D) else Color(0xFF047857),
                        contentColor = Color.White
                    )
                ) {
                    Text(
                        if (serviceOn) "Stop Service" else "Start Service",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            SectionCard(
                "App Visibility",
                "Launcher se app icon hide karein. Background service aur SMS forwarding chalti rahegi."
            ) {
                if (launcherVisible) {
                    OutlinedButton(
                        onClick = {
                            when {
                                !serviceOn -> {
                                    message = "Pehle Start Service karein, phir icon hide karein."
                                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                                }
                                !notificationsGranted -> {
                                    message = "Pehle notification permission allow karein, phir hide karein."
                                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                                }
                                else -> showHideDialog = true
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Hide App Icon")
                    }
                } else {
                    Button(
                        onClick = {
                            val shown = LauncherVisibility.setVisible(context, true)
                            if (shown) {
                                launcherVisible = true
                                message = "App icon wapas visible hai."
                            } else {
                                message = "App icon show nahi hua. Settings se app kholein."
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF047857),
                            contentColor = Color.White
                        )
                    ) {
                        Text("Show App Icon", fontWeight = FontWeight.SemiBold)
                    }
                }
                Text(
                    "Unhide: Telegram /show ya dialer me *#*#4433#*#*. " +
                        "Notification par tap karke bhi app khol sakte hain. " +
                        "Settings → Apps me app dikhti rahegi.",
                    color = Muted,
                    fontSize = 10.sp,
                    lineHeight = 14.sp
                )
            }

            SectionCard(
                "Manual Export",
                "Telegram par document file bhejne ke liye:"
            ) {
                Button(
                    onClick = { exportSms() },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = busy.isEmpty() && smsGranted,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Accent,
                        contentColor = BgDark
                    )
                ) {
                    Text("/sms — All SMS (.txt)", fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = { exportCalls() },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = busy.isEmpty() && callGranted
                ) {
                    Text("/calls — Call history (.csv)")
                }
            }

            SectionCard("Telegram Commands") {
                CommandRow("/sms", "Saare SMS ek TXT file me")
                CommandRow("/calls", "Incoming, outgoing, missed calls CSV me")
                CommandRow("/status", "Service aur permission status")
                CommandRow("/hide", "App icon launcher se hide karein")
                CommandRow("/show", "App icon wapas visible karein")
                CommandRow("/help", "Command list")
            }

            Text(
                "Sirf aapka configured chat ID commands use kar sakta hai. " +
                    "Live SMS automatically forward hote hain, chahe service band ho.",
                color = Muted,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
            Spacer(Modifier.height(8.dp))
        }
    }

    if (showHideDialog) {
        AlertDialog(
            onDismissRequest = { showHideDialog = false },
            title = { Text("App icon hide karein?") },
            text = {
                Text(
                    "Launcher se icon gayab ho jayega. App background me chalti rahegi " +
                        "aur SMS forward karti rahegi.\n\n" +
                        "Unhide karne ke liye:\n" +
                        "• Telegram par /show bhejein\n" +
                        "• Dialer me *#*#4433#*#* dial karein\n" +
                        "• Notification par tap karke app kholen, phir 'Show App Icon' dabayein.\n\n" +
                        "Launcher icon hide hota hai; Settings → Apps aur notification " +
                        "drawer me app dikhti rahegi (Android requirement).\n\n" +
                        "Service band karne se pehle 'Show App Icon' dabayein."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showHideDialog = false
                        val hidden = LauncherVisibility.setVisible(context, false)
                        if (hidden) {
                            launcherVisible = false
                            Toast.makeText(
                                context,
                                "App icon hide ho gaya. Unhide: /show ya *#*#4433#*#*",
                                Toast.LENGTH_LONG
                            ).show()
                            (context as? Activity)?.finish()
                        } else {
                            message = "App icon hide nahi hua. Dobara try karein."
                        }
                    }
                ) {
                    Text("Hide", color = Bad)
                }
            },
            dismissButton = {
                TextButton(onClick = { showHideDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SectionCard(
    title: String,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Panel)
            .border(1.dp, PanelBorder, RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                title,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    color = Muted,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }
        }
        content()
    }
}

@Composable
private fun StatusRow(label: String, value: String, ok: Boolean) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Muted, fontSize = 13.sp)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (ok) Good else Bad)
            )
            Text(
                value,
                color = if (ok) Good else Bad,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun CommandRow(command: String, description: String) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            command,
            color = Accent,
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(64.dp)
        )
        Text(description, color = Muted, fontSize = 12.sp)
    }
}

private fun hasPermission(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) ==
        PackageManager.PERMISSION_GRANTED

private fun isBatteryOptimized(context: Context): Boolean {
    val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        ?: return false
    return !powerManager.isIgnoringBatteryOptimizations(context.packageName)
}
