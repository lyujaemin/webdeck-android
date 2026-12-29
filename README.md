# WebDeck — 안드로이드 웹앱 런처

여러 웹앱(URL)을 등록·관리하고, 주소창 없는 전체 화면 네이티브 앱처럼 바로 실행할 수 있는 Android(Kotlin + Jetpack Compose + WebView) 앱입니다.

## 주요 기능

- **웹앱 등록 및 관리**: URL 입력 시 자동 이름 제안 및 파비콘 로드, 테마 색상/이모지 설정, 인기 웹앱 빠른 프리셋 제공
- **안드로이드 홈 화면 바로가기 생성**: `ShortcutManagerCompat`을 통해 각 웹앱을 사이트 파비콘 기반 적응형(Adaptive) 아이콘으로 안드로이드 홈 화면에 직접 추가
- **주소창 없는 전체 화면 실행 & 뒤로가기 제스처**:
  - 상단 주소창 없는 깔끔한 앱 화면 + 앱별 몰입(전체 화면) 모드 및 데스크톱(PC) 모드
  - HTML5 전체 화면 동영상 지원
  - 시스템 뒤로가기 제스처로 웹 히스토리 탐색 → 두 번 눌러 종료
  - 우측 하단 반투명 미니 버튼으로 빠른 메뉴(새로고침, 첫 화면, PC 모드, 몰입 모드, 홈 화면 추가, 공유) 제공
- **파일 업로드·다운로드 지원**:
  - 다중 파일 선택 및 카메라 촬영 업로드(`onShowFileChooser` + `FileProvider`)
  - `http/https` 파일은 Android `DownloadManager`로 다운로드, `data:` 및 `blob:` 다운로드는 내장 JS 브릿지로 `Downloads` 폴더에 저장
- **카메라·마이크·위치 권한 지원**: 웹앱별 허용 토글 + 안드로이드 런타임 권한 요청 + 사이트(Origin)별 인앱 허용 확인 다이얼로그
- **당겨서 새로고침 & 오프라인/에러 화면**: 스크롤 최상단에서만 동작하는 `WebViewSwipeRefreshLayout`과 실시간 네트워크 감지 및 오프라인/오류 안내 UI

## 빌드 방법

```bash
# 단위 테스트 실행
./gradlew testDebugUnitTest

# 디버그 APK 빌드
./gradlew assembleDebug
```

빌드된 APK 경로: `app/build/outputs/apk/debug/app-debug.apk`
