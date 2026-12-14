# AL-BARQ NET – Hotspot Simulator

محاكي أندرويد لقوالب MikroTik Hotspot. يستورد مجلد القالب أو ملف ZIP، ثم يشغله داخل Android WebView على خادم HTTP محلي داخل الجهاز.

## وظائف الإصدار الأول

- استيراد مجلد من الهاتف أو ملف ZIP.
- تشغيل ملفات HTML وCSS وJavaScript والصور من القالب.
- محاكاة المسارات `/login` و`/status` و`/logout` مع GET وPOST.
- معالجة مجموعة أولية من متغيرات MikroTik وشروط `$(if ...)` و`$(else)` و`$(endif)`.
- بطاقات تجريبية للنجاح والخطأ وانتهاء الصلاحية وانتهاء الرصيد.
- عرض حالة الجلسة التجريبية والوقت وحركة البيانات.

## بطاقات الاختبار

| الحالة | اسم المستخدم | كلمة المرور |
|---|---|---|
| صحيحة | `BARQ-1001` | `1234` |
| صحيحة ثانية | `BARQ-2026` | `2026` |
| كلمة مرور خاطئة | `BARQ-1001` | `0000` |
| بطاقة منتهية | `EXPIRED-2000` | `2000` |
| رصيد منتهٍ | `TRAFFIC-3000` | `3000` |
| بطاقة غير موجودة | `NO-CARD-404` | `4040` |

## بناء Release

يتطلب Android SDK وJDK 17 وGradle 8.9. ينشئ GitHub Actions مهمة البناء تلقائياً عند الدفع إلى `main`.

من دون مفاتيح التوقيع ينتج البناء ملف Release غير موقّع. لإنتاج APK موقّع قابل للتثبيت والتحديث مستقبلاً:

1. أنشئ مفتاحاً على جهازك:
   ```bash
   keytool -genkeypair -v -keystore albarq-release.jks -alias albarq -keyalg RSA -keysize 2048 -validity 10000
   ```
2. حوّل ملف المفتاح إلى Base64:
   ```bash
   base64 -w 0 albarq-release.jks
   ```
3. من GitHub افتح **Settings → Secrets and variables → Actions** وأضف:
   - `ANDROID_KEYSTORE_BASE64`: النص الناتج من Base64.
   - `ANDROID_STORE_PASSWORD`: كلمة مرور ملف المفتاح.
   - `ANDROID_KEY_ALIAS`: `albarq`.
   - `ANDROID_KEY_PASSWORD`: كلمة مرور المفتاح.

لا ترفع ملف `albarq-release.jks` أو كلمات المرور إلى المستودع. بعد إعداد الأسرار، شغّل سير العمل **Android Release Build** من تبويب Actions أو ادفع تحديثاً إلى `main`. سيظهر APK في Artifact باسم `AL-BARQ-NET-Release-APK`. احتفظ بنسخة آمنة من ملف المفتاح؛ فالتحديثات المستقبلية يجب أن تستخدم المفتاح نفسه.

## حدود المحاكاة

هذه بيئة اختبار محلية وليست RouterOS أو RADIUS. البطاقات معرفة داخل محرك المحاكاة ولا تتحقق من صلاحيتها الحقيقية ولا تنشئ اتصال إنترنت فعلياً. قد تتطلب متغيرات MikroTik الخاصة أو CHAP أو السكربتات المعقدة معالجة إضافية لكل قالب.
