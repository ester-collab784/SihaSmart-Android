package com.sihasmart

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.hardware.*
import android.os.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.*
import java.time.LocalDate

class VM(app: Application) : AndroidViewModel(app) {
    private val dao = Db.get(app).dao()
    private val lock = Mutex()
    private fun <T> Flow<T>.state(first: T) = stateIn(viewModelScope, SharingStarted.Eagerly, first)
    val meds = dao.meds().state(emptyList())
    val records = dao.records().state(emptyList())
    val settings = app.settings().state(defaults)

    fun save(r: Record) = viewModelScope.launch { dao.save(r) }
    fun mark(type: String, note: String, amount: Long) = viewModelScope.launch {
        val today = LocalDate.now().toEpochDay()
        dao.remove(type, today, note)
        dao.save(Record(type = type, note = note, amount = amount))
    }
    fun addMed(m: Med) = viewModelScope.launch { dao.add(m); syncReminders(getApplication()) }
    fun deleteMed(m: Med) = viewModelScope.launch { cancel(getApplication(), 1000 + m.id); dao.delete(m) }
    fun update(v: Map<String, String>) = viewModelScope.launch {
        getApplication<Application>().put(v); syncReminders(getApplication())
    }
    // The sensor reports total steps since reboot, so we add only the difference
    fun onSteps(total: Long) = viewModelScope.launch {
        lock.withLock {
            val app = getApplication<Application>()
            val s = app.settings().first()
            val today = LocalDate.now().toEpochDay()
            val last = s["lastSensor"]?.toLongOrNull()
            val delta = if (last == null || s["lastDay"] != "$today") 0 else if (total >= last) total - last else total
            val old = dao.records().first().find { it.type == "STEPS" && it.date == today }
            dao.save(Record(old?.id ?: 0, "STEPS", today, (old?.amount ?: 0) + delta))
            app.put(mapOf("lastSensor" to "$total", "lastDay" to "$today"))
        }
    }
}

class MainActivity : ComponentActivity(), SensorEventListener {
    private val vm: VM by viewModels()
    private val sensors by lazy { getSystemService(SensorManager::class.java) }
    private val counter by lazy { sensors.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) }
    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { listen() }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val wanted = buildList {
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            if (Build.VERSION.SDK_INT >= 29) add(Manifest.permission.ACTIVITY_RECOGNITION)
        }
        ask.launch(wanted.toTypedArray())
        lifecycleScope.launch { syncReminders(applicationContext) }
        setContent { SihaApp(vm, counter != null) }
    }
    private fun listen() {
        val allowed = Build.VERSION.SDK_INT < 29 ||
            checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED
        if (allowed) counter?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
    }
    override fun onResume() { super.onResume(); listen() }
    override fun onPause() { super.onPause(); sensors.unregisterListener(this) }
    override fun onSensorChanged(e: SensorEvent) { vm.onSteps(e.values[0].toLong()) }
    override fun onAccuracyChanged(s: Sensor?, a: Int) {}
}
