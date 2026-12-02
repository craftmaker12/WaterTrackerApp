package com.water.reminder

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import androidx.core.content.ContextCompat
import androidx.work.*
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme { Surface(modifier = Modifier.fillMaxSize()) { WaterAppScreen() } }
            }
        }
    }
}

@Composable
fun WaterAppScreen() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("water_prefs", Context.MODE_PRIVATE) }
    val today = remember { SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH).format(Date()) }
    
    var currentIntake by remember {
        val init = if (prefs.getString("last_date", "") != today) {
            prefs.edit().putString("last_date", today).putInt("intake", 0).apply(); 0
        } else prefs.getInt("intake", 0)
        mutableIntStateOf(init)
    }
    var dailyGoal by remember { mutableIntStateOf(prefs.getInt("daily_goal", 2500)) }
    var reminderHours by remember { mutableLongStateOf(prefs.getLong("reminder_hours", 0L)) }
    var showCalc by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun addWater(amount: Int) {
        val now = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH).format(Date())
        currentIntake = if (prefs.getString("last_date", "") != now) amount else currentIntake + amount
        prefs.edit().putString("last_date", now).putInt("intake", currentIntake).apply()
    }

    fun setReminder(hours: Long) {
        val wm = WorkManager.getInstance(context)
        if (hours == 0L) wm.cancelUniqueWork("WaterWork")
        else wm.enqueueUniquePeriodicWork("WaterWork", ExistingPeriodicWorkPolicy.UPDATE, PeriodicWorkRequestBuilder<WaterWorker>(hours, TimeUnit.HOURS).build())
        reminderHours = hours
        prefs.edit().putLong("reminder_hours", hours).apply()
        Toast.makeText(context, if (hours == 0L) "تم الإيقاف" else "تذكير كل $hours ساعة", Toast.LENGTH_SHORT).show()
    }

    val progress = (currentIntake.toFloat() / dailyGoal).coerceIn(0f, 1f)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("متتبع شرب الماء", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            FilledTonalButton(onClick = { showCalc = true }) { Text("حاسبة الهدف") }
        }
        Box(contentAlignment = Alignment.Center) {
            CircularProgressIndicator(progress = { progress }, modifier = Modifier.size(200.dp), strokeWidth = 15.dp)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$currentIntake / $dailyGoal مل", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("${(progress * 100).toInt()}%", fontSize = 18.sp)
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("إضافة كمية:", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { addWater(250) }) { Text("كوب 250 مل") }
                    Button(onClick = { addWater(500) }) { Text("قنينة 500 مل") }
                }
                TextButton(onClick = { currentIntake = 0; prefs.edit().putInt("intake", 0).apply() }) { Text("تصفير العداد") }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("التذكير التلقائي:", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = reminderHours == 1L, onClick = { setReminder(1L) }, label = { Text("كل ساعة") })
                    FilterChip(selected = reminderHours == 2L, onClick = { setReminder(2L) }, label = { Text("كل ساعتين") })
                    FilterChip(selected = reminderHours == 0L, onClick = { setReminder(0L) }, label = { Text("إيقاف") })
                }
            }
        }
    }

    if (showCalc) {
        var weight by remember { mutableStateOf("70") }
        var extra by remember { mutableIntStateOf(0) }
        val goal = ((weight.toIntOrNull() ?: 70) * 35) + extra
        AlertDialog(
            onDismissRequest = { showCalc = false },
            title = { Text("حاسبة الاحتياج اليومي") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = weight, onValueChange = { if (it.length <= 3) weight = it }, label = { Text("الوزن (كغم)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    Text("النشاط البدني:")
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = extra == 0, onClick = { extra = 0 }, label = { Text("خفيف") })
                        FilterChip(selected = extra == 350, onClick = { extra = 350 }, label = { Text("متوسط") })
                        FilterChip(selected = extra == 700, onClick = { extra = 700 }, label = { Text("عالي") })
                    }
                    Text("الهدف المقترح: $goal مل", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
            },
            confirmButton = { Button(onClick = { dailyGoal = goal; prefs.edit().putInt("daily_goal", goal).apply(); showCalc = false }) { Text("اعتماد") } },
            dismissButton = { TextButton(onClick = { showCalc = false }) { Text("إلغاء") } }
        )
    }
}
