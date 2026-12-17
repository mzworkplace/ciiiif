package com.ramrah.optimizer

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val AppColors = darkColorScheme(
    primary = Color(0xFFB7F34A),
    onPrimary = Color(0xFF102000),
    secondary = Color(0xFF55DBC0),
    background = Color(0xFF080C0B),
    surface = Color(0xFF111715),
    surfaceVariant = Color(0xFF1A221F),
    onSurface = Color(0xFFEAF1ED),
    onSurfaceVariant = Color(0xFFAAB8B1),
    error = Color(0xFFFF8A80)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = AppColors) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        RamRahApp()
                    }
                }
            }
        }
        if (AppPreferences.consumeResumePending(this) && AppPreferences.isServiceEnabled(this)) {
            startMonitoring(this)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RamRahApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snapshot by MonitorRepository.snapshot.collectAsStateWithLifecycle()
    val samples by MonitorRepository.samples.collectAsStateWithLifecycle()
    val running by MonitorRepository.running.collectAsStateWithLifecycle()
    val lastError by MonitorRepository.lastError.collectAsStateWithLifecycle()
    var config by remember { mutableStateOf(AppPreferences.config(context)) }
    var usage by remember { mutableStateOf<List<UsageEntry>>(emptyList()) }
    var message by remember { mutableStateOf<String?>(null) }
    var exportMessage by remember { mutableStateOf<String?>(null) }
    var cleaning by remember { mutableStateOf(false) }
    var startAfterPermission by remember { mutableStateOf(false) }

    fun reloadUsage() {
        if (!UsageAnalyzer.hasAccess(context)) {
            usage = emptyList()
            return
        }
        scope.launch {
            usage = withContext(Dispatchers.IO) {
                UsageAnalyzer.topForegroundApps(context.applicationContext)
            }
        }
    }

    OnResume {
        reloadUsage()
        if (AppPreferences.consumeResumePending(context) && AppPreferences.isServiceEnabled(context)) {
            startMonitoring(context)
        }
    }
    LaunchedEffect(Unit) { reloadUsage() }

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        if (startAfterPermission) {
            startAfterPermission = false
            startMonitoring(context)
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        ReportWriter.write(context, uri, snapshot, samples, usage)
                    }
                    exportMessage = "گزارش JSON با نمونه‌های واقعی ذخیره شد."
                } catch (error: Exception) {
                    exportMessage = "ذخیره گزارش ناموفق بود: " + (error.message ?: "خطای ناشناخته")
                }
            }
        }
    }

    fun requestStart() {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            startAfterPermission = true
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            startMonitoring(context)
        }
    }

    fun saveConfig(newValue: AppPreferences.Config) {
        config = newValue
        AppPreferences.save(context, newValue)
    }

    val diagnostics = remember(samples) { Diagnostics.build(samples) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.app_name), fontWeight = FontWeight.Black)
                        Text(
                            "پایش صادقانه برای Galaxy Tab S7 FE",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    AssistChip(
                        onClick = { if (running) stopMonitoring(context) else requestStart() },
                        label = { Text(if (running) "فعال" else "خاموش") },
                        leadingIcon = {
                            Box(
                                Modifier.size(8.dp).background(
                                    if (running) MaterialTheme.colorScheme.primary else Color.Gray,
                                    RoundedCornerShape(50)
                                )
                            )
                        }
                    )
                    Spacer(Modifier.width(12.dp))
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF142019))) {
                    Column(Modifier.padding(20.dp)) {
                        Text(
                            if (running) "داده زنده، بدون بوست جعلی" else "پایش را روشن کنید",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "این سرویس وضعیت را می‌خواند و هنگام فشار، حافظه نمونه‌های خودش را کم می‌کند. بدون root نمی‌تواند فرکانس CPU یا برنامه‌های دیگر را کنترل کند.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (running) {
                                OutlinedButton(onClick = { stopMonitoring(context) }) {
                                    Icon(Icons.Default.Stop, null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("توقف پایش")
                                }
                            } else {
                                Button(onClick = { requestStart() }) {
                                    Icon(Icons.Default.PlayArrow, null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("شروع پایش مستمر")
                                }
                            }
                            FilledTonalButton(onClick = { openDeviceCare(context) }) {
                                Text("Device Care")
                            }
                        }
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard(
                        "RAM آزاد",
                        snapshot?.let { Formatters.bytes(it.availableRamBytes) } ?: "—",
                        snapshot?.let { "از " + Formatters.bytes(it.totalRamBytes) } ?: "منتظر نمونه",
                        Modifier.weight(1f)
                    )
                    MetricCard(
                        "CPU کل دستگاه",
                        snapshot?.cpuUsagePercent?.let { "%.0f".format(it) + "٪" } ?: "—",
                        if (samples.size < 2) "از نمونه دوم محاسبه می‌شود" else "در صورت محدودیت procfs خالی می‌ماند",
                        Modifier.weight(1f)
                    )
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard(
                        "حافظه داخلی آزاد",
                        snapshot?.let { Formatters.bytes(it.availableStorageBytes) } ?: "—",
                        snapshot?.let { "%.0f".format(it.freeStoragePercent) + "٪ آزاد" } ?: "منتظر نمونه",
                        Modifier.weight(1f)
                    )
                    MetricCard(
                        "وضعیت حرارتی",
                        snapshot?.let { Diagnostics.thermalLabel(it.thermalStatus) } ?: "—",
                        snapshot?.batteryTemperatureC?.let { "باتری: " + "%.1f".format(it) + "°C" } ?: "دما در دسترس نیست",
                        Modifier.weight(1f)
                    )
                }
            }

            item {
                SectionCard("روند واقعی نمونه‌ها", "سبز: RAM مصرف‌شده | فیروزه‌ای: CPU — آخرین ۱۲۰ نمونه") {
                    if (samples.isEmpty()) {
                        Text("هنوز داده‌ای برای رسم وجود ندارد.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        PerformanceChart(samples, Modifier.fillMaxWidth().height(160.dp))
                        snapshot?.let {
                            Text(
                                "آخرین نمونه: " + Formatters.clock(it.timestamp) +
                                    " | PSS همین برنامه: " + Formatters.bytes(it.ownPssBytes),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (lastError != null) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF351C1C))) {
                        Text(
                            "خطای پایش: " + lastError.orEmpty(),
                            Modifier.padding(16.dp),
                            color = Color(0xFFFFB4AB)
                        )
                    }
                }
            }

            item {
                SectionCard("تشخیص بر اساس داده", "قواعد روی چند نمونه واقعی اعمال می‌شوند؛ نتیجه تضمین تعمیر سخت‌افزار نیست.") {
                    diagnostics.forEach { diagnostic ->
                        DiagnosticRow(diagnostic) { action ->
                            when (action) {
                                DiagnosticAction.STORAGE -> openSettings(context, Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
                                DiagnosticAction.USAGE -> openSettings(context, Settings.ACTION_USAGE_ACCESS_SETTINGS)
                                DiagnosticAction.DEVICE_CARE -> openDeviceCare(context)
                                DiagnosticAction.BATTERY -> openSettings(context, Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                DiagnosticAction.NONE -> Unit
                            }
                        }
                        if (diagnostic != diagnostics.last()) HorizontalDivider(Modifier.padding(vertical = 10.dp))
                    }
                }
            }

            item {
                SectionCard("تنظیمات سرویس", "تنظیمات در SharedPreferences ذخیره می‌شوند و سرویس همان بازه را می‌خواند.") {
                    Text("بازه نمونه‌گیری: " + config.intervalSeconds + " ثانیه")
                    Slider(
                        value = config.intervalSeconds.toFloat(),
                        onValueChange = {
                            val updated = config.copy(intervalSeconds = it.toInt())
                            config = updated
                            AppPreferences.save(context, updated)
                        },
                        valueRange = 5f..60f,
                        steps = 10
                    )
                    SettingSwitch(
                        "اجرا پس از راه‌اندازی",
                        "در صورت اجازه اندروید؛ اگر سیستم اجرا را مسدود کند، اعلان باز کردن برنامه نمایش داده می‌شود.",
                        config.autoStart
                    ) { saveConfig(config.copy(autoStart = it)) }
                    SettingSwitch(
                        "کاهش مصرف خود برنامه هنگام فشار RAM",
                        "فقط تاریخچه نمونه‌های همین فرایند جمع می‌شود؛ RAM سایر برنامه‌ها پاک نمی‌شود.",
                        config.autoMaintenance
                    ) { saveConfig(config.copy(autoMaintenance = it)) }
                    TextButton(onClick = {
                        openSettings(context, Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                    }) {
                        Text("باز کردن تنظیمات بهینه‌سازی باتری")
                    }
                }
            }

            item {
                SectionCard("نگهداری امن", "این عملیات روی تنظیمات، حساب‌ها و برنامه‌های دیگر اثری ندارد.") {
                    Button(
                        enabled = !cleaning,
                        onClick = {
                            cleaning = true
                            scope.launch {
                                try {
                                    val result = withContext(Dispatchers.IO) {
                                        Maintenance.cleanOwnCaches(context.applicationContext)
                                    }
                                    message = "کش خود برنامه پاک شد: " + Formatters.bytes(result.freedBytes) +
                                        " در " + result.deletedFiles + " فایل" +
                                        if (result.failedFiles > 0) "؛ ناموفق: " + result.failedFiles else ""
                                } catch (error: Exception) {
                                    message = "پاک‌سازی کامل نشد: " + (error.message ?: "خطای دسترسی")
                                } finally {
                                    cleaning = false
                                }
                            }
                        }
                    ) {
                        if (cleaning) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Default.CleaningServices, null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (cleaning) "در حال پاک‌سازی…" else "پاک‌سازی کش خود برنامه")
                    }
                    message?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, color = MaterialTheme.colorScheme.secondary)
                    }
                }
            }

            item {
                SectionCard("برنامه‌های فعال در ۲۴ ساعت", "زمان foreground است، نه مصرف RAM یا CPU. برای دیدن آن مجوز Usage Access لازم است.") {
                    if (!UsageAnalyzer.hasAccess(context)) {
                        OutlinedButton(onClick = {
                            openSettings(context, Settings.ACTION_USAGE_ACCESS_SETTINGS)
                        }) {
                            Icon(Icons.Default.Apps, null)
                            Spacer(Modifier.width(8.dp))
                            Text("اعطای دسترسی Usage Access")
                        }
                    } else if (usage.isEmpty()) {
                        Text("داده‌ای ثبت نشده است. پس از استفاده از دستگاه دوباره بررسی کنید.")
                    } else {
                        usage.forEach { entry ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(entry.appName, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        entry.packageName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(onClick = {
                                    openSettings(
                                        context,
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.parse("package:" + entry.packageName)
                                    )
                                }) { Text(Formatters.duration(entry.foregroundMs)) }
                            }
                        }
                        TextButton(onClick = { reloadUsage() }) { Text("به‌روزرسانی فهرست") }
                    }
                }
            }

            item {
                SectionCard("ذخیره و اشتراک گزارش", "گزارش شامل نمونه‌ها، مدل دستگاه، Usage و محدودیت‌های صریح است.") {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = {
                            exportLauncher.launch("ramrah-report-" + System.currentTimeMillis() + ".json")
                        }) {
                            Icon(Icons.Default.Save, null)
                            Spacer(Modifier.width(6.dp))
                            Text("ذخیره JSON")
                        }
                        OutlinedButton(onClick = { ReportWriter.share(context, snapshot, usage) }) {
                            Icon(Icons.Default.Share, null)
                            Spacer(Modifier.width(6.dp))
                            Text("اشتراک خلاصه")
                        }
                    }
                    exportMessage?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, color = MaterialTheme.colorScheme.secondary)
                    }
                }
            }

            item {
                SectionCard("مرز واقعی یک اپ غیرروت") {
                    Text(
                        "انجام می‌دهد: پایش مستمر با اعلان، نمودار، تشخیص فشار، پاک‌سازی کش خود برنامه و هدایت به ابزار رسمی سامسونگ.\n\n" +
                            "انجام نمی‌دهد: Force Stop خودکار برنامه‌های دیگر، تغییر CPU/Governor، افزایش RAM فیزیکی، پاک‌سازی حافظه سایر برنامه‌ها یا تضمین رفع لگ. هر اپی که بدون root/ADB چنین ادعایی کند، معمولاً فقط خودش را بسته یا انیمیشن نشان می‌دهد.\n\n" +
                            "اگر روی تبلت نو حتی تایپ هم لگ دارد، Safe Mode، حذف برنامه‌های ناشناس، به‌روزرسانی One UI و بررسی گارانتی مهم‌تر از نصب چند booster است.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            item { Spacer(Modifier.height(28.dp)) }
        }
    }
}

@Composable
private fun MetricCard(title: String, value: String, detail: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SectionCard(title: String, subtitle: String? = null, content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(18.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (subtitle != null) {
                Spacer(Modifier.height(4.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
private fun DiagnosticRow(item: Diagnostic, onAction: (DiagnosticAction) -> Unit) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            if (item.severity == 0) Icons.Default.CheckCircle else Icons.Default.Warning,
            null,
            tint = when (item.severity) {
                2 -> MaterialTheme.colorScheme.error
                1 -> Color(0xFFFFC66E)
                else -> MaterialTheme.colorScheme.secondary
            }
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, fontWeight = FontWeight.Bold)
            Text(item.detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (item.action != DiagnosticAction.NONE) {
                TextButton(onClick = { onAction(item.action) }) { Text("باز کردن ابزار مرتبط") }
            }
        }
    }
}

@Composable
private fun SettingSwitch(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun PerformanceChart(values: List<DeviceSnapshot>, modifier: Modifier = Modifier) {
    val ramColor = MaterialTheme.colorScheme.primary
    val cpuColor = MaterialTheme.colorScheme.secondary
    val gridColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.15f)
    Canvas(modifier = modifier) {
        for (step in 0..4) {
            val y = size.height * step / 4f
            drawLine(gridColor, Offset(0f, y), Offset(size.width, y), 1f)
        }
        fun drawSeries(points: List<Float>, color: Color) {
            if (points.size < 2) return
            val path = Path()
            points.forEachIndexed { index, point ->
                val x = if (points.size == 1) 0f else index.toFloat() / (points.size - 1) * size.width
                val y = size.height - point.coerceIn(0f, 100f) / 100f * size.height
                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color, style = Stroke(width = 4f))
        }
        drawSeries(values.map { it.usedRamPercent }, ramColor)
        drawSeries(values.mapNotNull { it.cpuUsagePercent }, cpuColor)
    }
}

@Composable
private fun OnResume(onResume: () -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentCallback by rememberUpdatedState(onResume)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) currentCallback()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}

private fun startMonitoring(context: Context) {
    try {
        ContextCompat.startForegroundService(context, Intent(context, MonitorService::class.java))
    } catch (error: RuntimeException) {
        MonitorRepository.reportError(
            "اندروید اجرای سرویس را رد کرد؛ محدودیت باتری را بررسی کنید. " + (error.message ?: "")
        )
        Notifications.showResumeRequired(context)
    }
}

private fun stopMonitoring(context: Context) {
    AppPreferences.setServiceEnabled(context, false)
    try {
        context.startService(Intent(context, MonitorService::class.java).setAction(MonitorService.ACTION_STOP))
    } catch (_: RuntimeException) {
        context.stopService(Intent(context, MonitorService::class.java))
    }
}

private fun openSettings(context: Context, action: String, uri: Uri? = null) {
    val intent = Intent(action).apply { if (uri != null) data = uri }
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        context.startActivity(Intent(Settings.ACTION_SETTINGS))
    }
}

private fun openDeviceCare(context: Context) {
    val intent = context.packageManager.getLaunchIntentForPackage("com.samsung.android.lool")
        ?: context.packageManager.getLaunchIntentForPackage("com.samsung.android.sm")
    if (intent != null) {
        try {
            context.startActivity(intent)
            return
        } catch (_: ActivityNotFoundException) {
        }
    }
    openSettings(context, Settings.ACTION_SETTINGS)
}
