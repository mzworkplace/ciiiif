# آزاد نقشه (AzadMap) — نقشه آزاد با VPN داخلی

یک اپلیکیشن اندروید **مستقل** با نقشه OpenStreetMap و موتور VPN ضد فیلتر داخلی که به‌صورت **یک فایل APK واحد** نصب می‌شود.

> این برنامه، Waze نیست؛ Waze متن‌باز نیست و امضای رسمی دارد، بنابراین امکان تغییر آن و افزودن VPN به خودِ آن وجود ندارد. آزاد نقشه یک جایگزین آزاد با قابلیت‌های نقشه، جستجو و مسیریابی است که ترافیکش از تونل VPN خودِ برنامه عبور می‌کند.

---

## ساختار فنی

|_section|
|---|
| نقشه و مسیریابی | WebView + Leaflet 1.9.4 + OpenStreetMap (Carto / OSM / Esri) + Nominatim + OSRM — مجوز BSD-2 / ODbL |
| هسته VPN | **sing-box / libbox v1.15.0-beta.8** (TUN با gVisor، VLESS، VMess، Trojan، Shadowsocks، WireGuard، Hysteria2، TUIC، REALITY، uTLS، TLS Fragment، DoH) — مجوز MIT |
| ضد فیلتر | WARP رایگان Cloudflare (ثبت هویت X25519 روی دستگاه) یا کانفیگ / لینک اشتراک خودتان |
| معماری و الهام | مسیریابی چندموتوره با الهام از **mlmvpn** — مجوز GPL-3.0 (ذکر منبع) |

هیچ سرور، کلید یا کانفیگ مخفی‌ای در APK وجود ندارد. همه اتصال‌ها یا از WARP شخصی خودتان یا از کانفیگ خودتان استفاده می‌کنند.

---

## نحوه ساخت APK

ساخت در **GitHub Actions** انجام می‌شود (راه‌اندازی JDK 17 + Android SDK 36 + NDK r28 + Go 1.27.5 + Kotlinc + Gradle 8.11.1 و کامپایل `libbox.aar` از سورس sing-box):

1. همین مخزن را به GitHub پوش کنید (روی شاخه فعلی).
2. به تب **Actions** → کارجریان **«Build AzadMap VPN APK»** بروید و **Run workflow** را بزنید
   (یا با پوش به مسیر `android/**` به‌طور خودکار اجرا می‌شود).
3. پس از پایان (~۱۰–۲۰ دقیقه):
   - فایل `azadmap-vpn-release.apk` را از **Artifacts** دریافت کنید، یا
   - از صفحه **Releases** (رلیز `latest`) لینک مستقیم APK را بگیرید.
4. APK با کلید امضای موقتی تولیدشده در CI امضا شده و قابل نصب است (مجوز «نصب از منابع ناشناس» را یک بار تأیید کنید).

### ساخت محلی (اختیاری)

به Android Studio (SDK 36, Build Tools 35.0.0, NDK r28)، JDK 17، Go 1.27.5 و Kotlinc نیاز دارید:

```bash
git clone --depth 1 --branch v1.15.0-beta.8 https://github.com/SagerNet/sing-box.git /tmp/sing-box
cd /tmp/sing-box
make lib_android TARGET=android/arm64 OUT=dist/arm64 VERSION=1.15.0-beta.8
make lib_android TARGET=android/arm   OUT=dist/arm   VERSION=1.15.0-beta.8
go run ./cmd/internal/merge_aar -output "$OLDPWD/android/app/libs/libbox.aar" dist/*/libbox.aar
cd "$OLDPWD/android" && gradle assembleRelease
```

---

## نحوه استفاده

1. برنامه را باز کنید، مجوز GPS را تأیید کنید و روی `⚙` → **«WARP سریع (Cloudflare رایگان)»** بزنید.
   - یک جفت کلید X25519 روی گوشی ساخته می‌شود و از طریق API عمومی Cloudflare یک هویت WARP ثبت می‌شود؛ سپس تونل WireGuard برقرار می‌شود.
2. یا **«وارد کردن کانفیگ / لینک اشتراک»** را انتخاب کنید و یکی از این‌ها را بچسبانید:
   `vless://` · `trojan://` · `vmess://` · `ss://` · `hy2://` · `tuic://` یا JSON کامل **sing-box**.
   - گزینهٔ «ضد فیلتر پیشرفته (uTLS + TLS Fragment)» به‌طور پیش‌فرض روشن است.
   - گزینهٔ «مسیر مستقیم برای سایت‌های داخلی ایران» ترافیک داخل کشور را مستقیم ارسال می‌کند.
3. اندروید یک بار مجوز اتصال VPN می‌پرسد → **Allow**.
4. دکمهٔ **«روشن کردن VPN»** را بزنید؛ سپس مقصد را جستجو کنید، مسیر را انتخاب و «شروع مسیریابی» را بزنید.
   تمام درخواست‌های نقشه (دریافت کاشی‌ها، جستجو، مسیریابی) از تونل عبور می‌کنند.

**تست اتصال** در منوی تنظیمات، وضعیت و تأخیر Cloudflare / OSM / Google را نشان می‌دهد.

---

## نکات و محدودیت‌ها

- بدون کانفیگ یا WARP، VPN روشن نمی‌شود (هنگام اولین اتصال، منوی تنظیمات باز می‌شود).
- WARP به در دسترس بودن `api.cloudflareclient.com` وابسته است؛ در صورت مسدود بودن آن، از کانفیگ شخصی (VLESS/REALITY/Trojan/...) داخل برنامه استفاده کنید.
- سرورهای عمومی OSRM/Nominatim گاهی محدودیت نرخ دارند؛ نمایش نقشه به اینترنت نیاز دارد ولی کاشی‌های بارگذاری‌شده در حافظهٔ موقت نگه داشته می‌شوند.
- استفاده از ابزارهای دورزدن فیلتر در برخی کشورها مشمول محدودیت قانونی است؛ مسئولیت استفاده بر عهده کاربر است.

## ذکر منبع (Attribution)

- **sing-box / libbox** — SagerNet، مجوز MIT: https://github.com/SagerNet/sing-box
- **Leaflet** — مجوز BSD-2-Clause: https://leafletjs.com
- **OpenStreetMap** — مجوز ODbL: https://www.openstreetmap.org/copyright
- **MLM VPN** — mlmvpn، مجوز GPL-3.0 به همراه بند ذکر منبع: https://github.com/mlmvpn/mlmvpn_android (الهام معماری چندموتوره و مسیریابی تطبیقی)
