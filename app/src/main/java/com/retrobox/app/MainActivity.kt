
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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.ShortBuffer
import kotlin.math.sqrt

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
    private external fun nativeLoadGame(fileName: String, rom: ByteArray): Boolean
    private external fun nativeRunFrame(): ShortArray
    private external fun nativeGetVideoWidth(): Int
    private external fun nativeGetVideoHeight(): Int
    private external fun nativeSetButton(button: Int, pressed: Boolean)
    private external fun nativeUnload()

    private val importedGames = mutableStateListOf<GameFile>()

    private fun setGameImmersive(enabled: Boolean) {
        window.decorView.systemUiVisibility =
            if (enabled) {
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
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
        val games = importedGames.map { it.uri.toString() }.toSet()

        getSharedPreferences("retrobox_library", MODE_PRIVATE)
            .edit()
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
                importedGames.add(GameFile(uri, getGameName(uri)))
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

            var frameVersion by remember {
                mutableStateOf(0)
            }

            val scope = rememberCoroutineScope()

            val currentGame = importedGames.firstOrNull {
                it.uri.toString() == selectedGame
            }

            // MOTOR DE IMAGEN OPTIMIZADO
            // Reutiliza el Bitmap para reducir asignaciones de memoria.

            LaunchedEffect(isPlaying) {
                val frameInterval = 16_666_667L
                var lastFrameTime = 0L

                var frameBitmap: Bitmap? = null
                var frameImage: androidx.compose.ui.graphics.ImageBitmap? = null

                while (isPlaying) {
                    try {
                        val frameTime = withFrameNanos { it }

                        if (lastFrameTime == 0L) {
                            lastFrameTime = frameTime - frameInterval
                        }

                        val elapsed = frameTime - lastFrameTime

                        if (elapsed >= frameInterval) {
                            lastFrameTime = frameTime -
                                (elapsed % frameInterval)

                            val image = withContext(Dispatchers.Default) {
                                val pixels = nativeRunFrame()
                                val width = nativeGetVideoWidth()
                                val height = nativeGetVideoHeight()

                                if (
                                    pixels.isEmpty() ||
                                    width <= 0 ||
                                    height <= 0 ||
                                    pixels.size != width * height
                                ) {
                                    null
                                } else {
                                    var bitmap = frameBitmap

                                    if (
                                        bitmap == null ||
                                        bitmap.width != width ||
                                        bitmap.height != height
                                    ) {
                                        bitmap = Bitmap.createBitmap(
                                            width,
                                            height,
                                            Bitmap.Config.RGB_565
                                        )

                                        frameBitmap = bitmap
                                        frameImage = bitmap.asImageBitmap()
                                    }

                                    bitmap!!.copyPixelsFromBuffer(
                                        ShortBuffer.wrap(pixels)
                                    )

                                    frameImage
                                }
                            }

                            if (image != null) {
                                if (screenImage !== image) {
                                    screenImage = image
                                }

                                frameVersion++
                            }
                        }
                    } catch (_: Exception) {
                        gameStatus = "Error al ejecutar el juego"
                        isPlaying = false
                    }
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
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black)
                    ) {
                        if (screenImage != null) {
                            Image(
                                bitmap = screenImage!!,
                                contentDescription = "Juego en ejecución",
                                modifier = Modifier
                                    .fillMaxSize()
                                    .drawWithContent {
                                        frameVersion
                                        drawContent()
                                    },
                                contentScale = ContentScale.Fit
                            )
                        }

                        Text(
                            "RETROBILY  |  M PERFORMANCE",
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(14.dp),
                            color = LightBlue.copy(alpha = 0.75f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black
                        )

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
                            color = Color.Black.copy(alpha = 0.55f),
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

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomCenter)
                                .padding(
                                    start = 16.dp,
                                    end = 16.dp,
                                    bottom = 16.dp
                                ),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Joystick(
                                onDirection = { button, pressed ->
                                    nativeSetButton(button, pressed)
                                }
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                GameButton("Y", 1) {
                                    nativeSetButton(1, it)
                                }

                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    GameButton("X", 9) {
                                        nativeSetButton(9, it)
                                    }
                                    GameButton("B", 0) {
                                        nativeSetButton(0, it)
                                    }
                                }

                                GameButton("A", 8) {
                                    nativeSetButton(8, it)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 5.dp),
                            horizontalArrangement = Arrangement.Center
                        ) {
                            GameButton("SELECT", 2) {
                                nativeSetButton(2, it)
                            }
                            GameButton("START", 3) {
                                nativeSetButton(3, it)
                            }
                        }
                    }
                } else {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Ink)
                    ) {
                        RacingBackdrop()

                        Column(
                            Modifier
                                .fillMaxSize()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ArcadeHero()

                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(
                                    containerColor = Panel.copy(alpha = 0.94f)
                                ),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Column(Modifier.padding(12.dp)) {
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
                                                else Panel.copy(alpha = 0.94f)
                                        ),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Column(Modifier.padding(12.dp)) {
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
                                                            gameStatus =
                                                                "No se pudo leer la ROM"
                                                        } else {
                                                            val loaded = withContext(
                                                                Dispatchers.Default
                                                            ) {
                                                                nativeInit(
                                                                    filesDir.absolutePath
                                                                ) && nativeLoadGame(game.name, rom)
                                                            }

                                                            if (loaded) {
                                                                screenImage = null
                                                                gameStatus = "Juego iniciado"
                                                                setGameImmersive(true)
                                                                isPlaying = true
                                                            } else {
                                                                val extension = game.name.substringAfterLast('.', "").lowercase()
                                                                gameStatus = when (extension) {
                                                                    "zip" -> "Los ZIP de MAME todavía no están integrados."
                                                                    "gba" -> "No se pudo iniciar GBA. Comprueba que la ROM sea válida."
                                                                    "nds" -> "Nintendo DS todavía no está integrado."
                                                                    "iso", "bin", "cue" -> "PlayStation 1 todavía no está integrado."
                                                                    "z64", "n64", "v64" -> "Nintendo 64 todavía no está integrado."
                                                                    else -> "Formato no compatible. Admitidos: Game Boy (.gb/.gbc), GBA (.gba) y NES (.nes)."
                                                                }
                                                            }
                                                        }
                                                    } catch (_: Exception) {
                                                        gameStatus =
                                                            "Error al abrir el archivo"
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
                                                else Panel.copy(alpha = 0.94f)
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

                            PerformanceStripes()

                            Text(
                                "RETROBILY · BMW M PERFORMANCE · V0.3",
                                color = Grey,
                                fontSize = 10.sp,
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            )
                        }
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

// FONDO DE CARBONO Y SILUETA DEPORTIVA

@Composable
fun RacingBackdrop() {
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Ink)

        val step = 18.dp.toPx()

        var x = -size.height
        while (x < size.width) {
            drawLine(
                color = Color.White.copy(alpha = 0.035f),
                start = Offset(x, 0f),
                end = Offset(x + size.height, size.height),
                strokeWidth = 2.dp.toPx()
            )
            x += step
        }

        val carY = size.height * 0.22f
        val carWidth = size.width * 0.78f
        val carX = size.width * 0.11f

        drawRoundRect(
            color = Color(0xFF202C3D).copy(alpha = 0.55f),
            topLeft = Offset(carX, carY + 45.dp.toPx()),
            size = Size(carWidth, 65.dp.toPx()),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(35.dp.toPx())
        )

        drawRoundRect(
            color = Color(0xFF263B55).copy(alpha = 0.55f),
            topLeft = Offset(
                carX + carWidth * 0.22f,
                carY + 5.dp.toPx()
            ),
            size = Size(carWidth * 0.48f, 65.dp.toPx()),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(35.dp.toPx())
        )

        drawRoundRect(
            color = Ink,
            topLeft = Offset(
                carX + carWidth * 0.30f,
                carY + 17.dp.toPx()
            ),
            size = Size(carWidth * 0.32f, 35.dp.toPx()),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(12.dp.toPx())
        )

        drawCircle(
            color = Color(0xFF05070B),
            radius = 25.dp.toPx(),
            center = Offset(carX + carWidth * 0.25f, carY + 108.dp.toPx())
        )

        drawCircle(
            color = Blue.copy(alpha = 0.65f),
            radius = 12.dp.toPx(),
            center = Offset(carX + carWidth * 0.25f, carY + 108.dp.toPx()),
            style = Stroke(width = 3.dp.toPx())
        )

        drawCircle(
            color = Color(0xFF05070B),
            radius = 25.dp.toPx(),
            center = Offset(carX + carWidth * 0.78f, carY + 108.dp.toPx())
        )

        drawCircle(
            color = Red.copy(alpha = 0.65f),
            radius = 12.dp.toPx(),
            center = Offset(carX + carWidth * 0.78f, carY + 108.dp.toPx()),
            style = Stroke(width = 3.dp.toPx())
        )
    }
}

// JOYSTICK CIRCULAR CON MOVIMIENTO EN 8 DIRECCIONES

@Composable
fun Joystick(
    onDirection: (Int, Boolean) -> Unit
) {
    var knob by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = Modifier
            .size(142.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val center = Offset(
                        size.width / 2f,
                        size.height / 2f
                    )
                    val maxRadius = size.width * 0.29f

                    fun update(position: Offset) {
                        val dx = position.x - center.x
                        val dy = position.y - center.y
                        val distance = sqrt(dx * dx + dy * dy)
                            .coerceAtLeast(1f)
                        val scale = minOf(1f, maxRadius / distance)

                        val limitedX = dx * scale
                        val limitedY = dy * scale

                        knob = Offset(limitedX, limitedY)

                        onDirection(4, dy < -size.height * 0.13f)
                        onDirection(5, dy > size.height * 0.13f)
                        onDirection(6, dx < -size.width * 0.13f)
                        onDirection(7, dx > size.width * 0.13f)
                    }

                    try {
                        update(down.position)

                        var keepGoing = true
                        while (keepGoing) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull {
                                it.id == down.id
                            }

                            if (change == null || !change.pressed) {
                                keepGoing = false
                            } else {
                                update(change.position)
                                change.consume()
                            }
                        }
                    } finally {
                        knob = Offset.Zero
                        onDirection(4, false)
                        onDirection(5, false)
                        onDirection(6, false)
                        onDirection(7, false)
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)

            drawCircle(
                color = Color.Black.copy(alpha = 0.38f),
                radius = size.minDimension * 0.47f,
                center = center
            )

            drawCircle(
                color = Blue.copy(alpha = 0.65f),
                radius = size.minDimension * 0.47f,
                center = center,
                style = Stroke(width = 3.dp.toPx())
            )

            drawCircle(
                color = Color.White.copy(alpha = 0.10f),
                radius = size.minDimension * 0.31f,
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )

            drawCircle(
                color = LightBlue.copy(alpha = 0.8f),
                radius = size.minDimension * 0.22f,
                center = center + knob
            )

            drawCircle(
                color = Color.White.copy(alpha = 0.3f),
                radius = size.minDimension * 0.22f,
                center = center + knob,
                style = Stroke(width = 2.dp.toPx())
            )
        }
    }
}

// BOTONES TRANSPARENTES

@Composable
fun GameButton(
    label: String,
    buttonId: Int,
    onPressed: (Boolean) -> Unit
) {
    val buttonColor = when (label) {
        "A" -> Blue
        "B" -> Red
        "X" -> LightBlue
        "Y" -> Color.White
        else -> Color(0xFF9FB8D8)
    }

    Surface(
        color = buttonColor.copy(alpha = 0.24f),
        shape = if (label.length == 1) CircleShape else RoundedCornerShape(20.dp),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            buttonColor.copy(alpha = 0.8f)
        ),
        modifier = Modifier
            .padding(4.dp)
            .size(
                width = if (label.length > 1) 68.dp else 48.dp,
                height = if (label.length > 1) 36.dp else 48.dp
            )
            .pointerInput(buttonId) {
                awaitEachGesture {
                    awaitFirstDown()
                    onPressed(true)
                    try {
                        do {
                            awaitPointerEvent()
                        } while (currentEvent.changes.any { it.pressed })
                    } finally {
                        onPressed(false)
                    }
                }
            }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                label,
                color = Color.White,
                fontWeight = FontWeight.Black,
                fontSize = if (label.length > 1) 10.sp else 17.sp
            )
        }
    }
}

// CABECERA RETROBILY

@Composable
fun ArcadeHero() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color(0xDD080D16)
        )
    ) {
        Box {
            Canvas(Modifier.matchParentSize()) {
                drawLine(
                    Blue,
                    Offset(0f, size.height),
                    Offset(size.width * 0.45f, 0f),
                    8.dp.toPx()
                )
                drawLine(
                    Color.White,
                    Offset(size.width * 0.18f, size.height),
                    Offset(size.width * 0.63f, 0f),
                    8.dp.toPx()
                )
                drawLine(
                    Red,
                    Offset(size.width * 0.36f, size.height),
                    Offset(size.width * 0.81f, 0f),
                    8.dp.toPx()
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "RETROBILY",
                    color = Cream,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Black
                )

                Text(
                    "M PERFORMANCE",
                    color = LightBlue,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Black
                )

                Text(
                    "THE CLASSIC ARCADE EXPERIENCE",
                    color = Grey,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun PerformanceStripes() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(5.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(Blue)
        )
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(Color.White)
        )
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(Red)
        )
    }
}
