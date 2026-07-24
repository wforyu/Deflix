package com.deflix.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.deflix.app.data.local.PreferencesManager
import com.deflix.app.ui.theme.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(navController: NavController) {
    val context = LocalContext.current
    val prefs = remember { PreferencesManager(context) }
    val scope = rememberCoroutineScope()

    var domain by remember { mutableStateOf("") }
    var domainInput by remember { mutableStateOf("") }
    var autoNext by remember { mutableStateOf(true) }
    var showResetDialog by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var isValid by remember { mutableStateOf(true) }
    var statusMessage by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        domain = prefs.domain.first()
        domainInput = domain
        autoNext = prefs.getAutoNext()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Pengaturan", color = OnSurface, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.Default.ArrowBack, "Back", tint = OnSurface)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBackground)
            )
        },
        containerColor = DarkBackground
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Domain Provider Section
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = DarkSurface2),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Language,
                            contentDescription = null,
                            tint = Red500,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Domain Provider",
                            color = OnSurface,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Konfigurasi domain website provider",
                        color = OnSurfaceVariant,
                        fontSize = 12.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = domainInput,
                        onValueChange = { domainInput = it },
                        label = { Text("Domain", color = OnSurfaceVariant) },
                        placeholder = { Text("contoh: drakor9.kita.baby", color = OnSurfaceVariant) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Red500,
                            unfocusedBorderColor = DarkSurface3,
                            cursorColor = Red500,
                            focusedTextColor = OnSurface,
                            unfocusedTextColor = OnSurface
                        ),
                        modifier = Modifier.fillMaxWidth(),
                        isError = !isValid
                    )

                    if (statusMessage.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = statusMessage,
                            color = if (isValid) Color(0xFF28a745) else Color(0xFFDC3545),
                            fontSize = 12.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                scope.launch {
                                    val trimmed = domainInput.trim()
                                    if (trimmed.isBlank()) {
                                        isValid = false
                                        statusMessage = "Domain tidak boleh kosong"
                                        return@launch
                                    }
                                    val testUrl = "https://$trimmed"
                                    try {
                                        java.net.URL(testUrl).toURI()
                                        // Simple validation passed
                                        prefs.setDomain(trimmed)
                                        domain = trimmed
                                        isValid = true
                                        statusMessage = "Domain berhasil disimpan: $trimmed"
                                    } catch (e: Exception) {
                                        isValid = false
                                        statusMessage = "Format domain tidak valid"
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Red500),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Simpan")
                        }

                        OutlinedButton(
                            onClick = { showResetDialog = true },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Red500)
                        ) {
                            Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Reset Default")
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Domain saat ini: $domain",
                        color = OnSurfaceVariant,
                        fontSize = 11.sp
                    )
                }
            }

            // Playback Section
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = DarkSurface2),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = Red500,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Pemutaran",
                            color = OnSurface,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Auto Next Episode",
                                color = OnSurface,
                                fontSize = 14.sp
                            )
                            Text(
                                text = "Otomatis play episode berikutnya",
                                color = OnSurfaceVariant,
                                fontSize = 11.sp
                            )
                        }
                        Switch(
                            checked = autoNext,
                            onCheckedChange = {
                                autoNext = it
                                scope.launch { prefs.setAutoNext(it) }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = White,
                                checkedTrackColor = Red500,
                                uncheckedThumbColor = OnSurfaceVariant,
                                uncheckedTrackColor = DarkSurface3
                            )
                        )
                    }
                }
            }

            // History Section
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = DarkSurface2),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.History,
                            contentDescription = null,
                            tint = Red500,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Riwayat",
                            color = OnSurface,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedButton(
                        onClick = { showClearHistoryDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFE2A428))
                    ) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Hapus Semua Riwayat")
                    }
                }
            }

            // About Section
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = DarkSurface2),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Info,
                            contentDescription = null,
                            tint = Red500,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Tentang",
                            color = OnSurface,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "DeFlix v1.0",
                        color = OnSurfaceVariant,
                        fontSize = 13.sp
                    )
                    Text(
                        text = "Streaming drama korea & movie favoritmu",
                        color = OnSurfaceVariant,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }

    // Reset Dialog
    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("Reset Domain", color = OnSurface) },
            text = { Text("Reset domain ke default: ${PreferencesManager.DEFAULT_DOMAIN}?", color = OnSurfaceVariant) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        prefs.resetDomain()
                        domain = PreferencesManager.DEFAULT_DOMAIN
                        domainInput = PreferencesManager.DEFAULT_DOMAIN
                        isValid = true
                        statusMessage = "Domain direset ke default"
                    }
                    showResetDialog = false
                }) {
                    Text("Reset", color = Red500)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text("Batal", color = OnSurfaceVariant)
                }
            },
            containerColor = DarkSurface2,
            titleContentColor = OnSurface,
            textContentColor = OnSurfaceVariant
        )
    }

    // Clear History Dialog
    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            title = { Text("Hapus Riwayat", color = OnSurface) },
            text = { Text("Hapus semua riwayat pencarian dan lanjutkan menonton?", color = OnSurfaceVariant) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        prefs.clearSearchHistory()
                        prefs.clearWatchHistory()
                    }
                    showClearHistoryDialog = false
                }) {
                    Text("Hapus", color = Color(0xFFE2A428))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) {
                    Text("Batal", color = OnSurfaceVariant)
                }
            },
            containerColor = DarkSurface2,
            titleContentColor = OnSurface,
            textContentColor = OnSurfaceVariant
        )
    }
}
