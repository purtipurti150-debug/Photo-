# VIJENDER APK BUILDER

**Android 15 के लिए ऑफलाइन-फर्स्ट ZIP-to-APK Build Workbench**  
Built with **Kotlin**, **Jetpack Compose**, **Material 3**, **Room**, **DataStore**, **WorkManager**, and **Android Storage Access Framework (SAF)**.

---

## मुख्य विशेषताएँ (Features)

1. **Hindi-first UI (English Technical Terms के साथ)**
   - **डैशबोर्ड (Dashboard)**: Engine readiness, RAM/Storage स्थिति, सक्रिय Build प्रगति, हालिया Build इतिहास।
   - **प्रोजेक्ट्स (Projects)**: सिस्टम SAF Picker से ZIP इंपोर्ट, सुरक्षित Extraction, Android Gradle प्रोजेक्ट पहचान, Gradle Wrapper सत्यापन, Offline Cache जाँच, सुरक्षा जोखिम चेतावनी।
   - **बिल्ड कॉन्फ़िगरेशन (Build Config)**: Debug / Release APK, Product Flavors, Runtime-only Keystore signing (Passwords डिस्क पर कभी सेव नहीं होते), `--offline`, Low-RAM (`4 GB` सुरक्षित) flags, अनिवार्य Script Consent।
   - **लाइव लॉग्स (Live Logs)**: `JetBrains Mono` टर्मिनल व्यू, लेवल फिल्टर (`STAGE`, `INFO`, `WARN`, `ERROR`, `SECURITY`), Copy/Export लॉग, Termux Status JSON Recovery/Sync।
   - **स्टोरेज मॉनिटर (Storage)**: वास्तविक `StatFs` फ्री स्पेस गेज, Temp-only Safe Cleanup (मूल ZIP और APK कभी डिलीट नहीं होते), 4 GB RAM सुझाव।
   - **सेटिंग्स (Settings)**: Termux पाथ कॉन्फ़िगरेशन, Theme (`Dark` / `Light` / `System`), न्यूनतम फ्री स्पेस सीमा, Gradle Max Heap, Setup Script Copy/Export।

2. **सुरक्षा और विश्वसनीयता (Security & Safety)**
   - **Zip-Slip & Zip-Bomb सुरक्षा**: `SafeZipExtractor` canonical path traversal, absolute paths, null bytes, compression ratio और file count सीमा की जाँच करता है।
   - **Untrusted Script Scanner**: `Runtime.getRuntime`, `ProcessBuilder`, `exec {}`, `curl/wget`, असुरक्षित `http://` URLs, और खतरनाक shell कमांड को चिह्नित करता है।
   - **No Root / No Broad Storage**: केवल Android SAF (`OpenDocument`, `CreateDocument`) का उपयोग होता है।
   - **Single Build Queue**: `Mutex` + `WorkManager.enqueueUniqueWork(..., ExistingWorkPolicy.KEEP)` ताकि 4 GB RAM डिवाइस सुरक्षित रहे।
   - **Recovery After Restart**: ऐप रीस्टार्ट पर अधूरे `RUNNING` जॉब्स स्वतः `INTERRUPTED` के रूप में रिकवर किए जाते हैं।

---

## ईमानदार Android Sandboxing नोट (Honest Technical Reality)

Android की सुरक्षा सीमाओं के कारण कोई भी सामान्य Android ऐप **JDK 17, Android SDK (`platforms`, `build-tools`, ARM64 `aapt2`), Gradle distribution, और cached Maven/Gradle dependencies** के बिना मनमाने Android प्रोजेक्ट को सीधे compile नहीं कर सकता।  

**VIJENDER APK BUILDER:**
- कभी भी नकली APK नहीं बनाता।
- चुपचाप बड़ी SDK/Gradle फाइलें डाउनलोड नहीं करता।
- Root access नहीं मांगता।
- **Termux** (`com.termux`) को explicitly configured लोकल Build Engine के रूप में जोड़ता है।

---

## पहली बार Termux Setup निर्देश (First-Time Setup)

1. अपने डिवाइस पर **Termux** (F-Droid या आधिकारिक GitHub release) इंस्टॉल करें।
2. कम से कम **3.5 GB से 5 GB** खाली स्टोरेज सुनिश्चित करें।
3. ऐप के **Setup गाइड** या **सेटिंग्स** से `vijender_setup.sh` कॉपी/एक्सपोर्ट करें।
4. Termux खोलकर अपनी समीक्षा के बाद स्क्रिप्ट चलाएं:
   ```bash
   pkg update -y
   pkg install -y openjdk-17 gradle unzip wget aapt2 git
   mkdir -p ~/.termux
   echo "allow-external-apps=true" >> ~/.termux/termux.properties
   ```
5. Termux को बंद करके दोबारा खोलें।
6. Google की आधिकारिक `commandlinetools-linux` ZIP डाउनलोड कर `~/android-sdk/cmdline-tools/latest` में रखें और `sdkmanager` से आवश्यक `platforms;android-35` व `build-tools;35.0.0` इंस्टॉल करें।
7. प्रत्येक प्रोजेक्ट की dependencies को एक बार online चलाकर `~/.gradle` में cache करें ताकि बाद में `--offline` builds तेज़ी से चलें।
8. **VIJENDER APK BUILDER** में जाकर **Settings** में Termux पाथ्स सेव करें और **RUN_COMMAND** अनुमति दें।

---

## Local Tests चलाना

```bash
./gradlew :app:testDebugUnitTest
```

शामिल टेस्ट:
- `BuildEngineUnitTest`: Zip-Slip blocking, Zip-Bomb limits, Gradle project inspection, security scanner, filename sanitizer।
- `ExampleRobolectricTest`: App configuration, Temp-only cleanup preserving original ZIPs/APKs, Termux Gradle command flags & status heartbeat parsing।
