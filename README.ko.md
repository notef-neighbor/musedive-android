# MuseDive for Android

[English](README.md) · [日本語](README.ja.md)

Muse에게 말을 걸면 Muse가 안드로이드 폰을 대신 조작합니다. MuseDive는 폰을 내 Muse에 가젯("MuseDive Android")으로
등록하고, Muse가 보내는 `phone.*` 명령을 안드로이드 접근성 서비스로 실행합니다. 화면의 글자를 읽고, 탭하고,
스와이프하고, 글자를 입력하고(일본어·한국어·이모지 포함), 앱을 엽니다.

**[GitHub Releases에서 MuseDive for Android 받기](https://github.com/notef-neighbor/musedive-android/releases)** · [설계](docs/DESIGN.md) · [도구](docs/API-REFERENCE.md)

이 프로젝트는 Meta와 관계없는 커뮤니티 프로젝트이며, 본인의 Muse 계정이 필요합니다. ESP32 보드는 필요 없습니다.
같은 폰에서 쓰는 방법 중 검증된 것은 Mac과 USB를 한 번 쓰는 방법입니다. Mac 없이 페어링한 커뮤니티 사례는 아래를
참고하세요. [Muse와 페어링](#muse와-페어링)을 참고하세요. 앱은 개발 중입니다. 민감한 작업을 맡기기 전에는 현재
화면을 확인하세요.

**개인정보.** 요청이 있을 때 화면 내용, 스크린샷, 음성 입력이 Meta 서버의 내 Muse로 전송될 수 있습니다. 마지막으로
올린 화면 이미지는 새 이미지로 바뀔 때까지 Muse에 남습니다. 민감한 앱은 **자세히(Details)** 화면에서 제외하세요.
제어를 멈추려면 알림에서 **일시정지**를 누르거나 안드로이드 접근성 설정에서 MuseDive를 끄세요. 페어링 파일과 SDK
토큰은 남에게 보여 주지 마세요.

## 소스에서 빌드하기

움직이는 아바타를 쓰려면 Android NDK 27.2.12479018을 설치하고 [avatar](avatar/README.md)를 참고하세요. 디버그
APK와 배포 APK는 서명 키가 다릅니다. 서로 바꾸려면 새로 설치하고 다시 페어링해야 합니다.

필요한 것: JDK 17 이상(`JAVA_HOME` 설정 또는 `PATH`에 `java`), android-36 플랫폼이 들어 있는 Android SDK
(`local.properties`에 `sdk.dir=…` 또는 `ANDROID_HOME`).

```sh
./gradlew test assembleDebug
```

APK는 `app/build/outputs/apk/debug/app-debug.apk`에 만들어집니다. 래퍼가 고정된 Gradle 버전을 내려받고, 의존성
버전은 `gradle/libs.versions.toml`에 고정돼 있습니다.

## 설치

서명된 빌드는 Releases에서 APK를 받아 SHA-256을 릴리스의 체크섬과 비교한 뒤 폰에서 APK를 열어 설치합니다. 아래
디버그 설치 방법은 개발자용입니다.

안드로이드 8.0(API 26) 이상이 필요합니다. Muse용 스크린샷은 안드로이드 11 이상, 키보드와 무관한 입력 방식은
안드로이드 13 이상에서 동작합니다.

- USB 케이블과 개발자 옵션을 켠 상태에서: `adb install -r app/build/outputs/apk/debug/app-debug.apk`
- 또는 APK를 폰에 복사해서 엽니다(묻는 경우 파일 관리자에 "출처를 알 수 없는 앱 설치"를 허용).

안드로이드 13 이상에서는 Google Play 밖에서 설치한 앱이 접근성 서비스를 켜려면 먼저 허용이 필요합니다.
설정 › 애플리케이션 › MuseDive › ⋮ › **제한된 설정 허용**. 설정 화면의 해당 단계에서도 안내합니다.

## 앱 안에서 설정하기

1. **환영**.
2. **MuseDive가 읽는 것과 그 이유**: 읽고 **동의**를 누릅니다(그 전에는 아무것도 켜지지 않습니다).
3. **접근성**: 설정 › 접근성에서 MuseDive를 켭니다.
4. **마이크**와 5. **알림**: 둘 다 허용합니다.
6. **백그라운드에서 계속 실행**: MuseDive를 "최적화 안 함" 또는 "제한 없음"으로 바꿉니다.
7. **Muse와 페어링** (다음 절).
8. **Muse 아바타**. Muse를 탭하면 말하고, 길게 누르면 연결은 유지한 채 숨깁니다. 양쪽 끝으로 끌면 얼굴만 남고,
   얼굴을 탭하면 돌아옵니다. 빠른 설정의 **MUSE** 타일과 홈 화면 스위치로 마이크를 켜지 않고 Muse를 보이거나
   숨길 수 있습니다. 알림, 접근성 바로가기(선택), 디지털 어시스턴트로도 말을 걸 수 있습니다.
9. **시작**: 연결이 시작되고 계속 유지됩니다. 알림에 상태와 **말하기**, **일시정지**, **종료** 버튼이 보입니다
   (Muse가 작업하는 동안에는 **중지**도 보입니다).

말하기 버튼을 누르고 말하면 Muse가 폰을 조작합니다. 보고 있던 화면은 그대로 유지됩니다. Muse가 끝나면 마지막
답변이 담긴 "Muse" 알림이나 "Done ✓" 알림이 옵니다. **자세히(Details)** 화면에서는 각 설정 항목, 페어링, 최근
명령(이름, 결과, 걸린 시간. 화면 글자는 절대 기록하지 않음), MuseDive가 절대 읽거나 건드리지 않을 앱 목록을 볼 수
있습니다.

새 음성 요청은 이 설치본 전용의 Muse 보조 채팅 하나에 모입니다. 앱을 다시 시작하거나 다시 연결해도 같은 채팅을
씁니다. 앱 데이터를 지우거나 다시 설치하면 새 채팅이 시작됩니다. 기존 메인 채팅의 메시지는 그대로 남습니다.

**PayPay** — MuseDive가 PayPay 화면을 감지하면 스스로 접근성 서비스를 끄고 연결을 멈춥니다. PayPay에 여전히 제한
표시가 나오면 PayPay를 다시 여세요. 결제가 끝나면 알림을 누르거나 설정 › 접근성 › MuseDive에서 다시 켜세요.

## Muse와 페어링

**이 폰의 Muse와 페어링.** 처음 설정할 때 폰을 신뢰할 수 있는 Mac에 USB로 연결합니다. 페어링 파일을 옮기지 않고
이 폰의 Muse로 등록하려면 [Mac 중계 설명서](mac-relay/README.md)를 따르세요. Mac이 없으면 블루투스 LE 주변기기
역할을 지원하는 Windows PC에서 [Windows 중계](windows-relay/README.ko.md)를 쓸 수 있습니다.

### Mac이 없으면? Muse에게 먼저 물어보기 (고급)

한 사용자가 Muse에게 SSH와 Android Debug Bridge(ADB) 접근 권한을 주고 Mac 없이 페어링했다고 알려 왔습니다. 개발
측에서는 재현하지 못했고, 어떤 기기와 연결 방법, 명령을 썼는지 알 수 없습니다. 앱에 들어 있는 페어링 방식도 아니고,
폰만으로 되는 것이 확인된 방법도 아닙니다.

**권한을 주지 않은 상태로** 먼저 Muse에게 이렇게 물어보세요.

> Mac 없이 안드로이드의 MuseDive를 페어링하고 싶어. 먼저 필요한 기기와 권한, 각 명령이 하는 일, 접근 권한을 해제하는 방법을 설명해 줘. 내가 승인할 때까지 아무것도 바꾸지 마.

SSH와 ADB는 컴퓨터와 폰을 폭넓게 조작할 수 있는 권한입니다. 본인이 관리하는 기기만 쓰고, 단계마다 확인하세요.
디버깅 연결을 인터넷에 노출하지 말고, 개인 키, SDK 토큰, 페어링 파일을 채팅에 붙여 넣지 마세요. MuseDive에서 연결된
Muse를 확인하세요. 설정에 실패하더라도 임시로 준 SSH 접근을 해제하고, ADB 허용을 지우고, 켰던 디버깅을 끄세요.

### 페어링 파일

페어링 스크립트는 MuseDive for iPhone 저장소
[github.com/notef-neighbor/musedive-iphone](https://github.com/notef-neighbor/musedive-iphone)에 있습니다. 블루투스가
있는 Mac과 `swiftc`(Xcode 또는 Xcode Command Line Tools: `xcode-select --install`)가 필요합니다. 그 저장소를
복제한 폴더에서:

```sh
git clone https://github.com/notef-neighbor/musedive-iphone.git && cd musedive-iphone
bash Scripts/muse-pair.sh --token-file /path/to/sdk-token --out ~/muse-pairing-android.json
```

스크립트가 요청하면 Muse 앱에서 가젯을 추가하고, 만들어진 파일을 폰으로 복사한 뒤(예:
`adb push ~/muse-pairing-android.json /sdcard/Download/`) **Muse와 페어링 › 페어링 파일 선택**에서 고릅니다.
MuseDive는 파일을 Muse로 확인하고, Android Keystore로 암호화해 보관한 뒤 복사본을 지울지 묻습니다. 이 폰에는 새
파일을 쓰세요. 아이폰의 파일을 다시 쓰면 두 폰이 서로를 Muse에서 계속 밀어냅니다. 이 파일에는 Muse 토큰이
들어 있으므로 커밋하거나 공유하지 마세요.

**블루투스(구현됨, 시험 안 됨).** Muse 앱이 다른 폰이나 태블릿에서 실행될 때: Muse SDK 토큰을 붙여 넣고
**블루투스 페어링 시작**을 누른 뒤, 다른 기기의 Muse 앱에서 가젯을 추가합니다.

## 테스트

```sh
./gradlew test                       # JVM에서 프로토콜, 명령, 계획, 신호음 테스트
ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest   # 에뮬레이터에서 (android-35 이미지)
```

계측 테스트는 접근성 서비스를 스스로 켜고 디버그 전용 테스트 화면을 조작합니다. 글자와 위치 읽기, 비밀번호 칸,
탭, 일본어와 이모지 입력, Enter, 스와이프, 키, 스크린샷, 계획, 앱 열기, 홈을 시험합니다. 접근성 설정을 바꾸므로
본인 폰이 아닌 에뮬레이터에서 실행하세요.

## 구조

[docs/STRUCTURE.md](docs/STRUCTURE.md)를 참고하세요.

## 라이선스

Apache License 2.0 ([LICENSE](LICENSE)). 일부는 Meta의 Muse Gadget SDK를 옮겨 온 것입니다.
[NOTICE](NOTICE)와 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)를 참고하세요.

이 문서는 영어 [README.md](README.md)를 옮긴 것입니다. 내용이 다르면 영어 문서를 따르세요.
