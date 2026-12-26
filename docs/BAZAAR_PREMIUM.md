# اشتراک رخش ویژه با کافه‌بازار (حذف شد)

> **از نسخهٔ ۱.۱۱.۱ (`versionCode 43`) به بعد Poolakey و صورت‌حساب کافه‌بازار
> کامل از برنامه حذف شده‌اند.**

## چرا حذف شد؟

Poolakey موقع ادغام مانیفست، مجوز
`com.farsitel.bazaar.permission.PAY_THROUGH_BAZAAR` را به APK اضافه می‌کرد و
مایکت بیلد را به‌خاطر همین مجوز رد کرد. از آن‌جا که فروش اشتراک به‌صورت پیش‌فرض
خاموش بود و فقط روی کافه‌بازار معنا داشت، به‌جای نگه‌داشتن کتابخانه فقط برای
خاموش‌کردن قابلیت، کل مسیر اشتراک حذف شد:

- وابستگی `libs.poolakey` و مخزن JitPack از `app/build.gradle.kts`،
  `gradle/libs.versions.toml` و `settings.gradle.kts` رفت.
- `billing/SubscriptionManager.kt` و `ui/premium/PremiumScreen.kt` حذف شدند؛
  پرچم `Features.subscription` و `ENABLE_SUBSCRIPTION` هم برداشته شد.
- قوانین ProGuard مربوط به `ir.cafebazaar.poolakey.**` و
  `com.farsitel.bazaar.**` حذف شدند.
- برای اطمینان، `AndroidManifest.xml` همان مجوز را با `tools:node="remove"`
  از مانیفست نهایی کنار می‌گذارد؛ الان هیچ کدی هم نیست که آن را اضافه کند.
- فیلدهای اشتراک در `SettingsRepository` و Secrets مربوط به بازار در
  `.github/workflows/android.yml` حذف شدند.

## اگر بعداً صورت‌حساب لازم شد

- برای مایکت، SDK پرداخت مایکت را به‌صورت پلاگین جدا و پشت پرچم build اضافه کن؛
  حتماً بعد از ساخت APK فهرست مجوزهای مانیفست را با `aapt dump permissions`
  بررسی کن که مجوز اضافه‌ای از کتابخانه به APK نشت نکند.
- برای کافه‌بازار، اول در مانیفست همان مجوز را با `tools:node="remove"` حذف کن
  و فقط اگر مایکت آن را نمی‌پذیرد از یک بیلد جدا برای هر فروشگاه استفاده کن.
