# SKY S1 제미나이 호출 앱 (Android / Kotlin + Jetpack Compose)

브랜즈컴퍼니의 **스카이 핏 스마트 글라스 S1 (모델명: SG-S1)** 착용 상태에서 음성 키워드 또는 안경다리 터치 버튼으로 **Google Gemini**를 호출하는 Android 애플리케이션 프로젝트입니다.

## 하드웨어 조사 요약 (SG-S1)
- **제조/유통**: SKY(스카이) 브랜드를 운영하는 브랜즈컴퍼니(중국 제조, 2026년 10월 출시)
- **통신 규격**: 블루투스 6.0 오픈이어 오디오 글라스 (약 33g, IPX4, 재생 약 6시간 / 통화 약 5시간)
- **조작 방식**: 안경다리 터치패드(통화 수신/종료, 재생/정지, 음량/곡 변경, 원격 셔터, 스마트폰 음성비서 호출) 및 착용 감지(벗으면 60초 후 전원 꺼짐)
- **공식 SDK 여부**: 공개된 SG-S1 전용 Android SDK 없음 → 표준 **Bluetooth HFP/SCO(마이크) + AVRCP/MediaSession(터치 버튼)** 프로파일 기반으로 연동

## 주요 기능
1. **Bluetooth HFP/SCO 마이크 라우팅 (`SkyAudioRouter.kt`)**
   - Android 12+(API 31+): `AudioManager.setCommunicationDevice()` 사용
   - Android 8.0~11(API 26~30): `startBluetoothSco()` 폴백
   - 페어링 목록에서 `SKY`, `SG-S1`, `S1`, `FIT` 등 유사 이름 자동 추천
2. **Foreground 호출 대기 서비스 (`VoiceTriggerService.kt`)**
   - **음성 키워드 모드**: Android `SpeechRecognizer` 연속 대기 루프 (기본: `제미나이`, `헤이 제미나이`, `하이 제미나이`, `gemini`, `hey gemini`)
   - **안경 버튼 모드**: `MediaSession`으로 안경다리 터치(`KEYCODE_HEADSETHOOK` / `PLAY_PAUSE`) 신호 감지 (싱글탭 / 더블탭 선택 가능)
   - 호출 직전 SCO 마이크와 음성 인식을 먼저 해제하여 Gemini가 안경 마이크를 즉시 점유하도록 설계
3. **Gemini 3단계 호출 폴백 (`GeminiLauncher.kt`)**
   - 1순위: `ACTION_VOICE_COMMAND` (기본 디지털 어시스턴트를 Gemini로 설정한 경우 가장 자연스럽게 연결)
   - 2순위: `ACTION_ASSIST`
   - 3순위: `com.google.android.apps.bard` (Gemini 앱 직접 실행)
4. **마이크 라우팅 테스트**
   - 실시간 입력 레벨(dBFS) 측정으로 스카이 S1 마이크가 정상 수신 중인지 즉시 확인 가능

## 빌드 및 설치 방법
1. **Android Studio**(Ladybug 2024.2 이상 권장)에서 압축을 푼 `SkyS1GeminiVoice` 폴더를 엽니다.
2. Gradle Sync가 완료되면 상단에서 연결된 Android 스마트폰을 선택하고 **Run(▶)** 합니다.
3. (APK 직접 빌드 시) 터미널에서 아래 명령을 실행합니다.
   ```bash
   ./gradlew assembleDebug
   ```
   생성 경로: `app/build/outputs/apk/debug/app-debug.apk`
   *(참고: 본 ZIP에는 Gradle Wrapper JAR이 제외되어 있으므로 Android Studio에서 열면 자동 생성됩니다.)*

## 스마트폰 초기 설정
1. 스마트폰 블루투스 설정에서 **스카이 핏 S1**을 먼저 페어링·연결합니다.
2. 앱 실행 후 **권한 한 번에 요청**을 눌러 `근처 기기(블루투스)`, `마이크`, `알림` 권한을 허용합니다.
3. **기본 디지털 어시스턴트** 설정에서 **Google Gemini**를 기본 어시스턴트로 지정합니다.
4. 배터리 절전 정책으로 백그라운드가 끊기지 않도록 앱 정보 → 배터리 → **제한 없음**으로 설정하세요.

## 현실적인 OS / 하드웨어 한계
- **전용 저전력 웨이크워드 엔진 부재**: SG-S1에는 자체 Always-On AI 웨이크워드 칩/SDK가 없어, 앱은 Android `SpeechRecognizer`를 반복 실행해 키워드를 감지합니다. 장시간 사용 시 스마트폰 및 안경 배터리 소모가 늘 수 있으며, 안드로이드 일부 제조사(삼성/샤오미 등)에서 연속 호출 시 비프음이 날 수 있습니다.
- **안경 터치 버튼(더블탭) 권장**: 소음이 많거나 장시간 착용 시에는 **안경 버튼 모드** 또는 안경 자체의 음성비서 호출 제스처를 기본으로 두고 음성 키워드를 보조로 쓰는 구성이 가장 안정적입니다.
- **Android 14+ Foreground Service 제한**: 안드로이드는 백그라운드 마이크 사용 시 상단 알림 표시를 강제합니다.

## Android Studio 없이 APK 바로 만들기 (GitHub Actions 자동 빌드)
컴퓨터에 Android Studio를 설치하지 않아도 웹 브라우저만으로 설치 파일(`app-debug.apk`)을 받을 수 있습니다.

1. GitHub(https://github.com)에 새 저장소(Repository)를 만듭니다 (비공개/공개 모두 가능).
2. 이 압축 파일을 푼 내용물(`app/`, `gradle/`, `build.gradle.kts`, `settings.gradle.kts`, `.github/workflows/build-apk.yml` 등)을 저장소 루트에 업로드합니다.
   - 웹 업로드 시 숨김 폴더(`.github`)가 안 보이면 터미널에서 `git push` 하거나 GitHub 웹의 **Add file → Create new file**에서 경로를 `.github/workflows/build-apk.yml`로 붙여 넣어 생성하세요.
3. 저장소 상단의 **Actions** 탭 → **Build Android Debug APK** → **Run workflow**를 클릭합니다.
4. 약 3~5분 후 빌드가 끝나면 하단 **Artifacts**에서 `SkyS1GeminiVoice-debug-apk`를 내려받아 압축을 풀고 스마트폰에 `app-debug.apk`를 설치합니다.
   *(설치 시 "출처를 알 수 없는 앱 설치 허용"을 켜주세요.)*
