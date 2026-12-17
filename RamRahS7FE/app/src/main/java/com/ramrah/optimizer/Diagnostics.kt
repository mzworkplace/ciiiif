package com.ramrah.optimizer

import android.os.PowerManager

enum class DiagnosticAction {
    NONE, STORAGE, USAGE, DEVICE_CARE, BATTERY
}

data class Diagnostic(
    val title: String,
    val detail: String,
    val severity: Int, // 0 info, 1 warning, 2 critical
    val action: DiagnosticAction = DiagnosticAction.NONE
)

object Diagnostics {
    fun build(history: List<DeviceSnapshot>): List<Diagnostic> {
        val current = history.lastOrNull() ?: return listOf(
            Diagnostic(
                "هنوز نمونه‌ای ثبت نشده",
                "پایش را روشن کنید تا داده واقعی دستگاه خوانده شود.",
                0
            )
        )
        val result = mutableListOf<Diagnostic>()

        if (current.freeStoragePercent < 10f) {
            result += Diagnostic(
                "فضای خالی بحرانی است",
                "کمتر از ۱۰٪ حافظه داخلی آزاد است. این وضعیت می‌تواند باعث کندی واقعی نوشتن و به‌روزرسانی برنامه‌ها شود.",
                2,
                DiagnosticAction.STORAGE
            )
        } else if (current.freeStoragePercent < 20f) {
            result += Diagnostic(
                "فضای خالی کم است",
                "برای کارکرد روان، ترجیحاً دست‌کم ۱۵ تا ۲۰٪ حافظه داخلی را آزاد نگه دارید.",
                1,
                DiagnosticAction.STORAGE
            )
        }

        val freeRamRatio = if (current.totalRamBytes == 0L) 1f
        else current.availableRamBytes.toFloat() / current.totalRamBytes.toFloat()
        if (current.lowMemory || freeRamRatio < 0.10f) {
            result += Diagnostic(
                "سیستم فشار حافظه گزارش کرده",
                "این برنامه نمی‌تواند RAM برنامه‌های دیگر را پاک کند. Device Care سامسونگ یا صفحه مصرف باتری را بررسی کنید و برنامه پرمصرف/ناشناس را حذف کنید.",
                if (current.lowMemory) 2 else 1,
                DiagnosticAction.DEVICE_CARE
            )
        }

        if (current.thermalStatus >= PowerManager.THERMAL_STATUS_SEVERE) {
            result += Diagnostic(
                "محدو​د شدن حرارتی جدی",
                "دستگاه داغ است و ممکن است فرکانس پردازنده را خودش کم کند. شارژ و کار سنگین را موقتاً متوقف کنید.",
                2,
                DiagnosticAction.NONE
            )
        } else if (current.thermalStatus >= PowerManager.THERMAL_STATUS_MODERATE) {
            result += Diagnostic(
                "دمای دستگاه بالا است",
                "گرمای زیاد می‌تواند دلیل لگ باشد؛ قاب ضخیم، شارژ هم‌زمان و بازی سنگین را بررسی کنید.",
                1
            )
        }

        val cpuSamples = history.takeLast(6).mapNotNull { it.cpuUsagePercent }
        if (cpuSamples.size >= 3 && cpuSamples.average() >= 85.0) {
            result += Diagnostic(
                "بار CPU در چند نمونه بالا بوده",
                "این عدد مصرف کل دستگاه است، نه مصرف همین برنامه. هم‌زمان با لگ، برنامه‌های تازه نصب‌شده و فرایند به‌روزرسانی/همگام‌سازی را بررسی کنید.",
                1,
                DiagnosticAction.USAGE
            )
        }

        if (result.isEmpty()) {
            result += Diagnostic(
                "فشار بحرانی در نمونه فعلی دیده نشد",
                "اگر لگ هنگام تایپ هم ادامه دارد، Safe Mode، به‌روزرسانی One UI و صفحه‌کلید پیش‌فرض سامسونگ را آزمایش کنید. روی دستگاه نو، مشکل سخت‌افزاری/گارانتی هم باید بررسی شود.",
                0
            )
        }
        return result.sortedByDescending { it.severity }
    }

    fun thermalLabel(status: Int): String = when (status) {
        -1 -> "پشتیبانی نمی‌شود"
        PowerManager.THERMAL_STATUS_NONE -> "عادی"
        PowerManager.THERMAL_STATUS_LIGHT -> "کمی گرم"
        PowerManager.THERMAL_STATUS_MODERATE -> "گرم"
        PowerManager.THERMAL_STATUS_SEVERE -> "خیلی گرم"
        PowerManager.THERMAL_STATUS_CRITICAL -> "بحرانی"
        PowerManager.THERMAL_STATUS_EMERGENCY -> "اضطراری"
        PowerManager.THERMAL_STATUS_SHUTDOWN -> "خاموشی حرارتی"
        else -> "نامشخص"
    }
}
