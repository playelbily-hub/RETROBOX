package com.retrobox.app

import android.content.Intent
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

class MainActivity : ComponentActivity() {

    private fun openTestGame() {
        val intent = Intent().apply {
            setClassName(
                "com.retroarch",
                "com.retroarch.browser.retroactivity.RetroActivityFuture"
            )

            putExtra(
                "ROM",
                "/storage/emulated/0/ROMs/SuperMarioBrosMini.gb"
            )

            putExtra(
                "LIBRETRO",
                "/data/user/0/com.retroarch/cores/gambatte_libretro_android.so"
            )
        }

        try {
            startActivity(intent)
        } catch (e: android.content.ActivityNotFoundException) {
            android.widget.Toast.makeText(
                this,
                "No se ha encontrado RetroArch",
                android.widget.Toast.LENGTH_LONG
            ).show()
        }
    }

    private val picker = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach {
                contentResolver.takePersistableUriPermission(
                    it,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            var selected by remember {
                mutableStateOf("Game Boy / GBA")
            }

            var count by remember {
                mutableIntStateOf(0)
            }

            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Ink,
                    surface = Panel,
                    primary = Mint
                )
            ) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(Ink)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "RETROBOX",
                        color = Mint,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Black
                    )

                    Text(
                        "TU ARCADE DE BOLSILLO",
                        color = Cream,
                        fontSize = 11.sp
                    )

                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = Panel
                        )
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text(
                                "MI BIBLIOTECA",
                                color = Amber,
                                fontWeight = FontWeight.Bold
                            )

                            Text(
                                "$count archivos importados",
                                color = Cream,
                                fontSize = 20.sp
                            )

                            Button(onClick = {
                                picker.launch(arrayOf("*/*"))
                            }) {
                                Text("IMPORTAR JUEGOS")
                            }

                            Button(onClick = {
                                openTestGame()
                            }) {
                                Text("PROBAR JUEGO")
                            }
                        }
                    }

                    Text(
                        "ELIGE TU CONSOLA",
                        color = Cream,
                        fontWeight = FontWeight.Bold
                    )

                    val consoles = listOf(
                        "Game Boy / GBA",
                        "Super Nintendo",
                        "Mega Drive",
                        "Nintendo DS",
                        "PlayStation 1",
                        "Arcade",
                        "MAME",
                        "Nintendo 64"
                    )

                    LazyColumn(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        items(consoles) { console ->
                            Card(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selected = console
                                    },
                                colors = CardDefaults.cardColors(
                                    containerColor =
                                        if (selected == console)
                                            Color(0xFF34483F)
                                        else Panel
                                )
                            ) {
                                Text(
                                    console,
                                    Modifier.padding(16.dp),
                                    color = Cream,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Text(
                        "MANDO VIRTUAL",
                        color = Amber,
                        fontWeight = FontWeight.Bold
                    )

                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Pad("▲")
                            Row {
                                Pad("◀")
                                Pad("●")
                                Pad("▶")
                            }
                            Pad("▼")
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Pad("Y")
                            Column {
                                Pad("X")
                                Pad("B")
                            }
                            Pad("A")
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Pad("SELECT")
                        Pad("START")
                    }

                    Text(
                        "RETROBOX · VERSIÓN 0.1",
                        color = Cream,
                        fontSize = 10.sp
                    )
                }
            }
        }
    }
}

@Composable
fun Pad(label: String) {
    Surface(
        color = if (label in listOf("A", "B", "X", "Y"))
            Mint else Color(0xFF343B4B),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .padding(3.dp)
            .size(
                width = if (label.length > 1) 76.dp else 42.dp,
                height = 38.dp
            )
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                label,
                color = Ink,
                fontWeight = FontWeight.Black
            )
        }
    }
}
