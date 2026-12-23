# صراط — SIRAT

تطبيق أندرويد للقرآن الكريم والأذكار ومواقيت الصلاة والأذان، بواجهة عربية كاملة، بلا إعلانات، ويعمل بلا إنترنت بعد أول تشغيل.
An Android app for the Qur'an, adhkar, prayer times and adhan. Full Arabic interface, no ads, works offline after the first run.

- **اسم التطبيق / App name:** صراط
- **معرّف الحزمة / Package id:** `com.ebad.alrahman` (لم يتغيّر ولن يتغيّر — تغييره يقطع التحديث عن كل من ثبّت التطبيق)
- **الاسم على Google Play / Store title:** «صراط — القرآن والأذكار»
- **الإصدار الحالي / Current version:** 1.75 (versionCode 79)

## المحتوى / What is inside

- مصحف كامل بخط المصحف، مع تكبير الخط، وضع ليلي، وألوان صفحة مشتقّة من لون واحد يختاره المستخدم.
- أذكار الصباح والمساء وأذكار اليوم، وأحاديث وأدعية من مصادر مذكورة في شاشة «المصادر والتراخيص».
- مواقيت الصلاة حسب الموقع، وأذان بتسجيلات كاملة، وتنبيهات قبل الصلاة.
- تفسير السعدي، والرحيق المختوم، وفقه العبادات، والفتاوى، وقصص الأنبياء.
- كل النصوص والبيانات داخل التطبيق نفسه (assets)، ولا يحتاج حسابًا ولا تسجيل دخول.

## بنية الريبو / Repository layout

```
android/
  AndroidManifest.xml      مانيفست البناء (الأذونات، الاسم، الإصدار)
  java/                    كود أندرويد (MainActivity والجسور والخدمات)
  res/                     الموارد: الأيقونات، الخطوط، الأصوات (raw)، strings.xml
  libs/sherpa.jar          مكتبة تحويل النص لصوت (sherpa-onnx)
  jniLibs/                 مكتبات sherpa-onnx الأصلية (arm64-v8a, armeabi-v7a)
web/
  index.html               تطبيق الويب كاملًا في ملف واحد (الواجهة والمنطق والبيانات)
  assets/                  بقية الأصول: الخطوط، الخلفيات، الأصوات، بيانات الكتب
tools/
  build_apk.sh             بناء APK موقّع من هذا الريبو
```

## ما يستثنيه هذا الريبو / What this repository excludes

هذا ريبو **البناء العام**. المحتوى كله موجود فيه، بما فيه الكتب والخطوط، لأن البناء العام يشحنها فعلًا.

The one thing that is **not** here is the signing material: no keystore, no keystore password, nothing that would let anyone publish an update as the owner. Builds are signed with the owner's upload key, which lives outside this repository. See `tools/build_apk.sh` for where to point it.

لا يوجد في هذا الريبو مفاتيح خدمة ولا حساب ولا مزامنة: التطبيق لا يستخدم Supabase ولا أي خدمة تحتاج مفتاحًا. الخدمات الخارجية الوحيدة التي يتصل بها هي واجهات قرآن ومواقيت صلاة عامة بلا مفاتيح: `api.alquran.cloud`، `api.aladhan.com`، `api.quranpedia.net`، `cdn.islamic.network`، `everyayah.com`، `archive.org`.

There are no service keys, accounts or sync code in this repository. The app talks only to public, keyless Qur'an and prayer-time APIs (listed above). There is nothing to fill in.

## البناء / Build

المتطلبات / Requirements: JDK 17, Android SDK build-tools (`aapt2`, `d8`, `zipalign`, `apksigner`) and `android.jar` for API 36.

```bash
export ANDROID_JAR=/path/to/android-36/android.jar
export BUILD_TOOLS=/path/to/android-16        # فيه aapt2 و d8 و zipalign و apksigner
export KS=/path/to/your-upload-key.jks
export KS_PASS_FILE=/path/to/pass.txt
bash tools/build_apk.sh
```

السكربت بيعمل بالترتيب: تجميع الموارد (aapt2 compile) → ربطها مع المانيفست والأصول (aapt2 link) → تصريف الجافا (javac) → dex (d8) → ضمّ الـdex والمكتبات الأصلية → محاذاة (zipalign) → توقيع (apksigner). الناتج: `dist/sirat-1.75.apk`.

The script runs: aapt2 compile → aapt2 link → javac → d8 → zip dex + native libs → zipalign → apksigner. Output: `dist/sirat-1.75.apk`.

## الرخصة / Licence

© 2026 — جميع الحقوق محفوظة. الكود والمحتوى ملك صاحب التطبيق، ويُمنع إعادة النشر أو التوزيع أو الاستخدام التجاري بدون إذن كتابي. تفاصيل مكوّنات الطرف الثالث ورخصها في `NOTICE.md`.

© 2026 — All rights reserved. Code and content are the app owner's property; redistribution, republishing or commercial use requires written permission. Third-party components and their licences are listed in `NOTICE.md`.
