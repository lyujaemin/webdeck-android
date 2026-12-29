# WebDeck v2.0 — 안드로이드 로컬 웹앱 실행기

**PC나 Node.js 서버 없이** 프론트엔드 웹앱(ZIP 압축파일, `dist/` 빌드 폴더, 단일 HTML 파일, 그리고 **Vite · React · TypeScript 소스 프로젝트 ZIP**)을 안드로이드 기기에서 바로 불러와 네이티브 앱처럼 실행할 수 있는 Android(Kotlin + Jetpack Compose + WebView) 앱입니다.

## 주요 기능

- **다양한 로컬 웹앱 가져오기**
  - **ZIP 파일 가져오기 (`.zip`)**:
    - `dist/` · `build/` · `out/` 빌드 산출물이나 정적 HTML/CSS/JS ZIP은 **즉시 100% 오프라인 실행**
    - `package.json` + `src/main.tsx` 형태의 **Vite / React / TypeScript 소스 프로젝트 ZIP**은 앱 내장 **온디바이스 번들러(`esbuild-wasm`)**가 기기 내부에서 자동 번들링(`bundle.js`, `bundle.css`, `package.json` 기반 ESM `importmap`, Tailwind CSS v3/v4 지원) 후 즉시 실행
  - **폴더 가져오기**: 압축이 풀린 프로젝트 폴더를 안드로이드 파일 선택기(SAF)로 직접 가져오기 (`node_modules`, `.git` 자동 제외)
  - **단일 HTML 가져오기 (`.html`)**: 단일 HTML 웹앱 파일 1탭 실행
  - **원격 URL 웹앱**: 필요 시 일반 웹 URL도 함께 등록·실행 가능
- **앱별 독립 가상 HTTPS 실행 환경 (`https://<app-id>.webdeck.local/`)**
  - ES 모듈(`<script type="module">`), 루트 상대 경로(`/assets/...`), SPA 히스토리 라우팅 완벽 지원
  - 앱마다 독립된 `localStorage` · `IndexedDB` 저장소 유지 (데이터 충돌 없음)
- **JSON 내보내기 / 불러오기 및 파일 업로드·다운로드**
  - `<a download="backup.json" href="blob:...">` 기반 JSON/CSV 내보내기를 원본 파일명 그대로 안드로이드 `Downloads` 폴더에 저장
  - `<input type="file">` 기반 JSON 불러오기, 다중 파일 선택, 카메라 촬영 업로드 지원
- **안드로이드 홈 화면 바로가기 생성**
  - 가져온 로컬 웹앱을 안드로이드 홈 화면 아이콘으로 고정해 바로 실행
- **주소창 없는 전체 화면 실행 & 편의 기능**
  - 몰입(전체 화면) 모드, 데스크톱(PC) 모드, 당겨서 새로고침, 뒤로가기 제스처, 카메라·마이크·위치 권한 요청

## 빌드 방법

```bash
# 단위 테스트 실행
./gradlew testDebugUnitTest

# 디버그 APK 빌드
./gradlew assembleDebug
```

빌드된 APK 경로: `app/build/outputs/apk/debug/app-debug.apk`
