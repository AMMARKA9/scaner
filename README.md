# SnapDoc

ماسح مستندات يعمل بدون إنترنت (Kotlin + Jetpack Compose).

## البناء عبر GitHub Actions
ارفع المشروع إلى الفرع `main`، ثم نزّل الملف `SnapDoc-release-apk` من تبويب Actions.

| الملف | لمن |
|---|---|
| `app-arm64-v8a-release.apk` | أغلب الهواتف الحديثة (الأنسب) |
| `app-armeabi-v7a-release.apk` | الهواتف القديمة 32 بت |
| `app-universal-release.apk` | يعمل على الجميع، وحجمه أكبر |

## مفتاح التوقيع (مهم)
أضف مرة واحدة في: Settings ← Secrets and variables ← Actions

- `KEYSTORE_BASE64`
- `STORE_PASSWORD`
- `KEY_PASSWORD`

بدونها يُنشأ مفتاح جديد في كل بناء، فلا يُثبَّت التحديث فوق النسخة القديمة.
لا ترفع ملف المفتاح نفسه إلى المستودع.
