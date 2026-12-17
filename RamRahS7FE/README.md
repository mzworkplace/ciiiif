# RAMRAH — Native Android / No Root

این پروژه یک **اپ واقعی Kotlin + Jetpack Compose** است، نه WebView و نه انیمیشن booster. هیچ مجوز INTERNET ندارد و داده روی دستگاه می‌ماند.

## چه چیزی واقعاً انجام می‌شود؟

- **ActivityManager.MemoryInfo:** RAM کل، RAM آزاد، threshold و فشار حافظه سیستم.
- **/proc/stat:** محاسبه CPU کل از اختلاف دو نمونه؛ نمونه اول عمداً null است. اگر vendor دسترسی را ببندد، برنامه عدد جعلی نمی‌سازد.
- **PowerManager / StatFs / Debug.getPss:** وضعیت حرارتی، حافظه داخلی و مصرف خود اپ.
- Foreground Service با اعلان و دکمه توقف، بازه قابل تنظیم ۵ تا ۶۰ ثانیه، حداکثر ۱۲۰ نمونه در حافظه و throttle اعلان هر ۳۰ ثانیه.
- تشخیص قاعده‌محور فشار RAM، فضای کم، حرارت و بار ممتد CPU.
- Usage Access اختیاری برای **زمان foreground** برنامه‌ها؛ این داده مصرف RAM نیست.
- Device Care رسمی سامسونگ و صفحات واقعی Storage/Battery/App Settings.
- پاک‌سازی فقط **cacheDir / codeCacheDir / externalCacheDir** خود اپ. SharedPreferences و داده سایر اپ‌ها حذف نمی‌شوند.
- هنگام فشار حافظه فقط تاریخچه نمونه‌های خود فرایند compact می‌شود. این یک «RAM boost کل دستگاه» نیست.
- ذخیره JSON از SAF و اشتراک متنی گزارش واقعی.
- تنظیمات در SharedPreferences و تلاش برای اجرا پس از boot. اگر Android 14/15 اجرای FGS را رد کند، Receiver خطا را می‌گیرد و اعلان باز کردن اپ می‌دهد؛ موفقیت جعلی گزارش نمی‌شود.

## محدودیت غیرقابل دور زدن

اپ غیرروت **نمی‌تواند** برنامه‌های دیگر را Force Stop کند، RAM آن‌ها را آزاد کند، Governor/فرکانس CPU را تغییر دهد، thermal throttling را خاموش کند یا RAM فیزیکی اضافه کند. بنابراین هیچ سورس صادقی نمی‌تواند «رفع قطعی لگ» را تضمین کند. این پروژه برای پایش، عیب‌یابی و دسترسی سریع به ابزار واقعی سیستم ساخته شده است. اگر روی تبلت نو حتی تایپ لگ دارد، Safe Mode، به‌روزرسانی One UI، آزاد کردن ۱۵–۲۰٪ فضا، بررسی برنامه ناشناس و گارانتی مهم‌اند.

## ساخت APK در Android Studio

1. Android Studio با JDK 17 و Android SDK 35 را نصب کنید.
2. پوشه پروژه را Open کنید و Sync را بزنید. IDE در صورت نیاز Gradle Wrapper را Generate می‌کند.
3. از منوی Build > Build App Bundle(s) / APK(s) > Build APK(s) استفاده کنید.
4. فایل در مسیر **app/build/outputs/apk/debug/app-debug.apk** ساخته می‌شود.

## ساخت با Agent AI / ترمینال

روی ماشینی که Android SDK 35، JDK 17 و Gradle 8.9 دارد:

    gradle :app:assembleDebug

یا اگر Gradle نصب است و می‌خواهید Wrapper هم ساخته شود:

    gradle wrapper --gradle-version 8.9
    ./gradlew :app:assembleDebug

نصب با ADB:

    adb install -r app/build/outputs/apk/debug/app-debug.apk

Debug APK با کلید debug امضا می‌شود و برای نصب شخصی مناسب است. برای انتشار Release باید keystore خودتان را بسازید و signingConfig اضافه کنید؛ هیچ کلید خصوصی در پروژه قرار نداده‌ایم.

## ساخت بدون SDK روی سیستم خودتان

پروژه را در GitHub خصوصی قرار دهید و workflow موجود در **.github/workflows/build-apk.yml** را اجرا کنید. Gradle و SDK روی runner نصب/استفاده می‌شود و APK به عنوان artifact با نام **RamRah-debug-apk** خروجی می‌گیرد.

## راه‌اندازی روی تبلت

1. APK را نصب و برنامه را باز کنید؛ مجوز Notification را بدهید و «شروع پایش مستمر» را بزنید.
2. برای پایداری بیشتر سرویس، در Battery background restrictions برنامه را Unrestricted کنید. این کار مصرف باتری را ممکن است بیشتر کند و اجباری نیست.
3. برای فهرست ۲۴ ساعت، Usage Access را فقط به همین برنامه بدهید.
4. Device Care سامسونگ را باز و Optimize now را خودتان اجرا کنید. اپ ما این کار را پنهانی یا خودکار ادعا نمی‌کند.
5. اگر لگ هنگام تایپ است، Safe Mode و Samsung Keyboard پیش‌فرض را آزمایش کنید. در دستگاه نو، مشکل ممتد را با گارانتی پیگیری کنید.

## حریم خصوصی و فروشگاه

هیچ مجوز اینترنت، Accessibility، Device Admin، QUERY_ALL_PACKAGES یا کلیپ‌بورد وجود ندارد. **specialUse FGS** و Usage Access برای انتشار Google Play نیازمند اعلام/توجیه سیاستی هستند؛ خروجی debug برای sideload شخصی است، نه تضمین پذیرش فروشگاه.
