# Windows용 MuseDive 설정 중계

[English](README.md)

[mac-relay](../mac-relay/README.md)를 Windows로 옮긴 것입니다. Mac 없이도 한 안드로이드 폰 안의 MuseDive와 Muse를
페어링할 수 있습니다. PC는 처음 등록할 때 한 번만 필요합니다. 등록이 끝나면 MuseDive가 인터넷으로 Muse와 직접
통신하므로 PC, USB 케이블, 블루투스는 더 이상 쓰이지 않습니다.

## 동작 방식

Muse는 가젯을 블루투스 LE로 등록하는데, 폰은 자기 자신이 내보내는 블루투스 신호에 연결할 수 없습니다. 그래서 이
중계 프로그램이 PC의 블루투스를 빌려 줍니다. PC가 MuseDive 설정 서비스를 블루투스로 내보내고, Muse가 보내는 패킷을
임시 ADB 포워드를 통해 폰의 MuseDive로 그대로 전달합니다(반대 방향도 같음). 중계는 패킷을 옮기기만 합니다. SDK
토큰, 페어링 키, Muse 계정 정보는 모두 폰에 남고, 페어링 파일도 만들지 않습니다.

## 준비물

- Windows 10 버전 2004 이상 또는 Windows 11
- 블루투스 LE "주변기기(peripheral)" 역할을 지원하는 블루투스 장치. PowerShell에서 확인합니다.

  ```powershell
  Add-Type -AssemblyName System.Runtime.WindowsRuntime
  $op = [Windows.Devices.Bluetooth.BluetoothAdapter,Windows.Devices.Bluetooth,ContentType=WindowsRuntime]::GetDefaultAsync()
  $task = ([System.WindowsRuntimeSystemExtensions].GetMethods() | ? { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0].MakeGenericMethod([Windows.Devices.Bluetooth.BluetoothAdapter]).Invoke($null, @($op))
  $task.Result.IsPeripheralRoleSupported   # True여야 함
  ```

- [.NET 8 SDK](https://dotnet.microsoft.com/download) 이상 (`dotnet --list-sdks`로 확인)
- [Android SDK Platform Tools](https://developer.android.com/tools/releases/platform-tools) (`adb`). 스크립트는
  `PATH`, `ANDROID_HOME`, `ANDROID_SDK_ROOT`, `%LOCALAPPDATA%\Android\Sdk` 순서로 찾습니다.
- 폰에 MuseDive를 설치하고, 앱 안의 설정을 **Pair with Muse** 단계까지 마친 상태
- 같은 폰에 Muse 앱을 설치하고 로그인한 뒤 **설정 › 기기 › 커뮤니티 기기 허용**을 켠 상태
- [Muse Gadgets](https://gadgets.muse.ai/settings/sdk-tokens)에서 발급한 SDK 토큰. **폰에서 발급**하면 토큰이
  폰 클립보드로 바로 들어가 PC를 거치지 않습니다.

## 설정 순서

### 1. 폰 연결

개발자 옵션에서 USB 디버깅을 켜고, USB로 연결한 뒤 이 PC를 허용합니다.

### 2. 중계 실행

파일 탐색기에서 `windows-relay\start.cmd`를 더블클릭하거나, 프로젝트 최상위 폴더에서 PowerShell로 실행합니다.

```powershell
powershell -ExecutionPolicy Bypass -File windows-relay\start.ps1
```

나머지는 스크립트가 처리합니다.

- `adb`와 .NET SDK가 설치돼 있는지 확인하고, 없으면 설치 링크를 알려 줍니다.
- 연결된 폰을 자동으로 고릅니다. 여러 대가 연결됐을 때만 묻습니다(`ANDROID_SERIAL`을 지정하면 그 폰을 씀).
- 중계 프로그램을 빌드합니다.
- **블루투스 이름을 검사합니다.** Muse는 블루투스 이름이 `MuseGadget`으로 시작하는 가젯만 목록에 보여 줍니다.
  Windows는 앱이 광고 이름을 정하지 못하게 막고 항상 블루투스 장치 이름(기본값은 컴퓨터 이름)을 씁니다. 이름이
  맞지 않으면 `bt-name.ps1`을 실행할지 묻습니다. 이 스크립트는 컴퓨터 이름은 그대로 두고 블루투스 장치에만
  `MuseGadget-win`이라는 이름을 붙입니다. Windows가 관리자 권한을 묻습니다. 그다음 **Windows를 재부팅**하고(블루투스
  장치는 시작할 때만 이름을 읽음) 중계를 다시 실행합니다.
- 기다리는 동안 폰 화면이 꺼지지 않게 하고(폰이 잠기면 설정이 멈춤), 끝나면 원래 설정으로 되돌립니다.
- ADB 포워드를 열고 MuseDive를 최대 5분 동안 기다립니다. Windows가 블루투스 광고를 시작하지 못하면 블루투스를 한 번
  껐다 켜고 다시 시도합니다.

SDK 토큰은 터미널에 입력하지 않습니다.

### 3. 폰 준비

MuseDive 설정을 **Pair with Muse** 단계까지 마치고, Muse에서 **설정 › 기기 › 커뮤니티 기기 허용**을 켭니다. SDK
토큰은 폰에서 발급하거나 복사합니다.

### 4. 폰에서 페어링

1. 폰에서 SDK 토큰을 복사한 뒤 MuseDive에서 **Pair with Muse › Use Muse on this phone › Paste and start**를
   누릅니다.
2. MuseDive가 Muse에서 기기를 추가하라고 안내하면 **Muse › 설정 › 기기**에서 **MuseGadget-win**(스크립트가 보여 준
   이름)을 추가합니다. MuseDive 안내 문구에는 `MG-mac`이라고 나오는데, Mac 중계 기준으로 쓰인 문구입니다. Wi-Fi를
   물으면 **Use current connection**을 고릅니다.
3. MuseDive로 돌아옵니다. "Muse와 페어링했습니다"와 확인한 VM이 표시되고, 중계 프로그램은 종료 코드 0으로 끝납니다.
4. MuseDive의 남은 단계를 마치고 **Start**를 누릅니다. 알림에 "Ready — Muse can use this phone"이 뜹니다.

### 5. 정리

- USB를 뽑고, 이번 설정 때문에 켰던 USB 디버깅을 끕니다.
- 페어링에 성공하면 스크립트가 블루투스 이름을 되돌릴지 묻습니다. 다음 재부팅 때 적용됩니다. 나중에 하려면 관리자
  권한 PowerShell에서 아래 명령을 실행하고 Windows를 재부팅합니다.

  ```powershell
  powershell -ExecutionPolicy Bypass -File windows-relay\bt-name.ps1 -Restore
  ```

## 보안 주의사항

- **사람이 없는 곳에서 페어링하세요.** 커뮤니티 페어링 방식은 처음 연결해 온 블루투스 기기를 믿습니다. 모르는
  기기가 끼어들었거나 직접 시작한 페어링이 아니면 MuseDive에서 바로 취소하세요.
- **커뮤니티 가젯은 Meta의 검증 없이 내 Muse 에이전트 전체에 접근할 수 있습니다.** Muse의 "커뮤니티 기기 허용"
  설명에도 같은 경고가 있습니다. 계속하기 전에 MuseDive가 보여 주는 VM 이름을 확인하세요.
- **SDK 토큰은 폰 밖으로 꺼내지 마세요.** 터미널, 채팅, 파일에 붙여 넣지 마세요. 중계 프로그램은 토큰을 요구하지
  않습니다.
- 중계 프로그램은 연결 기기를 하나만 받고, 포워드된 로컬(loopback) 포트로만 통신합니다. MuseDive도 ADB 셸 사용자의
  연결만 받으므로 폰의 다른 앱이 중계 프로그램인 척할 수 없습니다.
- 중계 프로그램이 끝나면 ADB 포워드를 지우고, 5분이 지나면 스스로 종료합니다.

## 문제 해결

| 증상 | 원인과 해결 |
|---|---|
| 블루투스 이름이 `MuseGadget`으로 시작하지 않는다는 안내 | 이름 변경에 동의하고(또는 관리자 권한으로 `bt-name.ps1` 실행) Windows를 재부팅한 뒤 다시 실행합니다. |
| "Turning Bluetooth off and on" 메시지 | 블루투스 장치를 재시작한 뒤 Windows가 광고를 못 하는 경우가 있습니다. 중계가 스스로 복구합니다. |
| "Cannot advertise"로 종료 | 자동 복구가 실패했습니다. Windows 설정에서 블루투스를 껐다 켜거나 재부팅한 뒤 다시 시도합니다. |
| Muse에서 기기를 찾을 수 없다고 나옴 | 이름이 아직 `MuseGadget`으로 시작하지 않거나(위 참고), 커뮤니티 기기 허용이 꺼져 있습니다. |
| MuseDive가 "Mac 중계를 기다리는 중"에서 멈춤 | 중계 프로그램이 실행 중이 아닙니다. MuseDive에서 취소하고, 중계를 실행한 뒤 다시 Paste and start를 누릅니다. |
| MuseDive에 "중계가 끊겼거나 시간이 초과됐습니다"가 나옴 | 중계를 다시 실행하고, 다시 시도를 누른 뒤 토큰을 다시 복사해 Paste and start를 누릅니다. |
| 블루투스 이름을 바꿀 때 "재부팅 보류" 메시지 | 정상입니다. Windows를 재부팅합니다. |

## Mac 중계와 다른 점

- 광고 이름이 `MG-mac`이 아니라 블루투스 장치 이름(1단계)입니다. Muse의 제조사 표시(`0xFFFF: 00`)도 함께
  광고하며, `-NoMfg`를 주면 빼고 광고합니다.
- Muse가 구독한 뒤에도 광고를 멈추지 않습니다. Windows에서는 `GattServiceProvider.StopAdvertising`이 서비스까지
  지워서, Muse가 막 연 연결이 끊기기 때문입니다.
- 쓰기 요청은 들어오는 대로 전달합니다. Muse는 메시지를 최대 160바이트 패킷으로 나눠 보내므로, 오프셋이 있는 긴
  쓰기는 거부합니다.

## 시험 환경

Windows 11 Pro 23H2(Intel Wireless Bluetooth), .NET SDK 10, 삼성 갤럭시 A20e(안드로이드 11), MuseDive 0.1.0,
Muse 안드로이드 앱 21.0.0.12.138에서 시험했습니다. 페어링 뒤 Muse가 MuseDive를 통해 화면 읽기, 설정 앱 열기,
디스플레이 메뉴 이동, 삼성 노트 한글 입력을 해냈습니다.
