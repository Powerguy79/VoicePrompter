# 보이스 프롬프터 (Android)

발표자의 목소리를 실시간으로 인식해 읽는 위치에 맞춰 대본을 자동으로 스크롤하는 안드로이드 앱입니다.

## 구성
- `app/src/main/assets/index.html` — 화면과 스크롤 로직 (웹 버전과 같은 파일)
- `app/src/main/java/com/voiceprompter/MainActivity.java` — WebView + 안드로이드 음성 인식(SpeechRecognizer) 연결
- 안드로이드 WebView 안에서는 웹 음성 인식 API가 동작하지 않으므로, 네이티브 인식 결과를 `window.onNativeSpeech(text, isFinal)` 로 HTML에 넘깁니다.

## APK 만드는 법

### 방법 1. Android Studio
1. Android Studio 설치 → **Open** 으로 이 폴더(`VoicePrompter`)를 엽니다.
2. Gradle 동기화가 끝나면 휴대폰을 USB로 연결(개발자 옵션 → USB 디버깅 켜기)하고 ▶ Run.
3. APK 파일만 필요하면 **Build → Build App Bundle(s) / APK(s) → Build APK(s)**.
   결과: `app/build/outputs/apk/debug/app-debug.apk`

### 방법 2. GitHub Actions (PC에 아무것도 설치하지 않음)
1. GitHub에 새 저장소를 만들고 이 폴더 내용을 그대로 올립니다.
2. **Actions** 탭에서 `Build APK` 작업이 끝나길 기다립니다(약 3–5분).
3. 작업 화면 아래 **Artifacts → VoicePrompter-apk** 를 내려받아 압축을 풀면 `app-debug.apk` 가 있습니다.
4. 휴대폰에 옮겨 설치합니다(“출처를 알 수 없는 앱 설치” 허용 필요).

## 사용 팁
- 처음 시작할 때 마이크 권한을 허용하세요.
- 음성 인식은 기기의 Google 음성 인식 서비스를 사용합니다. Google 앱이 최신이어야 하고, 보통 인터넷이 필요합니다.
  (설정 → Google → 음성 → 오프라인 음성 인식에서 한국어를 내려받으면 오프라인에서도 동작할 수 있습니다.)
- **볼륨 버튼**: 아래 = 앞으로, 위 = 뒤로 (화면 터치 없이 위치 보정)
- 블루투스 발표 리모컨(PgUp/PgDn)도 동작합니다.
- 안드로이드 인식기는 문장마다 다시 시작되며 ‘띵’ 소리를 내는 기기가 있어, 인식 중에는 알림·시스템·미디어 소리를 음소거하고 정지하면 되돌립니다.
