package no.storm.sudoku

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import no.storm.sudoku.engine.Game
import no.storm.sudoku.engine.Summary
import no.storm.sudoku.engine.Technique

enum class ThemeChoice { SYSTEM, LIGHT, DARK }

@Serializable
data class Settings(
    val theme: ThemeChoice = ThemeChoice.SYSTEM,
    val sound: Boolean = true,
    val vibration: Boolean = true,
    val tidyNotes: Boolean = true,
    val highlightSame: Boolean = true,
    val lessonsDone: Set<Technique> = emptySet(),
    val seenSlideHelp: Boolean = false,
)

/** Plain JSON files in the app's private storage. Writes run one at a time, in order. */
class Store(context: Context) {
    private val dir = context.filesDir
    private val json = Json { ignoreUnknownKeys = true }
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    fun settings(): Settings = read("settings.json") ?: Settings()
    fun save(settings: Settings) = write("settings.json", settings)

    fun history(): List<Summary> = read("history.json") ?: emptyList()
    fun save(history: List<Summary>) = write("history.json", history)

    fun active(slot: String): Game? = read("active-$slot.json")
    fun save(slot: String, game: Game) = write("active-$slot.json", game)
    fun clear(slot: String) {
        io.launch { AtomicFile(File(dir, "active-$slot.json")).delete() }
    }

    fun finished(id: String): Game? = read("game-$id.json")
    fun saveFinished(game: Game) = write("game-${game.id}.json", game.copy(history = emptyList()))

    private inline fun <reified T> read(name: String): T? {
        val file = AtomicFile(File(dir, name))
        if (!file.baseFile.exists()) return null
        return try {
            json.decodeFromString<T>(file.readFully().decodeToString())
        } catch (e: Exception) {
            Log.w("Store", "Could not read $name", e)
            null
        }
    }

    private inline fun <reified T> write(name: String, value: T) {
        io.launch {
            val file = AtomicFile(File(dir, name))
            val out = file.startWrite()
            try {
                out.write(json.encodeToString(value).encodeToByteArray())
                file.finishWrite(out)
            } catch (e: Exception) {
                Log.e("Store", "Could not write $name", e)
                file.failWrite(out)
            }
        }
    }
}
