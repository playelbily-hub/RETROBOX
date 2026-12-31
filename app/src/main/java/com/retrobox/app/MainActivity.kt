
package com.retrobox.app

import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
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

private val Ink = Color(0xFF080B12)
private val Panel = Color(0xFF151C29)
private val Cream = Color(0xFFF4F7FF)
private val Blue = Color(0xFF168BFF)
private val LightBlue = Color(0xFF55C7FF)
private val Red = Color(0xFFE52D45)
private val Grey = Color(0xFF8995A8)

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

    private fun setGameImmersive(enabled: Boolean) {
        window.decorView.systemUiVisibility =
            if (enabled) {
                (View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION)
            } else {
                View.SYSTEM_UI_FLAG_VISIBLE
            }
    }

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

            // MOTOR DE EMULACIÓN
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
                    primary = Blue
                )
            ) {
                if (isPlaying) {

                    // PANTALLA DE JUEGO A PANTALLA COMPLETA
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black)
                    ) {
                        if (screenImage != null) {
                            Image(
                                bitmap = screenImage!!,
                                contentDescription = "Juego en ejecución",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit
                            )
                        }

                        // BOTÓN PARA VOLVER A LA BIBLIOTECA
                        Surface(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(12.dp)
                                .clickable {
                                    isPlaying = false
                                    setGameImmersive(false)
                                    gameStatus = "Juego detenido"

                                    scope.launch {
                                        withContext(Dispatchers.Default) {
                                            nativeUnload()
                                        }
                                        screenImage = null
                                    }
                                },
                            color = Color.Black.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(20.dp),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                Blue.copy(alpha = 0.8f)
                            )
                        ) {
                            Text(
                                "✕ SALIR",
                                modifier = Modifier.padding(
                                    horizontal = 16.dp,
                                    vertical = 9.dp
                                ),
                                color = Cream,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }

                        // MANDO TRANSPARENTE BMW M
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomCenter)
                                .padding(
                                    start = 12.dp,
                                    end = 12.dp,
                                    bottom = 16.dp
                                ),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {

                            // CRUCETA IZQUIERDA
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Pad("▲", 4, true) {
                                    nativeSetButton(4, it)
                                }

                                Row {
                                    Pad("◀", 6, true) {
                                        nativeSetButton(6, it)
                                    }
                                    Pad("●", null, true) {}
                                    Pad("▶", 7, true) {
                                        nativeSetButton(7, it)
                                    }
                                }

                                Pad("▼", 5, true) {
                                    nativeSetButton(5, it)
                                }
                            }

                            // BOTONES DERECHOS
                            Row(
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Pad("Y", 1, true) {
                                    nativeSetButton(1, it)
                                }

                                Column {
                                    Pad("X", 9, true) {
                                        nativeSetButton(9, it)
                                    }
                                    Pad("B", 0, true) {
                                        nativeSetButton(0, it)
                                    }
                                }

                                Pad("A", 8, true) {
                                    nativeSetButton(8, it)
                                }
                            }
                        }

                        // SELECT Y START
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 5.dp),
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Pad("SELECT", 2, true) {
                                nativeSetButton(2, it)
                            }
                            Pad("START", 3, true) {
                                nativeSetButton(3, it)
                            }
                        }

                        // FIRMA M PERFORMANCE
                        Text(
                            "RETROBOX  |  M PERFORMANCE",
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(14.dp),
                            color = LightBlue.copy(alpha = 0.75f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black
                        )
                    }

                } else {

                    // MENÚ PRINCIPAL
                    Column(
                        Modifier
                            .fillMaxSize()
                            .background(Ink)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {

                        ArcadeHero()

                        // PANEL DE BIBLIOTECA
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = Panel
                            ),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(
                                Modifier.padding(12.dp)
                            ) {
                                Text(
                                    "MI BIBLIOTECA",
                                    color = LightBlue,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 17.sp
                                )

                                Text(
                                    "${importedGames.size} juegos importados",
                                    color = Cream,
                                    fontSize = 19.sp
                                )

                                Button(
                                    onClick = {
                                        picker.launch(arrayOf("*/*"))
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Blue
                                    )
                                ) {
                                    Text(
                                        "IMPORTAR JUEGOS",
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        Text(
                            "MIS JUEGOS",
                            color = Red,
                            fontWeight = FontWeight.Black
                        )

                        LazyColumn(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            if (importedGames.isEmpty()) {
                                item {
                                    Text(
                                        "Todavía no has importado juegos.",
                                        color = Grey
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
                                                Color(0xFF123C70)
                                            else Panel
                                    ),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Column(
                                        Modifier.padding(12.dp)
                                    ) {
                                        Text(
                                            game.name,
                                            color = Cream,
                                            fontWeight = FontWeight.Bold
                                        )

                                        Text(
                                            if (selectedGame == game.uri.toString())
                                                "✓ Juego seleccionado"
                                            else
                                                "Toca para seleccionar",
                                            color = LightBlue,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }

                            item {
                                Button(
                                    onClick = {
                                        val game = currentGame

                                        if (game != null) {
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
                                                            setGameImmersive(true)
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
                                    enabled = currentGame != null,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Red
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        "▶  INICIAR JUEGO",
                                        fontWeight = FontWeight.Black
                                    )
                                }
                            }

                            item {
                                Text(
                                    "ELIGE TU CONSOLA",
                                    color = LightBlue,
                                    fontWeight = FontWeight.Black,
                                    modifier = Modifier.padding(vertical = 8.dp)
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
                                        .clickable {
                                            selected = console
                                        },
                                    colors = CardDefaults.cardColors(
                                        containerColor =
                                            if (selected == console)
                                                Color(0xFF123C70)
                                            else Panel
                                    )
                                ) {
                                    Text(
                                        console,
                                        Modifier.padding(13.dp),
                                        color = Cream,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        Text(
                            gameStatus,
                            color = LightBlue,
                            fontSize = 11.sp
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(4.dp)
                                    .background(Blue)
                            )
                            Spacer(Modifier.width(4.dp))
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(4.dp)
                                    .background(Color.White)
                            )
                            Spacer(Modifier.width(4.dp))
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(4.dp)
                                    .background(Red)
                            )
                        }

                        Text(
                            "RETROBOX · BMW M PERFORMANCE · V0.2",
                            color = Grey,
                            fontSize = 10.sp,
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        )
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        setGameImmersive(false)
        nativeUnload()
        super.onDestroy()
    }
}

// MANDO VIRTUAL TRANSPARENTE

@Composable
fun Pad(
    label: String,
    buttonId: Int?,
    transparent: Boolean = false,
    onPressed: (Boolean) -> Unit
) {
    val buttonColor = when (label) {
        "A" -> Color(0xFF168BFF)
        "B" -> Color(0xFFE52D45)
        "X" -> Color(0xFF55C7FF)
        "Y" -> Color.White
        else -> Color(0xFF9FB8D8)
    }

    Surface(
        color = if (transparent) {
            buttonColor.copy(alpha = 0.22f)
        } else if (label in listOf("A", "B", "X", "Y")) {
            buttonColor
        } else {
            Color(0xFF343B4B)
        },
        shape = RoundedCornerShape(13.dp),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            buttonColor.copy(alpha = if (transparent) 0.65f else 1f)
        ),
        modifier = Modifier
            .padding(3.dp)
            .size(
                width = if (label.length > 1) 68.dp else 46.dp,
                height = if (label.length > 1) 38.dp else 46.dp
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
                color = if (transparent) Color.White else Ink,
                fontWeight = FontWeight.Black,
                fontSize = if (label.length > 1) 10.sp else 17.sp
            )
        }
    }
}

// PERSONAJES PIXELADOS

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
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFF101722)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            PixelSprite(
                redHero,
                redPalette,
                Modifier.size(65.dp)
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "RETROBOX",
                    color = Cream,
                    fontSize = 27.sp,
                    fontWeight = FontWeight.Black
                )

                Text(
                    "M PERFORMANCE",
                    color = LightBlue,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black
                )

                Text(
                    "ARCADE CLASSICS",
                    color = Red,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            PixelSprite(
                greenAlien,
                alienPalette,
                Modifier.size(65.dp)
            )
        }
    }
}
