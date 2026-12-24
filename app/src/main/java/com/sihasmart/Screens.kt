package com.sihasmart

import androidx.compose.foundation.*
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import java.time.*

private val Lavender = Color(0xFF7E5AA8)
private val Pink = Color(0xFFF8C8DC)
private val Peach = Color(0xFFFFF1EA)

@Composable fun SihaApp(vm: VM, hasSensor: Boolean) {
    val colors = if (isSystemInDarkTheme()) darkColorScheme(primary = Color(0xFFD0B3F0), secondaryContainer = Color(0xFF6B3A55))
    else lightColorScheme(primary = Lavender, secondaryContainer = Pink, background = Peach,
        surface = Color.White, surfaceVariant = Color.White)
    MaterialTheme(colorScheme = colors) {
        var tab by remember { mutableIntStateOf(0) }
        val tabs = listOf("🏠" to "Home", "💊" to "Meds", "💧" to "Water", "🌸" to "Period", "👟" to "Activity", "👤" to "Profile")
        Scaffold(bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { i, t ->
                    NavigationBarItem(tab == i, { tab = i }, { Text(t.first) }, label = { Text(t.second, fontSize = 10.sp) })
                }
            }
        }) { pad ->
            key(tab) {
                Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(if (tab == 0) "SihaSmart" else tabs[tab].second, style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary)
                    when (tab) { 0 -> Home(vm); 1 -> Meds(vm); 2 -> Water(vm); 3 -> Period(vm)
                        4 -> Activity(vm, hasSensor); else -> Profile(vm) }
                }
            }
        }
    }
}

@Composable fun Box1(title: String, content: @Composable ColumnScope.() -> Unit) =
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium); content()
        }
    }
@Composable fun Field(label: String, value: String, set: (String) -> Unit) =
    OutlinedTextField(value, set, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true)
@Composable fun Progress(done: Long, goal: Long) =
    LinearProgressIndicator(progress = { (done.toFloat() / goal.coerceAtLeast(1)).coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().height(10.dp))

private fun today() = LocalDate.now().toEpochDay()

@Composable fun Home(vm: VM) {
    val records by vm.records.collectAsState(); val meds by vm.meds.collectAsState(); val s by vm.settings.collectAsState()
    val day = records.filter { it.date == today() }
    val water = day.filter { it.type == "WATER" }.sumOf { it.amount }
    val steps = day.find { it.type == "STEPS" }?.amount ?: 0
    val waterGoal = s["waterGoal"]!!.toLongOrNull() ?: 2000
    val stepGoal = s["stepGoal"]!!.toLongOrNull() ?: 8000
    val taken = day.count { r -> r.type == "MED" && r.amount == 1L && meds.any { it.name == r.note } }
    val meals = day.filter { it.type == "MEAL" }
    val parts = listOfNotNull(water.toFloat() / waterGoal.coerceAtLeast(1), steps.toFloat() / stepGoal.coerceAtLeast(1),
        meals.size / 3f, if (meds.isEmpty()) null else taken.toFloat() / meds.size)
    Text(if (s["name"].isNullOrBlank()) "Welcome to SihaSmart 🌷" else "Hello ${s["name"]} 🌷")
    Box1("Daily health progress: ${(parts.map { it.coerceAtMost(1f) }.average() * 100).toInt()}%") {
        Text("💊 Medicines taken: $taken of ${meds.size}")
        if (meds.isNotEmpty() && taken == meds.size) Text("All medicines taken today ✅")
        meds.forEach { Text("   ${it.time}  ${it.name}") }
        Text("💧 Water: $water / $waterGoal ml"); Progress(water, waterGoal)
        Text("👟 Steps: $steps / $stepGoal"); Progress(steps, stepGoal)
        Text("🌸 Next period (estimate): ${nextPeriod(records.filter { it.type == "PERIOD" }) ?: "add a period"}")
    }
    Box1("Meals: ${meals.size} of 3") {
        if (meals.size == 3) Text("All meals recorded today. Well done! 🍽️")
        var food by remember { mutableStateOf("") }
        Field("What did you eat?", food) { food = it }
        listOf("breakfast", "lunch", "dinner").forEach { m ->
            val eaten = meals.find { it.note.startsWith(m) }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(eaten?.note ?: "$m at ${s[m]}", Modifier.weight(1f))
                if (eaten == null) Button({ vm.save(Record(type = "MEAL", note = "$m: $food")); food = "" }) { Text("Ate") }
                else Text("✅")
            }
        }
    }
}

@Composable fun Meds(vm: VM) {
    val meds by vm.meds.collectAsState(); val records by vm.records.collectAsState()
    var name by remember { mutableStateOf("") }; var dose by remember { mutableStateOf("") }; var time by remember { mutableStateOf("08:00") }
    Box1("Add medicine") {
        Field("Name", name) { name = it }; Field("Dosage", dose) { dose = it }; Field("Time (HH:MM)", time) { time = it }
        Button({ vm.addMed(Med(name = name.trim(), dose = dose, time = time)); name = ""; dose = "" },
            enabled = name.isNotBlank() && runCatching { LocalTime.parse(time) }.isSuccess) { Text("Save") }
    }
    if (meds.isEmpty()) Text("No medicines added yet. Add one above to get reminders.")
    meds.forEach { m ->
        Box1("${m.name} · ${m.dose} · ${m.time}") {
            val r = records.find { it.type == "MED" && it.date == today() && it.note == m.name }
            Text(when (r?.amount) { 1L -> "Taken today"; 0L -> "Missed today"; else -> "Not marked" })
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button({ vm.mark("MED", m.name, 1) }) { Text("Taken") }
                OutlinedButton({ vm.mark("MED", m.name, 0) }) { Text("Missed") }
                TextButton({ vm.deleteMed(m) }) { Text("Delete") }
            }
        }
    }
    Box1("History") {
        records.filter { it.type == "MED" }.take(30).forEach {
            Text("${LocalDate.ofEpochDay(it.date)}  ${it.note}: ${if (it.amount == 1L) "taken" else "missed"}")
        }
    }
}

@Composable fun Water(vm: VM) {
    val records by vm.records.collectAsState(); val s by vm.settings.collectAsState()
    val water = records.filter { it.type == "WATER" }
    val total = water.filter { it.date == today() }.sumOf { it.amount }
    val goal = s["waterGoal"]!!.toLongOrNull() ?: 2000
    Box1("$total / $goal ml") {
        Progress(total, goal)
        Text("${(goal - total).coerceAtLeast(0)} ml remaining today")
        if (total >= goal) Text("Great job! You reached your water goal today 🎉")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(250L, 500L, 750L).forEach { ml -> Button({ vm.save(Record(type = "WATER", amount = ml)) }) { Text("+$ml") } }
        }
        var custom by remember { mutableStateOf("") }
        Field("Custom amount (ml)", custom) { custom = it }
        Button({
            val ml = custom.toLongOrNull() ?: 0
            if (ml > 0) { vm.save(Record(type = "WATER", amount = ml)); custom = "" }
        }) { Text("Add custom amount") }
        Text("Set your goal and reminder times in Profile.")
    }
    Chart("Last 7 days (ml)", water, 7)
}

// Simple bar chart drawn with Compose, no extra library
@Composable fun Chart(title: String, records: List<Record>, days: Int) = Box1(title) {
    val values = (days - 1 downTo 0).map { d -> records.filter { it.date == today() - d }.sumOf { it.amount } }
    val max = values.max().coerceAtLeast(1)
    Text("Highest: $max · Total: ${values.sum()}")
    Row(Modifier.fillMaxWidth().height(120.dp), Arrangement.spacedBy(2.dp), Alignment.Bottom) {
        values.forEach { Box(Modifier.weight(1f).height((120f * it / max).dp).background(MaterialTheme.colorScheme.primary)) }
    }
}

@Composable fun Activity(vm: VM, hasSensor: Boolean) {
    val records by vm.records.collectAsState(); val s by vm.settings.collectAsState()
    val steps = records.filter { it.type == "STEPS" }
    val now = steps.find { it.date == today() }?.amount ?: 0
    val goal = s["stepGoal"]!!.toLongOrNull() ?: 8000
    if (!hasSensor) Box1("Sensor unavailable") { Text("This phone has no step counter, so steps cannot be counted.") }
    Box1("$now steps today") {
        Progress(now, goal); Text("${(goal - now).coerceAtLeast(0)} remaining. Allow Physical activity permission to count.")
        if (now >= goal) Text("Well done! You reached your step goal today 👟")
    }
    Chart("Weekly steps", steps, 7); Chart("Monthly steps (30 days)", steps, 30)
}

@Composable fun Period(vm: VM) {
    val records by vm.records.collectAsState()
    val periods = records.filter { it.type == "PERIOD" }
    val next = nextPeriod(periods)
    var date by remember { mutableStateOf(LocalDate.now().toString()) }
    var note by remember { mutableStateOf("") }
    val parsed = runCatching { LocalDate.parse(date).toEpochDay() }.getOrNull()
    Box1("Next period: ${next ?: "no data yet"}") {
        Text("Cycle length used: ${cycleLength(periods)} days. This is only an estimate, not medical advice or contraception.")
        next?.let { Text(if (it.toEpochDay() >= today()) "About ${it.toEpochDay() - today()} days to go (estimate)" else "Estimated date has passed. Update your records.") }
        Field("Date (YYYY-MM-DD)", date) { date = it }
        Field("Flow and symptoms", note) { note = it }
        val open = periods.firstOrNull { it.amount == 0L }
        if (open == null) Button({ vm.save(Record(type = "PERIOD", date = parsed!!, note = note)); note = "" },
            enabled = parsed != null) { Text("Start period") }
        else Button({ vm.save(open.copy(amount = parsed!!, note = "${open.note} $note")); note = "" },
            enabled = parsed != null && parsed >= open.date) { Text("End period") }
    }
    val month = YearMonth.now()
    Box1("${month.month} ${month.year}  (● recorded, ○ expected)") {
        val cells = List(month.atDay(1).dayOfWeek.value - 1) { 0 } + (1..month.lengthOfMonth())
        cells.chunked(7).forEach { week ->
            Row {
                (week + List(7 - week.size) { 0 }).forEach { d ->
                    val day = if (d == 0) 0L else month.atDay(d).toEpochDay()
                    val mark = when {
                        d == 0 -> ""
                        periods.any { day in it.date..(if (it.amount == 0L) minOf(today(), it.date + 9) else it.amount) } -> "●"
                        next != null && day - next.toEpochDay() in 0..4 -> "○"
                        else -> ""
                    }
                    Text(if (d == 0) "" else "$d$mark", Modifier.weight(1f), textAlign = TextAlign.Center)
                }
            }
        }
    }
    Box1("History") {
        if (periods.isEmpty()) Text("No periods recorded yet. Use Start period above to begin.")
        periods.forEach {
            val end = if (it.amount == 0L) "ongoing" else LocalDate.ofEpochDay(it.amount).toString()
            Text("${LocalDate.ofEpochDay(it.date)} to $end. ${it.note}")
        }
    }
}

@Composable fun Profile(vm: VM) {
    val s by vm.settings.collectAsState()
    var form by remember(s) { mutableStateOf(s) }
    val labels = listOf("name" to "Full name", "age" to "Age", "weight" to "Weight (kg)", "height" to "Height (cm)",
        "waterGoal" to "Water goal (ml)", "stepGoal" to "Step goal", "breakfast" to "Breakfast (HH:MM)",
        "lunch" to "Lunch (HH:MM)", "dinner" to "Dinner (HH:MM)", "waterTimes" to "Water times (comma separated)",
        "activityTime" to "Activity reminder (HH:MM)")
    labels.forEach { (k, l) -> Field(l, form[k] ?: "") { form = form + (k to it) } }
    listOf("med" to "Medication", "water" to "Water", "meal" to "Meal", "period" to "Period", "activity" to "Activity").forEach { (k, l) ->
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("$l reminders")
            Switch(form["${k}On"] == "true", { form = form + ("${k}On" to "$it") })
        }
    }
    Text("Privacy: your health information is saved only on this phone and is never uploaded.")
    Button({ vm.update(form.filterKeys { it in defaults }) }, Modifier.fillMaxWidth()) { Text("Save") }
}
