# RustPlay — مشغل فيديو أندرويد بنواة Rust و Media3 ExoPlayer

تطبيق مشغل فيديو حديث لنظام أندرويد يجمع بين سرعة وأمان لغة **Rust** (عبر JNI) وقوة محرك **Media3 ExoPlayer** المدعوم بتسريع العتاد (Hardware Acceleration).

## المميزات الرئيسية
- **تشغيل فيديو بتسريع العتاد**: دعم صيغ MP4، MKV، WebM، AVI وغيرها عبر Media3 ExoPlayer.
- **نواة Rust أصلية (`rust_core`)**:
  - **محلل ترويسات الفيديو الثنائية (Binary Header Analyzer)**: يفحص البايتات الأولى لملفات MP4/MOV وMKV/WebM وAVI وFLV وMPEG-TS وOGG وWMV لاستخراج نوع الحاوية، الـ Brand، حالة Fast-Start، وإشارات الصوت والفيديو.
  - **محرك ترجمة SRT متزامن**: قراءة ملفات `.srt` ومزامنتها لحظياً مع إمكانية تقديم وتأخير التوقيت (`±0.5s`).
  - **دوال تنسيق سريعة**: تنسيق المدة الزمنية وحجم الملفات مباشرة من Rust.
- **واجهة داكنة أنيقة**: مسح تلقائي لمكتبة الفيديوهات على الجهاز + فتح ملفات من أي مجلد + التحكم بسرعة التشغيل (`0.5x` إلى `2.0x`) + تدوير الشاشة.
- **بناء تلقائي عبر GitHub Actions**: يبني مكتبات Rust لكل المعماريات (`arm64-v8a`, `armeabi-v7a`, `x86_64`) ويُولّد ملف `APK` جاهز للتثبيت تلقائياً ويحتفظ به لمدة 30 يوماً.

## هيكل المشروع
```
RustPlay/
├── .github/workflows/build-apk.yml   # ملف البناء التلقائي لـ GitHub Actions
├── rust_core/                        # النواة المكتوبة بلغة Rust
│   ├── Cargo.toml
│   └── src/lib.rs                    # محلل الترويسات، قارئ SRT، وجسر JNI
├── app/                              # تطبيق الأندرويد (Kotlin + Media3)
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/com/rustplay/video/
│       │   ├── RustCore.kt           # واجهة الربط مع مكتبة Rust
│       │   ├── VideoItem.kt
│       │   ├── VideoAdapter.kt
│       │   ├── MainActivity.kt       # مكتبة الفيديوهات ومحلل الملفات
│       │   └── PlayerActivity.kt     # مشغل الفيديو + الترجمة + السرعة
│       └── res/                      # التصاميم والسمة الداكنة والأيقونات
├── build.gradle.kts
├── settings.gradle.kts
└── gradle.properties
```

## طريقة الرفع على GitHub واستخراج ملف APK
1. فك الضغط عن ملف `RustPlay.zip`.
2. أنشئ مستودعاً جديداً (New Repository) على GitHub باسم `RustPlay`.
3. ارفع **محتويات مجلد `RustPlay`** مباشرة إلى جذر المستودع (تأكد من وجود مجلد `.github` في الجذر).
   - عبر Git في الطرفية:
     ```bash
     cd RustPlay
     git init
     git add .
     git commit -m "Initial commit: RustPlay Android video player"
     git branch -M main
     git remote add origin https://github.com/<USERNAME>/RustPlay.git
     git push -u origin main
     ```
4. افتح تبويب **Actions** في مستودعك على GitHub، وانتظر انتهاء مهمة **Build RustPlay Android APK**.
5. بعد ظهور علامة الصح الخضراء، انزل إلى قسم **Artifacts** واضغط على **RustPlay-debug-apk** لتحميل ملف `app-debug.apk` وتثبيته على هاتفك.
