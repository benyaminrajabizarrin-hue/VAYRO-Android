package com.vayro.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.net.URI

private val Navy = Color(0xFF070B16)
private val Panel = Color(0xFF111A2B)
private val Blue = Color(0xFF1677FF)
private val Cyan = Color(0xFF13D7E8)
private val Muted = Color(0xFF91A0B8)

data class ServerConfig(val id: Long, val title: String, val protocol: String, val raw: String)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { VayroApp() }
    }
}

@Composable
private fun VayroApp() {
    var configs by remember { mutableStateOf(listOf<ServerConfig>()) }
    var showAdd by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var selectedId by remember { mutableStateOf<Long?>(null) }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Blue,
            secondary = Cyan,
            background = Navy,
            surface = Panel,
            onBackground = Color.White,
            onSurface = Color.White
        )
    ) {
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color(0xFF0B1730), Navy, Color(0xFF05070D)))
            )
        ) {
            Column(
                Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(42.dp).background(
                            Brush.linearGradient(listOf(Cyan, Blue)), RoundedCornerShape(13.dp)
                        ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("V", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Black)
                    }
                    Spacer(Modifier.width(11.dp))
                    Column {
                        Text("VAYRO", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 3.sp)
                        Text("SECURE CONNECTION", fontSize = 9.sp, color = Muted, letterSpacing = 2.sp)
                    }
                    Spacer(Modifier.weight(1f))
                    Icon(Icons.Default.Security, null, tint = Cyan, modifier = Modifier.size(25.dp))
                }

                Spacer(Modifier.height(34.dp))
                Text("وضعیت اتصال", color = Muted, fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = Panel.copy(alpha = .92f)),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.size(142.dp).background(
                                Brush.radialGradient(listOf(Color(0xFF123D77), Color(0xFF10213C), Panel)),
                                CircleShape
                            ),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                Modifier.size(104.dp).background(
                                    Brush.linearGradient(listOf(Blue, Cyan)), CircleShape
                                ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Wifi, null, tint = Color.White, modifier = Modifier.size(46.dp))
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        Text("هنوز متصل نیستید", fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (configs.isEmpty()) "ابتدا یک کانفیگ اضافه کنید" else "هسته اتصال هنوز در این نسخه فعال نشده",
                            color = Muted, fontSize = 12.sp
                        )
                        Spacer(Modifier.height(18.dp))
                        Button(
                            onClick = { showAdd = true },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Blue),
                            modifier = Modifier.fillMaxWidth().height(52.dp)
                        ) {
                            Icon(Icons.Default.Add, null)
                            Spacer(Modifier.width(8.dp))
                            Text("افزودن کانفیگ", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(Modifier.height(26.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("سرورهای من", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    Text("${configs.size} کانفیگ", color = Muted, fontSize = 12.sp)
                }
                Spacer(Modifier.height(12.dp))

                if (configs.isEmpty()) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Panel.copy(alpha = .65f)),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("هنوز سروری اضافه نشده", color = Muted)
                            Spacer(Modifier.height(5.dp))
                            Text("لینک VLESS، VMess، Trojan یا Shadowsocks را وارد کنید.", color = Muted, fontSize = 11.sp)
                        }
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(configs, key = { it.id }) { item ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Panel),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth().clickable { selectedId = item.id }
                            ) {
                                Row(Modifier.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(38.dp).background(Color(0xFF17345B), CircleShape), contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.Wifi, null, tint = Cyan)
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(item.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(item.protocol, color = Muted, fontSize = 11.sp)
                                    }
                                    IconButton(onClick = { configs = configs.filterNot { it.id == item.id } }) {
                                        Icon(Icons.Default.Delete, null, tint = Muted)
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                Text("VAYRO  •  نسخه آزمایشی 0.1.0", color = Muted, fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
            }
        }

        if (showAdd) {
            AlertDialog(
                onDismissRequest = { showAdd = false; error = null },
                title = { Text("افزودن کانفیگ") },
                text = {
                    Column {
                        OutlinedTextField(
                            value = input,
                            onValueChange = { input = it; error = null },
                            label = { Text("لینک کانفیگ") },
                            placeholder = { Text("vless://...") },
                            minLines = 2,
                            maxLines = 4
                        )
                        error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val parsed = parseConfig(input.trim())
                        if (parsed == null) {
                            error = "لینک معتبر نیست یا پروتکل پشتیبانی نمی‌شود."
                        } else {
                            configs = configs + parsed
                            selectedId = parsed.id
                            input = ""
                            error = null
                            showAdd = false
                        }
                    }) { Text("ذخیره") }
                },
                dismissButton = { TextButton(onClick = { showAdd = false; error = null }) { Text("انصراف") } }
            )
        }
    }
}

private fun parseConfig(raw: String): ServerConfig? {
    val scheme = raw.substringBefore("://", "").lowercase()
    val supported = setOf("vless", "vmess", "trojan", "ss", "shadowsocks")
    if (scheme !in supported || raw.length < 12) return null
    val title = runCatching {
        URI(raw).rawFragment?.takeIf { it.isNotBlank() }?.let { java.net.URLDecoder.decode(it, "UTF-8") }
    }.getOrNull() ?: when (scheme) {
        "ss", "shadowsocks" -> "Shadowsocks"
        else -> scheme.uppercase()
    }
    return ServerConfig(System.currentTimeMillis(), title, scheme.uppercase(), raw)
}
