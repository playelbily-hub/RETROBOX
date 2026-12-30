package com.retrobox.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Ink = Color(0xFF171A24)
private val Panel = Color(0xFF252A38)
private val Cream = Color(0xFFF4EBD0)
private val Mint = Color(0xFF9FE3B2)
private val Amber = Color(0xFFFFC66D)

data class ConsoleSystem(val name: String, val extensions: String, val note: String)

class MainActivity : ComponentActivity() {
    private val systems = listOf(
        ConsoleSystem("Game Boy / GBA", "gb, gbc, gba", "Nintendo portátil"),
        ConsoleSystem("Super Nintendo", "sfc, smc", "16 bits"),
        ConsoleSystem("Mega Drive", "md, gen, bin", "Sega 16 bits"),
        ConsoleSystem("Nintendo DS", "nds", "Doble pantalla táctil"),
        ConsoleSystem("PlayStation 1", "cue, bin, chd, pbp", "Primera PlayStation"),
        ConsoleSystem("Arcade", "zip", "Arcade clásico · requiere core compatible"),
        ConsoleSystem("MAME", "zip", "Arcade · requiere core y ROM compatible"),
        ConsoleSystem("Nintendo 64", "n64, z64, v64", "64 bits")
    )

    private val pickFiles = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            onFilesPicked?.invoke(uris)
        }
    }

    private var onFilesPicked: ((List<Uri>) -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var imported by remember { mutableStateOf(listOf<Uri>()) }
            var selected by remember { mutableStateOf("Game Boy / GBA") }
            var info by remember { mutableStateOf("Tu biblioteca aparecerá aquí cuando importes tus archivos.") }

            onFilesPicked = { uris ->
                imported = (imported + uris).distinct()
                info = "Se han añadido ${uris.size} archivo(s) a la biblioteca local."
            }

            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Ink, surface = Panel, primary = Mint,
                    onBackground = Cream, onSurface = Cream
                )
            ) {
                Surface(Modifier.fillMaxSize(), color = Ink) {
                    Column(
                        Modifier.fillMaxSize().padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("RETROBOX", color = Mint, fontSize = 29.sp, fontWeight = FontWeight.Black)
                                Text("TU ARCADE DE BOLSILLO", color = Cream.copy(alpha = .7f), fontSize = 11.sp, letterSpacing = 2.sp)
                            }
                            Text("v0.1", color = Amber, fontWeight = FontWeight.Bold)
                        }

                        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(20.dp)) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("BIBLIOTECA", color = Amber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text("${imported.size} archivo(s) importado(s)", color = Cream, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                                Text(info, color = Cream.copy(alpha = .72f), fontSize = 12.sp)
                                Button(
                                    onClick = { pickFiles.launch(arrayOf("*/*")) },
                                    colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Ink),
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("＋  IMPORTAR JUEGOS", fontWeight = FontWeight.Bold) }
                            }
                        }

                        Text("ELIGE TU CONSOLA", color = Cream, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(systems) { system ->
                                val active = selected == system.name
                                Card(
                                    modifier = Modifier.fillMaxWidth().clickable { selected = system.name },
                                    colors = CardDefaults.cardColors(containerColor = if (active) Color(0xFF34483F) else Panel),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(system.name, color = Cream, fontWeight = FontWeight.Bold)
                                            Text(system.note, color = Cream.copy(alpha = .62f), fontSize = 11.sp)
                                        }
                                        Text(if (active) "●" else "○", color = if (active) Mint else Cream.copy(alpha = .4f), fontSize = 20.sp)
                                    }
                                }
                            }
                        }

                        // Mando virtual: diseño visual inicial. La entrada se conectará al motor
                        // de emulación cuando se integre el primer núcleo compatible.
                        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("MANDO VIRTUAL", color = Amber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.weight(1f))
                                    Text("VISTA PREVIA", color = Cream.copy(alpha = .45f), fontSize = 9.sp)
                                }
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        PadKey("▲")
                                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                            PadKey("◀")
                                            PadKey("●", muted = true)
                                            PadKey("▶")
                                        }
                                        PadKey("▼")
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        PadKey("Y", accent = true)
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            PadKey("X", accent = true)
                                            PadKey("B", accent = true)
                                        }
                                        PadKey("A", accent = true)
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                                    PadKey("SELECT", wide = true)
                                    Spacer(Modifier.width(10.dp))
                                    PadKey("START", wide = true)
                                }
                            }
                        }
                        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF30303A)), shape = RoundedCornerShape(12.dp)) {
                            Text(
                                "PROTOTIPO · El mando ya tiene diseño en pantalla. Sus botones se conectarán a los juegos al integrar los motores de emulación.",
                                Modifier.padding(12.dp), color = Cream.copy(alpha = .8f), fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun PadKey(label: String, accent: Boolean = false, wide: Boolean = false, muted: Boolean = false) {
    val bg = when {
        accent -> Color(0xFF9FE3B2)
        muted -> Color(0xFF424958)
        else -> Color(0xFF343B4B)
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(if (wide) 18.dp else 12.dp),
        modifier = Modifier.size(width = if (wide) 76.dp else 38.dp, height = if (wide) 28.dp else 34.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                label,
                color = if (accent) Ink else Cream,
                fontSize = if (wide) 9.sp else 13.sp,
                fontWeight = FontWeight.Black
            )
        }
    }
}
