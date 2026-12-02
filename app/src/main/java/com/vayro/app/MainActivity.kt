package com.vayro.app

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.os.Build
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder

private data class VayroColors(
    val background: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val primary: Color,
    val accent: Color,
    val text: Color,
    val muted: Color,
    val navigation: Color
)

private fun colorsFor(mode: String): VayroColors = when (mode) {
    "ocean" -> VayroColors(Color(0xFF071725), Color(0xFF10283A), Color(0xFF17384F), Color(0xFF20A4FF), Color(0xFF37E0D0), Color.White, Color(0xFF9DB8C9), Color(0xFF0A1D2C))
    "emerald" -> VayroColors(Color(0xFF071711), Color(0xFF10271D), Color(0xFF19382A), Color(0xFF21B879), Color(0xFF8BE0B5), Color.White, Color(0xFFA1B9AA), Color(0xFF0B2017))
    "purple" -> VayroColors(Color(0xFF100B1D), Color(0xFF211632), Color(0xFF302044), Color(0xFF9B70FF), Color(0xFFE0A7FF), Color.White, Color(0xFFB9A9C9), Color(0xFF180F25))
    "light" -> VayroColors(Color(0xFFF2F5FA), Color.White, Color(0xFFE8EEF7), Color(0xFF1769D2), Color(0xFF00A6A6), Color(0xFF152238), Color(0xFF68778D), Color(0xFFE8EDF5))
    else -> VayroColors(Color(0xFF080D18), Color(0xFF121C2D), Color(0xFF1A2940), Color(0xFF287CFF), Color(0xFF19D5E5), Color.White, Color(0xFF9BAAC0), Color(0xFF0C1423))
}

private data class ServerConfig(
    val id: Long,
    val title: String,
    val protocol: String,
    val host: String,
    val port: String,
    val raw: String
)

private enum class AppPage(val label: String) {
    HOME("خانه"), SERVERS("سرورها"), TOOLS("ابزارها"), SETTINGS("تنظیمات")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { VayroRoot() }
    }
}

@Composable
private fun VayroRoot() {
    val context = LocalContext.current
    var configs by remember { mutableStateOf(loadConfigs(context)) }
    var themeMode by remember { mutableStateOf(context.getSharedPreferences("vayro_settings", Context.MODE_PRIVATE).getString("theme", "midnight") ?: "midnight") }
    var page by remember { mutableStateOf(AppPage.HOME) }
    var selectedId by remember { mutableStateOf<Long?>(configs.firstOrNull()?.id) }
    var showImport by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }
    var importError by remember { mutableStateOf<String?>(null) }
    var showClearDialog by remember { mutableStateOf(false) }
    var vpnPermissionGranted by remember { mutableStateOf(false) }
    var pendingConfig by remember { mutableStateOf<String?>(null) }
    var vpnState by remember { mutableStateOf("disconnected") }
    var vpnError by remember { mutableStateOf("") }
    fun startVpn(rawConfig: String) {
        val intent = Intent(context, VayroVpnService::class.java).apply {
            action = VayroVpnService.ACTION_CONNECT
            putExtra(VayroVpnService.EXTRA_CONFIG, rawConfig)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent) else context.startService(intent)
    }
    LaunchedEffect(Unit) {
        val prefs = context.getSharedPreferences("vayro_vpn_state", Context.MODE_PRIVATE)
        // Recover from a previous process death: a persisted "connecting" state
        // must not leave the connect button disabled forever.
        val previousState = prefs.getString("state", "disconnected") ?: "disconnected"
        if (previousState == "connecting" || previousState == "disconnecting") {
            prefs.edit()
                .putString("state", "disconnected")
                .putString("error", "تلاش قبلی کامل نشد؛ دوباره اتصال را امتحان کن.")
                .apply()
        }
        while (true) {
            vpnState = prefs.getString("state", "disconnected") ?: "disconnected"
            vpnError = prefs.getString("error", "") ?: ""
            kotlinx.coroutines.delay(900)
        }
    }
    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        // Re-check Android's authoritative VPN consent state instead of relying only
        // on the activity result code.
        vpnPermissionGranted = VpnService.prepare(context) == null
        if (vpnPermissionGranted && pendingConfig != null) {
            startVpn(pendingConfig!!)
            pendingConfig = null
        } else {
            Toast.makeText(context, "اجازه VPN داده نشد.", Toast.LENGTH_LONG).show()
        }
    }
    val colors = colorsFor(themeMode)

    LaunchedEffect(configs) { saveConfigs(context, configs) }
    LaunchedEffect(themeMode) {
        context.getSharedPreferences("vayro_settings", Context.MODE_PRIVATE).edit().putString("theme", themeMode).apply()
    }

    val colorScheme = if (themeMode == "light") {
        lightColorScheme(
            primary = colors.primary, secondary = colors.accent, background = colors.background,
            surface = colors.surface, onSurface = colors.text, onBackground = colors.text
        )
    } else {
        darkColorScheme(
            primary = colors.primary, secondary = colors.accent, background = colors.background,
            surface = colors.surface, onSurface = colors.text, onBackground = colors.text
        )
    }

    MaterialTheme(colorScheme = colorScheme) {
        Scaffold(
            containerColor = colors.background,
            bottomBar = {
                NavigationBar(containerColor = colors.navigation, tonalElevation = 0.dp) {
                    AppPage.values().forEach { item ->
                        val icon = when (item) {
                            AppPage.HOME -> Icons.Default.Home
                            AppPage.SERVERS -> Icons.Default.Dns
                            AppPage.TOOLS -> Icons.Default.Build
                            AppPage.SETTINGS -> Icons.Default.Settings
                        }
                        NavigationBarItem(
                            selected = page == item,
                            onClick = { page = item },
                            icon = { Icon(icon, contentDescription = item.label) },
                            label = { Text(item.label, fontSize = 11.sp) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = colors.primary,
                                selectedTextColor = colors.primary,
                                indicatorColor = colors.primary.copy(alpha = 0.14f),
                                unselectedIconColor = colors.muted,
                                unselectedTextColor = colors.muted
                            )
                        )
                    }
                }
            }
        ) { padding ->
            Box(
                Modifier.fillMaxSize().padding(padding).background(
                    Brush.verticalGradient(listOf(colors.background, colors.background, colors.surface.copy(alpha = 0.55f)))
                )
            ) {
                when (page) {
                    AppPage.HOME -> HomePage(
                        colors = colors,
                        configs = configs,
                        selectedId = selectedId,
                        onOpenServers = { page = AppPage.SERVERS },
                        onImport = { importText = ""; importError = null; showImport = true },
                        onSelectServer = { selectedId = it },
                        vpnPermissionGranted = vpnPermissionGranted,
                        vpnState = vpnState,
                        vpnError = vpnError,
                        onConnect = {
                            val selected = configs.firstOrNull { it.id == selectedId } ?: configs.firstOrNull()
                            if (selected == null) {
                                Toast.makeText(context, "ابتدا یک کانفیگ اضافه و انتخاب کن.", Toast.LENGTH_LONG).show()
                            } else {
                                Toast.makeText(context, "درخواست اتصال به VAYRO ارسال شد.", Toast.LENGTH_SHORT).show()
                                pendingConfig = selected.raw
                                val consentIntent = VpnService.prepare(context)
                                if (consentIntent == null) {
                                    vpnPermissionGranted = true
                                    startVpn(selected.raw)
                                    pendingConfig = null
                                } else {
                                    vpnPermissionLauncher.launch(consentIntent)
                                }
                            }
                        },
                        onDisconnect = {
                            val intent = Intent(context, VayroVpnService::class.java).apply {
                                action = VayroVpnService.ACTION_DISCONNECT
                            }
                            context.startService(intent)
                        }
                    )
                    AppPage.SERVERS -> ServersPage(
                        colors = colors,
                        configs = configs,
                        selectedId = selectedId,
                        onSelect = { selectedId = it },
                        onAdd = { importText = ""; importError = null; showImport = true },
                        onDelete = { id ->
                            configs = configs.filterNot { it.id == id }
                            if (selectedId == id) selectedId = configs.firstOrNull()?.id
                            Toast.makeText(context, "کانفیگ حذف شد", Toast.LENGTH_SHORT).show()
                        }
                    )
                    AppPage.TOOLS -> ToolsPage(
                        colors = colors,
                        configCount = configs.size,
                        onImport = {
                            importText = readClipboard(context)
                            importError = null
                            showImport = true
                        },
                        onExport = {
                            if (configs.isEmpty()) {
                                Toast.makeText(context, "هنوز کانفیگی برای خروجی وجود ندارد", Toast.LENGTH_SHORT).show()
                            } else {
                                shareBackup(context, configs)
                            }
                        },
                        onOpenServers = { page = AppPage.SERVERS }
                    )
                    AppPage.SETTINGS -> SettingsPage(
                        colors = colors,
                        themeMode = themeMode,
                        onThemeChange = { themeMode = it },
                        onClear = { showClearDialog = true }
                    )
                }
            }
        }

        if (showImport) {
            AlertDialog(
                onDismissRequest = { showImport = false; importError = null },
                title = { Text("افزودن کانفیگ") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Text("یک لینک یا چند لینک را وارد کن. هر کانفیگ را در یک خط قرار بده.", color = colors.muted, fontSize = 12.sp)
                        OutlinedTextField(
                            value = importText,
                            onValueChange = { importText = it; importError = null },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("لینک کانفیگ") },
                            placeholder = { Text("vless://...") },
                            minLines = 3,
                            maxLines = 7,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = colors.primary,
                                unfocusedBorderColor = colors.muted.copy(alpha = 0.45f),
                                focusedLabelColor = colors.primary,
                                cursorColor = colors.primary
                            )
                        )
                        importError?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
                        TextButton(onClick = {
                            importText = readClipboard(context)
                            importError = null
                        }) {
                            Icon(Icons.Default.ContentPaste, null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("چسباندن از کلیپ‌بورد")
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val parsed = importText.lineSequence().mapNotNull { parseConfig(it.trim()) }.toList()
                        if (parsed.isEmpty()) {
                            importError = "لینک معتبری پیدا نشد. فرمت لینک را بررسی کن."
                        } else {
                            val fresh = parsed.filterNot { item -> configs.any { it.raw == item.raw } }
                            configs = configs + fresh
                            selectedId = fresh.firstOrNull()?.id ?: selectedId
                            showImport = false
                            importText = ""
                            importError = null
                            Toast.makeText(context, "${fresh.size} کانفیگ جدید اضافه شد", Toast.LENGTH_SHORT).show()
                        }
                    }) { Text("ذخیره") }
                },
                dismissButton = { TextButton(onClick = { showImport = false; importError = null }) { Text("انصراف") } },
                containerColor = colors.surface,
                titleContentColor = colors.text,
                textContentColor = colors.text
            )
        }

        if (showClearDialog) {
            AlertDialog(
                onDismissRequest = { showClearDialog = false },
                title = { Text("پاک‌کردن همه کانفیگ‌ها؟") },
                text = { Text("این کار فقط کانفیگ‌های ذخیره‌شده داخل VAYRO را حذف می‌کند.") },
                confirmButton = {
                    TextButton(onClick = {
                        configs = emptyList()
                        selectedId = null
                        showClearDialog = false
                        Toast.makeText(context, "فهرست کانفیگ‌ها پاک شد", Toast.LENGTH_SHORT).show()
                    }) { Text("پاک‌کردن", color = Color(0xFFE45D69)) }
                },
                dismissButton = { TextButton(onClick = { showClearDialog = false }) { Text("انصراف") } },
                containerColor = colors.surface,
                titleContentColor = colors.text,
                textContentColor = colors.muted
            )
        }
    }
}

@Composable
private fun HomePage(
    colors: VayroColors,
    configs: List<ServerConfig>,
    selectedId: Long?,
    onOpenServers: () -> Unit,
    onImport: () -> Unit,
    onSelectServer: (Long) -> Unit,
    vpnPermissionGranted: Boolean,
    vpnState: String,
    vpnError: String,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit
) {
    val selected = configs.firstOrNull { it.id == selectedId } ?: configs.firstOrNull()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(17.dp)
    ) {
        BrandHeader(colors, "کنترل‌سنتر امن و هوشمند")
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = colors.surface)
        ) {
            Box(
                Modifier.fillMaxWidth().background(
                    Brush.linearGradient(listOf(colors.surfaceAlt, colors.surface, colors.primary.copy(alpha = 0.16f)))
                ).padding(21.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Box(
                        Modifier.size(118.dp).background(
                            Brush.radialGradient(listOf(colors.primary.copy(alpha = 0.35f), colors.surfaceAlt, colors.surface)),
                            CircleShape
                        ),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            Modifier.size(78.dp).background(
                                Brush.linearGradient(listOf(colors.primary, colors.accent)),
                                CircleShape
                            ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Security, null, tint = Color.White, modifier = Modifier.size(37.dp))
                        }
                    }
                    Spacer(Modifier.height(15.dp))
                    Text("VAYRO PROTECTION", color = colors.accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                    Spacer(Modifier.height(7.dp))
                    Text(
                        when (vpnState) {
                            "connected" -> "اتصال برقرار است"
                            "connecting" -> "در حال اتصال…"
                            "disconnecting" -> "در حال قطع اتصال…"
                            "error" -> "اتصال برقرار نشد"
                            else -> "اتصال هنوز فعال نیست"
                        },
                        color = colors.text, fontSize = 20.sp, fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        when (vpnState) {
                            "connected" -> "ترافیک شبکه از تونل انتخاب‌شده عبور می‌کند."
                            "connecting" -> "VAYRO در حال راه‌اندازی موتور اتصال است."
                            "disconnecting" -> "در حال بستن تونل VPN."
                            "error" -> vpnError.ifBlank { "اتصال ناموفق بود؛ کانفیگ و دسترسی شبکه را بررسی کن." }
                            else -> "با اتصال، اندروید مجوز رسمی VPN را نمایش می‌دهد و پس از تأیید، تلاش برای برقراری تونل آغاز می‌شود."
                        },
                        color = colors.muted, fontSize = 12.sp
                    )
                    Spacer(Modifier.height(17.dp))
                    Button(
                        onClick = { if (vpnState == "connected") onDisconnect() else onConnect() },
                        enabled = vpnState != "connecting" && vpnState != "disconnecting",
                        modifier = Modifier.fillMaxWidth().height(51.dp),
                        shape = RoundedCornerShape(15.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.primary)
                    ) {
                        Icon(Icons.Default.Security, null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (vpnState == "connected") "قطع اتصال" else if (vpnState == "connecting") "در حال اتصال…" else "اتصال به سرور", fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(9.dp))
                    TextButton(onClick = onImport) {
                        Icon(Icons.Default.Add, null)
                        Spacer(Modifier.width(6.dp))
                        Text("افزودن سرور جدید")
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard(colors, "سرورها", configs.size.toString(), Icons.Default.Dns, Modifier.weight(1f))
            MetricCard(colors, "تم فعال", themeLabelFor(colors), Icons.Default.Palette, Modifier.weight(1f))
            MetricCard(colors, "امنیت", "محلی", Icons.Default.Security, Modifier.weight(1f))
        }

        SectionHeading("سرور انتخاب‌شده", "مشاهده همه", colors, onOpenServers)
        if (selected == null) {
            EmptyCard(colors, "هنوز سروری نداری", "با افزودن لینک VLESS، VMess، Trojan یا Shadowsocks شروع کن.")
        } else {
            ServerRowCard(colors, selected, selectedId == selected.id, onSelect = { onSelectServer(selected.id) }, onDelete = null)
        }

        SectionHeading("دسترسی سریع", null, colors, null)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickAction(colors, "مدیریت سرورها", Icons.Default.Dns, Modifier.weight(1f), onOpenServers)
            QuickAction(colors, "افزودن کانفیگ", Icons.Default.Add, Modifier.weight(1f), onImport)
        }
        Spacer(Modifier.height(3.dp))
        Text("VAYRO • Version 0.2.0", color = colors.muted, fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
private fun ServersPage(
    colors: VayroColors,
    configs: List<ServerConfig>,
    selectedId: Long?,
    onSelect: (Long) -> Unit,
    onAdd: () -> Unit,
    onDelete: (Long) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = configs.filter {
        it.title.contains(query, ignoreCase = true) ||
            it.protocol.contains(query, ignoreCase = true) ||
            it.host.contains(query, ignoreCase = true)
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp)) {
        BrandHeader(colors, "همه کانفیگ‌ها در یک‌جا")
        Spacer(Modifier.height(15.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("جست‌وجوی نام، پروتکل یا میزبان") },
            leadingIcon = { Icon(Icons.Default.Search, null, tint = colors.muted) },
            shape = RoundedCornerShape(15.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = colors.primary,
                unfocusedBorderColor = colors.muted.copy(alpha = 0.4f),
                focusedTextColor = colors.text,
                unfocusedTextColor = colors.text,
                cursorColor = colors.primary
            )
        )
        Spacer(Modifier.height(13.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${filtered.size} سرور", color = colors.muted, fontSize = 12.sp)
            Spacer(Modifier.weight(1f))
            Button(onClick = onAdd, shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.buttonColors(containerColor = colors.primary)) {
                Icon(Icons.Default.Add, null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(5.dp))
                Text("افزودن")
            }
        }
        Spacer(Modifier.height(10.dp))
        if (filtered.isEmpty()) {
            EmptyCard(
                colors,
                if (configs.isEmpty()) "فهرست سرورها خالی است" else "نتیجه‌ای پیدا نشد",
                if (configs.isEmpty()) "از دکمه افزودن برای واردکردن کانفیگ استفاده کن." else "عبارت جست‌وجو را تغییر بده."
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                items(filtered, key = { it.id }) { server ->
                    ServerRowCard(
                        colors = colors,
                        server = server,
                        selected = server.id == selectedId,
                        onSelect = { onSelect(server.id) },
                        onDelete = { onDelete(server.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ToolsPage(
    colors: VayroColors,
    configCount: Int,
    onImport: () -> Unit,
    onExport: () -> Unit,
    onOpenServers: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        BrandHeader(colors, "ابزارهای کاربردی")
        ToolCard(colors, "واردکردن از کلیپ‌بورد", "لینک کانفیگ کپی‌شده را سریع وارد کن.", Icons.Default.ContentPaste, onImport)
        ToolCard(colors, "پشتیبان‌گیری از کانفیگ‌ها", "خروجی متنی از ${configCount} کانفیگ ذخیره‌شده بگیر.", Icons.Default.Share, onExport)
        ToolCard(colors, "رفتن به مدیریت سرورها", "جست‌وجو، انتخاب و حذف کانفیگ‌ها.", Icons.Default.Dns, onOpenServers)
        Card(
            colors = CardDefaults.cardColors(containerColor = colors.surface),
            shape = RoundedCornerShape(18.dp)
        ) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Default.Info, null, tint = colors.accent)
                Spacer(Modifier.width(11.dp))
                Column {
                    Text("ابزارهای بیشتر در راه‌اند", color = colors.text, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text("اسکن QR، بررسی وضعیت سرور و آمار ترافیک پس از اضافه‌شدن هسته اتصال به نسخه‌های بعدی می‌آیند.", color = colors.muted, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun SettingsPage(
    colors: VayroColors,
    themeMode: String,
    onThemeChange: (String) -> Unit,
    onClear: () -> Unit
) {
    val themes = listOf(
        Triple("midnight", "Midnight", Color(0xFF287CFF)),
        Triple("ocean", "Deep Ocean", Color(0xFF20A4FF)),
        Triple("emerald", "Emerald", Color(0xFF21B879)),
        Triple("purple", "Nebula", Color(0xFF9B70FF)),
        Triple("light", "Clean Light", Color(0xFF1769D2))
    )
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        BrandHeader(colors, "شخصی‌سازی تجربه VAYRO")
        Text("انتخاب پوسته", color = colors.text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Text("ظاهر برنامه را مطابق سلیقه‌ات تغییر بده.", color = colors.muted, fontSize = 12.sp)
        themes.forEach { (id, title, swatch) ->
            Card(
                modifier = Modifier.fillMaxWidth().clickable { onThemeChange(id) },
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = if (themeMode == id) colors.surfaceAlt else colors.surface)
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(38.dp).background(swatch, CircleShape))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(title, color = colors.text, fontWeight = FontWeight.SemiBold)
                        Text(if (id == "light") "روشن و مینیمال" else "تیره و چشم‌نواز", color = colors.muted, fontSize = 11.sp)
                    }
                    if (themeMode == id) Icon(Icons.Default.CheckCircle, null, tint = colors.accent)
                }
            }
        }
        Spacer(Modifier.height(3.dp))
        Card(colors = CardDefaults.cardColors(containerColor = colors.surface), shape = RoundedCornerShape(17.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                InfoLine(colors, "نسخه برنامه", "0.2.0")
                InfoLine(colors, "ذخیره‌سازی", "روی همین دستگاه")
                InfoLine(colors, "موتور اتصال", "در حال توسعه")
            }
        }
        Card(
            modifier = Modifier.fillMaxWidth().clickable { onClear() },
            colors = CardDefaults.cardColors(containerColor = Color(0xFF9E3542).copy(alpha = 0.13f)),
            shape = RoundedCornerShape(16.dp)
        ) {
            Row(Modifier.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Delete, null, tint = Color(0xFFE45D69))
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("پاک‌کردن همه کانفیگ‌ها", color = colors.text, fontWeight = FontWeight.SemiBold)
                    Text("این عملیات فقط فهرست محلی را پاک می‌کند.", color = colors.muted, fontSize = 11.sp)
                }
            }
        }
        Text("فقط از سرورها و کانفیگ‌هایی استفاده کن که مجوز دسترسی به آن‌ها را داری.", color = colors.muted, fontSize = 11.sp)
    }
}

@Composable
private fun BrandHeader(colors: VayroColors, subtitle: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(47.dp).background(
                Brush.linearGradient(listOf(colors.accent, colors.primary)),
                RoundedCornerShape(15.dp)
            ),
            contentAlignment = Alignment.Center
        ) {
            Text("V", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("VAYRO", color = colors.text, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 3.sp)
            Text(subtitle, color = colors.muted, fontSize = 11.sp)
        }
        Icon(Icons.Default.Security, null, tint = colors.accent, modifier = Modifier.size(25.dp))
    }
}

@Composable
private fun MetricCard(colors: VayroColors, title: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier) {
    Card(modifier, shape = RoundedCornerShape(17.dp), colors = CardDefaults.cardColors(containerColor = colors.surface)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = colors.accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.height(7.dp))
            Text(value, color = colors.text, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
            Text(title, color = colors.muted, fontSize = 10.sp)
        }
    }
}

@Composable
private fun SectionHeading(title: String, action: String?, colors: VayroColors, onAction: (() -> Unit)?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = colors.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        if (action != null && onAction != null) {
            TextButton(onClick = onAction) {
                Text(action, color = colors.accent, fontSize = 11.sp)
                Icon(Icons.Default.ArrowForward, null, tint = colors.accent, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun EmptyCard(colors: VayroColors, title: String, body: String) {
    Card(colors = CardDefaults.cardColors(containerColor = colors.surface), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(19.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.Dns, null, tint = colors.accent, modifier = Modifier.size(28.dp))
            Spacer(Modifier.height(9.dp))
            Text(title, color = colors.text, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(5.dp))
            Text(body, color = colors.muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun ServerRowCard(
    colors: VayroColors,
    server: ServerConfig,
    selected: Boolean,
    onSelect: () -> Unit,
    onDelete: (() -> Unit)?
) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable { onSelect() },
        shape = RoundedCornerShape(17.dp),
        colors = CardDefaults.cardColors(containerColor = if (selected) colors.surfaceAlt else colors.surface)
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).background(colors.primary.copy(alpha = 0.16f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Wifi, null, tint = colors.accent)
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(server.title, color = colors.text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(3.dp))
                Text(
                    listOf(server.protocol, server.host, server.port.takeIf { it.isNotBlank() }?.let { ":$it" }).filterNotNull().joinToString(" • "),
                    color = colors.muted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            if (selected) {
                Icon(Icons.Default.CheckCircle, null, tint = colors.accent, modifier = Modifier.size(19.dp))
            }
            if (onDelete != null) {
                Spacer(Modifier.width(3.dp))
                Icon(androidx.compose.material.icons.Icons.Default.Delete, contentDescription = "حذف", tint = colors.muted, modifier = Modifier.size(20.dp).clickable { onDelete() })
            }
        }
    }
}

@Composable
private fun QuickAction(colors: VayroColors, title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Card(modifier.clickable { onClick() }, shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = colors.surface)) {
        Row(Modifier.fillMaxWidth().padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = colors.accent)
            Spacer(Modifier.width(8.dp))
            Text(title, color = colors.text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ToolCard(colors: VayroColors, title: String, body: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
        shape = RoundedCornerShape(17.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surface)
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(43.dp).background(colors.primary.copy(alpha = 0.15f), RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = colors.accent)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = colors.text, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(body, color = colors.muted, fontSize = 11.sp)
            }
            Icon(Icons.Default.ArrowForward, null, tint = colors.muted, modifier = Modifier.size(17.dp))
        }
    }
}

@Composable
private fun InfoLine(colors: VayroColors, label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = colors.muted, fontSize = 12.sp)
        Spacer(Modifier.weight(1f))
        Text(value, color = colors.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

private fun themeLabelFor(colors: VayroColors): String =
    when (colors.primary) {
        Color(0xFF20A4FF) -> "Ocean"
        Color(0xFF21B879) -> "Emerald"
        Color(0xFF9B70FF) -> "Nebula"
        Color(0xFF1769D2) -> "Light"
        else -> "Midnight"
    }

private fun parseConfig(raw: String): ServerConfig? {
    if (raw.length < 12 || raw.contains('\n') || raw.contains(' ')) return null
    val scheme = raw.substringBefore("://", "").lowercase()
    if (scheme !in setOf("vless", "vmess", "trojan", "ss", "shadowsocks")) return null
    val uri = runCatching { URI(raw) }.getOrNull()
    val host = uri?.host.orEmpty()
    if (scheme != "vmess" && host.isBlank()) return null
    val port = uri?.port?.takeIf { it > 0 }?.toString().orEmpty()
    val title = runCatching {
        uri?.rawFragment?.takeIf { it.isNotBlank() }?.let { URLDecoder.decode(it, "UTF-8") }
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: host.ifBlank { scheme.uppercase() }
    return ServerConfig(
        id = System.currentTimeMillis() + raw.hashCode().toLong(),
        title = title,
        protocol = if (scheme == "ss" || scheme == "shadowsocks") "Shadowsocks" else scheme.uppercase(),
        host = host,
        port = port,
        raw = raw
    )
}

private fun loadConfigs(context: Context): List<ServerConfig> {
    val saved = context.getSharedPreferences("vayro_data", Context.MODE_PRIVATE).getString("configs", "[]") ?: "[]"
    return runCatching {
        val array = JSONArray(saved)
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            ServerConfig(
                id = item.optLong("id"),
                title = item.optString("title"),
                protocol = item.optString("protocol"),
                host = item.optString("host"),
                port = item.optString("port"),
                raw = item.optString("raw")
            ).takeIf { it.raw.isNotBlank() }
        }
    }.getOrDefault(emptyList())
}

private fun saveConfigs(context: Context, configs: List<ServerConfig>) {
    val array = JSONArray()
    configs.forEach { item ->
        array.put(JSONObject().apply {
            put("id", item.id)
            put("title", item.title)
            put("protocol", item.protocol)
            put("host", item.host)
            put("port", item.port)
            put("raw", item.raw)
        })
    }
    context.getSharedPreferences("vayro_data", Context.MODE_PRIVATE).edit().putString("configs", array.toString()).apply()
}

private fun readClipboard(context: Context): String {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    return clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
}

private fun shareBackup(context: Context, configs: List<ServerConfig>) {
    val text = configs.joinToString("\n") { it.raw }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "VAYRO configuration backup")
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, "اشتراک‌گذاری پشتیبان VAYRO"))
}
