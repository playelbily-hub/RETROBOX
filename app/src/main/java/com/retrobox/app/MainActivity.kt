
package com.retrobox.app

import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.ShortBuffer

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
                importedGames.add(GameFile(uri, getGameName(uri)))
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
                mutableStateOf("Game Boy / Game Boy Color")
            }

            var selectedGame by remember {
                mutableStateOf<String?>(null)
            }

            var isPlaying by remember {
                mutableStateOf(false)
            }

            var gameStatus by remember {
                mutableStateOf("Selecciona un juego")
            }

            var screenImage by remember {
                mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
            }

            val scope = rememberCoroutineScope()

            val currentGame = importedGames.firstOrNull {
                it.uri.toString() == selectedGame
            }

            LaunchedEffect(isPlaying) {
                while (isPlaying) {
                    try {
                        val frame = withContext(Dispatchers.Default) {
                            val pixels = nativeRunFrame()
                            val width = nativeGetVideoWidth()
                            val height = nativeGetVideoHeight()
                            Triple(pixels, width, height)
                        }

                        val pixels = frame.first
                        val width = frame.second
                        val height = frame.third

                        if (
                            pixels.isNotEmpty() &&
                            width > 0 &&
                            height > 0 &&
                            pixels.size == width * height
                        ) {
                            val bitmap = Bitmap.createBitmap(
                                width,
                                height,
                                Bitmap.Config.RGB_565
                            )

                            bitmap.copyPixelsFromBuffer(
                                ShortBuffer.wrap(pixels)
                            )

                            screenImage = bitmap.asImageBitmap()
                        }
                    } catch (_: Exception) {
                        gameStatus = "Error al ejecutar el juego"
                        isPlaying = false
                    }

                    delay(16)
                }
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

                    // NUEVO DISEÑO ARCADE
                    ArcadeHero()

                    // PANTALLA DEL JUEGO
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(190.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = Color.Black
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Box(
                            Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            if (screenImage != null) {
                                Image(
                                    bitmap = screenImage!!,
                                    contentDescription = "Pantalla del juego",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Fit
                                )
                            } else {
                                Text(
                                    "RETROBOX",
                                    color = Mint,
                                    fontSize = 25.sp,
                                    fontWeight = FontWeight.Black
                                )
                            }
                        }
                    }

                    Text(
                        gameStatus,
                        color = Mint,
                        fontSize = 12.sp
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

                            Button(
                                onClick = {
                                    if (!isPlaying) {
                                        picker.launch(arrayOf("*/*"))
                                    }
                                },
                                enabled = !isPlaying
                            ) {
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
                                    .clickable(enabled = !isPlaying) {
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

                            Button(
                                onClick = {
                                    val game = currentGame

                                    if (game != null && !isPlaying) {
                                        scope.launch {
                                            gameStatus = "Cargando juego..."

                                            try {
                                                val rom = withContext(
                                                    Dispatchers.IO
                                                ) {
                                                    contentResolver
                                                        .openInputStream(game.uri)
                                                        ?.use { it.readBytes() }
                                                }

                                                if (rom == null || rom.isEmpty()) {
                                                    gameStatus = "No se pudo leer la ROM"
                                                } else {
                                                    val loaded = withContext(
                                                        Dispatchers.Default
                                                    ) {
                                                        nativeInit(
                                                            filesDir.absolutePath
                                                        ) && nativeLoadGame(rom)
                                                    }

                                                    if (loaded) {
                                                        screenImage = null
                                                        gameStatus = "Juego iniciado"
                                                        isPlaying = true
                                                    } else {
                                                        gameStatus = "No se pudo cargar la ROM"
                                                    }
                                                }
                                            } catch (_: Exception) {
                                                gameStatus = "Error al abrir el archivo"
                                            }
                                        }
                                    }
                                },
                                enabled = currentGame != null && !isPlaying
                            ) {
                                Text("INICIAR JUEGO")
                            }

                            if (isPlaying) {
                                Button(
                                    onClick = {
                                        isPlaying = false
                                        gameStatus = "Juego detenido"

                                        scope.launch {
                                            withContext(Dispatchers.Default) {
                                                nativeUnload()
                                            }
                                            screenImage = null
                                        }
                                    }
                                ) {
                                    Text("DETENER JUEGO")
                                }
                            }

                            Spacer(Modifier.height(8.dp))

                            Text(
                                "ELIGE TU CONSOLA",
                                color = Cream,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        val consoles = listOf(
                            "Game Boy / Game Boy Color",
                            "Super Nintendo · Próximamente",
                            "Mega Drive · Próximamente",
                            "Nintendo DS · Próximamente",
                            "PlayStation 1 · Próximamente",
                            "Arcade · Próximamente",
                            "MAME · Próximamente",
                            "Nintendo 64 · Próximamente"
                        )

                        items(consoles) { console ->
                            Card(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !isPlaying) {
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
                            Pad("▲", 4) { nativeSetButton(4, it) }

                            Row {
                                Pad("◀", 6) { nativeSetButton(6, it) }
                                Pad("●", null) {}
                                Pad("▶", 7) { nativeSetButton(7, it) }
                            }

                            Pad("▼", 5) { nativeSetButton(5, it) }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Pad("Y", 1) { nativeSetButton(1, it) }

                            Column {
                                Pad("X", 9) { nativeSetButton(9, it) }
                                Pad("B", 0) { nativeSetButton(0, it) }
                            }

                            Pad("A", 8) { nativeSetButton(8, it) }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Pad("SELECT", 2) { nativeSetButton(2, it) }
                        Pad("START", 3) { nativeSetButton(3, it) }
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

    override fun onDestroy() {
        nativeUnload()
        super.onDestroy()
    }
}

@Composable
fun Pad(
    label: String,
    buttonId: Int?,
    onPressed: (Boolean) -> Unit
) {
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
            .pointerInput(buttonId) {
                detectTapGestures(
                    onPress = {
                        if (buttonId != null) {
                            onPressed(true)
                            try {
                                tryAwaitRelease()
                            } finally {
                                onPressed(false)
                            }
                        }
                    }
                )
            }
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

// PERSONAJES PIXELADOS ORIGINALES

@Composable
fun PixelSprite(
    pattern: List<String>,
    palette: Map<Char, Color>,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val columns = pattern.first().length
        val rows = pattern.size
        val cell = minOf(
            size.width / columns,
            size.height / rows
        )

        val startX = (size.width - columns * cell) / 2
        val startY = (size.height - rows * cell) / 2

        pattern.forEachIndexed { y, line ->
            line.forEachIndexed { x, pixel ->
                val color = palette[pixel]

                if (color != null) {
                    drawRect(
                        color = color,
                        topLeft = Offset(
                            startX + x * cell,
                            startY + y * cell
                        ),
                        size = Size(cell, cell)
                    )
                }
            }
        }
    }
}

@Composable
fun ArcadeHero() {
    val redHero = listOf(
        "....RRRR....",
        "...RRRRRR...",
        "...SSSSSS...",
        "..SSSSSSSS..",
        "..BBBBBBBB..",
        "...BWWWWB...",
        "...BBBBBB...",
        "....B..B....",
        "...BB..BB...",
        "...BB..BB...",
        "..BBB..BBB..",
        "............"
    )

    val greenAlien = listOf(
        "...GG..GG...",
        "..GGGGGGGG..",
        ".GGGGGGGGGG.",
        ".GGWWGGWWGG.",
        ".GGGGGGGGGG.",
        "..GGGYYGGG..",
        "...GGGGGG...",
        "..GG.GG.GG..",
        ".GGG.GG.GGG.",
        ".GGG....GGG.",
        "..GG....GG..",
        "............"
    )

    val redPalette = mapOf(
        'R' to Color(0xFFE84A4A),
        'S' to Color(0xFFFFC66D),
        'B' to Color(0xFF4169E1),
        'W' to Color.White
    )

    val alienPalette = mapOf(
        'G' to Color(0xFF65E572),
        'W' to Color.White,
        'Y' to Color(0xFFFFD84D)
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFF111827)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            PixelSprite(
                redHero,
                redPalette,
                Modifier.size(76.dp)
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "RETROBOX",
                    color = Mint,
                    fontSize = 25.sp,
                    fontWeight = FontWeight.Black
                )

                Text(
                    "ARCADE CLASSICS",
                    color = Amber,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    "PRESS START",
                    color = Cream,
                    fontSize = 9.sp
                )
            }

            PixelSprite(
                greenAlien,
                alienPalette,
                Modifier.size(76.dp)
            )
        }
    }
}
