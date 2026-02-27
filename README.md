# LUT Cam

네이티브 Android 사진 필터 앱 - OpenGL ES 3.0 기반

## 기능
- **693개 LUT 프리셋** (Honor, Huawei, Meizu, Nothing, Nubia, OnePlus, TECNO, Vivo, Xiaomi, Leica Lux, Film LUTs)
- **8가지 조정 도구** (ADJUST 버튼)
  - LUT Intensity
  - Exposure (±2 EV)
  - Temperature (따뜻함/차가움)
  - Brightness
  - Saturation
  - Contrast
  - Film Grain
  - Chromatic Aberration
- Before/After 비교 (COMPARE)
- 커스텀 .cube LUT 가져오기
- 갤러리 저장

## APK 빌드 방법

### GitHub Actions 자동 빌드 (권장)

1. 이 레포지토리를 GitHub에 push
2. **Actions** 탭 클릭
3. **Build APK** → **Run workflow**
4. 약 15분 후 완료되면 **Artifacts**에서 APK 다운로드

### 로컬 빌드 (Android Studio 있는 경우)
```bash
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

## 요구사항
- Android 8.0 (API 26) 이상
- OpenGL ES 3.0 지원 기기
