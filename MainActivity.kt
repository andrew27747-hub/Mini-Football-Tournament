package com.minifootball.tournament

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject

private data class Team(val color: String, val label: String, val hex: Long)
private data class Match(val a: String, val b: String, val ga: Int, val gb: Int, val result: String)
private data class Standing(val team: String, val pts: Int, val gf: Int, val ga: Int) {
    val gd get() = gf - ga
}
private val palette = listOf(
    Team("RED", "Красные", 0xFFE53935),
    Team("ORANGE", "Оранжевые", 0xFFFB8C00),
    Team("GREEN", "Зелёные", 0xFF43A047),
    Team("BLUE", "Синие", 0xFF1E88E5)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("tournament", MODE_PRIVATE)
        setContent {
            MaterialTheme {
                TournamentApp(
                    load = { prefs.getString("state", null) },
                    save = { prefs.edit().putString("state", it).apply() }
                )
            }
        }
    }
}

@Composable
private fun TournamentApp(load: () -> String?, save: (String) -> Unit) {
    var count by remember { mutableIntStateOf(3) }
    var selected by remember { mutableStateOf(listOf("RED", "ORANGE", "GREEN")) }
    var started by remember { mutableStateOf(false) }
    var firstA by remember { mutableStateOf("RED") }
    var firstB by remember { mutableStateOf("ORANGE") }
    var currentA by remember { mutableStateOf("RED") }
    var currentB by remember { mutableStateOf("ORANGE") }
    var goalsA by remember { mutableIntStateOf(0) }
    var goalsB by remember { mutableIntStateOf(0) }
    var seconds by remember { mutableIntStateOf(300) }
    var running by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(listOf<Match>()) }
    var standings by remember { mutableStateOf(emptyList<Standing>()) }
    var nextManual by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("Выберите команды и начните турнир") }

    fun persist() {
        val j = JSONObject()
        j.put("count", count); j.put("selected", JSONArray(selected))
        j.put("started", started); j.put("a", currentA); j.put("b", currentB)
        j.put("ga", goalsA); j.put("gb", goalsB); j.put("seconds", seconds)
        val h = JSONArray()
        history.forEach { h.put(JSONObject().put("a",it.a).put("b",it.b).put("ga",it.ga).put("gb",it.gb).put("r",it.result)) }
        j.put("history", h)
        save(j.toString())
    }

    LaunchedEffect(Unit) {
        load()?.let { raw ->
            runCatching {
                val j = JSONObject(raw)
                count = j.optInt("count", 3)
                val arr = j.optJSONArray("selected") ?: JSONArray()
                selected = (0 until arr.length()).map { arr.getString(it) }
                started = j.optBoolean("started", false)
                currentA = j.optString("a", "RED"); currentB = j.optString("b", "ORANGE")
                goalsA = j.optInt("ga", 0); goalsB = j.optInt("gb", 0)
                seconds = j.optInt("seconds", 300)
                val hh = j.optJSONArray("history") ?: JSONArray()
                history = (0 until hh.length()).map {
                    val m = hh.getJSONObject(it)
                    Match(m.getString("a"),m.getString("b"),m.getInt("ga"),m.getInt("gb"),m.getString("r"))
                }
            }
        }
    }

    LaunchedEffect(running) {
        while (running && seconds > 0 && goalsA < 2 && goalsB < 2) {
            delay(1000)
            seconds--
            persist()
        }
        if (running && (seconds == 0 || goalsA >= 2 || goalsB >= 2)) {
            running = false
            finishMatch()
        }
    }

    fun startTournament() {
        started = true; history = emptyList(); standings = emptyList()
        currentA = firstA; currentB = firstB
        goalsA = 0; goalsB = 0; seconds = 300; running = false
        message = "Первый матч готов"
        persist()
    }

    fun score(teamA: Boolean) {
        if (!running) return
        if (teamA) goalsA++ else goalsB++
        persist()
        if (goalsA >= 2 || goalsB >= 2) { running = false; finishMatch() }
    }

    fun finishMatch() {
        val result = when {
            goalsA > goalsB -> currentA
            goalsB > goalsA -> currentB
            else -> "DRAW"
        }
        history = history + Match(currentA, currentB, goalsA, goalsB, result)
        val updated = selected.map { id ->
            val old = standings.find { it.team == id } ?: Standing(id,0,0,0)
            val gf = old.gf + (if (id == currentA) goalsA else if (id == currentB) goalsB else 0)
            val ga = old.ga + (if (id == currentA) goalsB else if (id == currentB) goalsA else 0)
            val pts = old.pts + when {
                result == "DRAW" && (id == currentA || id == currentB) -> 1
                result == id -> 3
                else -> 0
            }
            Standing(id,pts,gf,ga)
        }
        standings = updated.sortedWith(compareByDescending<Standing>{it.pts}.thenByDescending{it.gd}.thenByDescending{it.gf})
        message = if (result == "DRAW") "Ничья. Выберите следующие команды." else "${label(result)} победили. Выберите следующего соперника."
        nextManual = ""
        persist()
    }

    fun prepareNext() {
        if (nextManual.isBlank() || nextManual == currentA || nextManual == currentB) return
        val winner = history.lastOrNull()?.result
        val other = if (winner == currentA || winner == currentB) winner else selected.firstOrNull { it != currentA && it != currentB } ?: return
        currentA = other
        currentB = nextManual
        goalsA = 0; goalsB = 0; seconds = 300; running = false
        message = "Следующий матч готов"
        persist()
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text("MINI FOOTBALL TOURNAMENT", style = MaterialTheme.typography.titleLarge)
                Text("Офлайн-турнир • 5 минут или 2 гола", style = MaterialTheme.typography.bodyMedium)
            }
            if (!started) {
                item {
                    Text("Настройка турнира", style = MaterialTheme.typography.titleMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Команд: ")
                        FilterChip(selected = count == 3, onClick = { count = 3; selected = selected.take(3) }, label = { Text("3") })
                        Spacer(Modifier.width(8.dp))
                        FilterChip(selected = count == 4, onClick = { count = 4; selected = palette.map { it.color } }, label = { Text("4") })
                    }
                    palette.forEach { t ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = t.color in selected, onCheckedChange = { checked ->
                                selected = if (checked && selected.size < count) selected + t.color
                                    else selected - t.color
                            })
                            TeamDot(t)
                            Text(t.label)
                        }
                    }
                    Text("Первый матч")
                    TeamDropdown("Команда 1", selected, firstA) { firstA = it }
                    TeamDropdown("Команда 2", selected.filter { it != firstA }, firstB) { firstB = it }
                    Button(onClick = { startTournament() }, enabled = selected.size == count && firstA != firstB && firstA in selected && firstB in selected) {
                        Text("Начать турнир")
                    }
                }
            } else {
                item {
                    Text(message, style = MaterialTheme.typography.bodyMedium)
                    Card {
                        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("${label(currentA)}  —  ${label(currentB)}", style = MaterialTheme.typography.titleLarge)
                            Text("%02d:%02d".format(seconds/60, seconds%60), style = MaterialTheme.typography.headlineMedium)
                            Text("$goalsA : $goalsB", style = MaterialTheme.typography.displayMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Button(onClick = { score(true) }, enabled = running) { Text("+ Гол ${label(currentA)}") }
                                Button(onClick = { score(false) }, enabled = running) { Text("+ Гол ${label(currentB)}") }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { running = !running; persist() }, enabled = seconds > 0 && goalsA < 2 && goalsB < 2) {
                                    Text(if (running) "Пауза" else "Старт")
                                }
                                OutlinedButton(onClick = { running = false; finishMatch() }, enabled = !running && (goalsA > 0 || goalsB > 0 || seconds < 300)) { Text("Завершить") }
                            }
                        }
                    }
                }
                item {
                    Text("Следующий матч", style = MaterialTheme.typography.titleMedium)
                    Text("Выбери команду, которая войдёт в следующий матч. Автоматическая ротация по специальным правилам будет добавлена в следующую сборку.")
                    TeamDropdown("Следующая команда", selected.filter { it != currentA && it != currentB }, nextManual) { nextManual = it }
                    Button(onClick = { prepareNext() }, enabled = nextManual.isNotBlank()) { Text("Подготовить матч") }
                }
                item { Text("Таблица", style = MaterialTheme.typography.titleMedium) }
                items(standings) { s ->
                    Text("${label(s.team)}   ${s.pts} очк.   ${s.gf}:${s.ga}   РМ ${s.gd}")
                }
                item { Text("История матчей", style = MaterialTheme.typography.titleMedium) }
                items(history.reversed()) { m ->
                    Text("${label(m.a)} ${m.ga}:${m.gb} ${label(m.b)}")
                }
                item {
                    OutlinedButton(onClick = { started = false; running = false; persist() }) { Text("Новый турнир") }
                }
            }
        }
    }
}

@Composable
private fun TeamDropdown(title: String, options: List<String>, value: String, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, enabled = options.isNotEmpty()) { Text("$title: ${if (value.isBlank()) "—" else label(value)}") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { id ->
                DropdownMenuItem(text = { Text(label(id)) }, onClick = { onSelect(id); expanded = false })
            }
        }
    }
}

@Composable
private fun TeamDot(team: Team) {
    Surface(Modifier.size(18.dp), shape = MaterialTheme.shapes.small, color = Color(team.hex)) {}
}

private fun label(id: String) = palette.find { it.color == id }?.label ?: id
