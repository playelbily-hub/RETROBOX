package com.retrobox.app

import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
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

data class GameFile(
    val uri: Uri,
    val name: String
)

class MainActivity : ComponentActivity() {

    companion object {
        init {
            System.loadLibrary("retrobox_engine")
        }
    }

    private external fun nativeInit(directory: String): Boolean
    private external fun nativeLoadGame(rom: ByteArray): Boolean
    private external fun nativeRunFrame(): ShortArray
    private external fun nativeGetVideoWidth(): Int
    private external fun nativeGetVideoHeight(): Int
    private external fun nativeSetButton(button: Int, pressed: Boolean)
    private external fun nativeUnload()

    private val importedGames = mutableStateListOf<GameFile>()

    private val picker = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        uris.forEach { uri ->
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
            }

            if (importedGames.none { it.uri == uri }) {
                importedGames.add(
                    GameFile(uri, getGameName(uri))
                )
            }
        }

        saveGames()
    }

    private fun getGameName(uri: Uri): String {
        var name = uri.lastPathSegment ?: "Juego sin nombre"

        try {
            contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(
                        OpenableColumns.DISPLAY_NAME
                    )
                    if (index >= 0) {
                        name = cursor.getString(index) ?: name
                    }
                }
            }
        } catch (_: Exception) {
        }

        return name
    }

    private fun saveGames() {
        val games = importedGames.map {
            it.uri.toString()
        }.toSet()

        getSharedPreferences(
            "retrobox_library",
            MODE_PRIVATE
        ).edit()
            .putStringSet("games", games)
            .apply()
    }

    private fun loadGames() {
        val games = getSharedPreferences(
            "retrobox_library",
            MODE_PRIVATE
        ).getStringSet("games", emptySet()) ?: emptySet()

        games.forEach { savedUri ->
            try {
                val uri = Uri.parse(savedUri)

                contentResolver.openFileDescriptor(uri, "r")?.close()

                importedGames.add(
                    GameFile(uri, getGameName(uri))
                )
            } catch (_: Exception) {
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        loadGames()

        setContent {
            var selected by remember {
                mutableStateOf("Game Boy / GBA")
            }

            var selectedGame by remember {
                mutableStateOf<String?>(null)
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
                                "${importedGames.size} juegos importados",
                                color = Cream,
                                fontSize = 20.sp
                            )

                            Button(onClick = {
                                picker.launch(arrayOf("*/*"))
                            }) {
                                Text("IMPORTAR JUEGOS")
                            }
                        }
                    }

                    Text(
                        "MIS JUEGOS",
                        color = Amber,
                        fontWeight = FontWeight.Bold
                    )

                    LazyColumn(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        if (importedGames.isEmpty()) {
                            item {
                                Text(
                                    "Todavía no has importado juegos.",
                                    color = Cream
                                )
                            }
                        }

                        items(
                            importedGames,
                            key = { it.uri.toString() }
                        ) { game ->
                            Card(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedGame = game.uri.toString()
                                    },
                                colors = CardDefaults.cardColors(
                                    containerColor =
                                        if (selectedGame == game.uri.toString())
                                            Color(0xFF34483F)
                                        else Panel
                                )
                            ) {
                                Column(Modifier.padding(12.dp)) {
                                    Text(
                                        game.name,
                                        color = Cream,
                                        fontWeight = FontWeight.Bold
                                    )

                                    Text(
                                        if (selectedGame == game.uri.toString())
                                            "Juego seleccionado"
                                        else
                                            "Toca para seleccionar",
                                        color = Mint,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }

                        item {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "ELIGE TU CONSOLA",
                                color = Cream,
                                fontWeight = FontWeight.Bold
                            )
                        }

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
