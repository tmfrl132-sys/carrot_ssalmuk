# 쌀먹 카드 (card_ssalmuk)

카드 이벤트(신규발급·연회비 캐시백·이용유도)를 놓치지 않게 관리하는 안드로이드 태블릿 앱. 갤럭시 탭 S11 가로 화면 기준.

## 주요 기능
- **링크로 등록**: 브라우저에서 공유 → 쌀먹 카드, 또는 링크 붙여넣기 → 앱 안 웹뷰로 열고 유의사항 펼친 뒤 "본문 가져오기"
- **원문 분석**: 설정에 Anthropic API 키가 있으면 Claude가 금액·날짜·지정 결제수단·유지 의무·주의사항·숙지 문제를 추출 (항목마다 원문 근거 문장 표시). 키가 없으면 키워드 추출
- **원문 보관**: 등록 시점의 본문 사본을 저장해서 행사 페이지가 내려가도 다시 볼 수 있음
- **주의사항 숙지**: 숙지 테스트(전부 맞혀야 완료), 단계 넘길 때 해당 단계 주의사항 체크 필수, 고위험 조건 상단 고정
- **일정 엔진**: 신청 마감, 응모 누락, 실적 마감(하루 필요 금액), 지급 확인, 해지 가능일, 연회비 청구 예상, 카드사 재참여 예상일
- **알림**: 매일 설정 시각에 오늘 챙길 일을 푸시
- **해지 가능일 계산**: 지급 확인 전 해지 금지 + 원문 유지 의무(발급일/지급일 기준 N개월) 중 늦은 날. 계산 근거를 화면에 표시
- **백업**: JSON 내보내기/불러오기 (API 키 제외)

## 빌드
```
export ANDROID_HOME=/path/to/android-sdk
gradle :app:testDebugUnitTest :app:assembleRelease
```
APK: `app/build/outputs/apk/release/app-release.apk` (개인 설치용으로 디버그 키 서명)

## 구조
- `domain/Schedule.kt` 일정·해지 계산 (단위 테스트: `app/src/test`)
- `domain/ClaudeParser.kt` Claude Messages API 구조화 출력 호출
- `domain/Parsing.kt` 키워드 추출, 결과 정리
- `notify/Reminders.kt` WorkManager 일일 알림
- `ui/` Compose 화면 (이벤트, 일정, 등록, 카드사, 설정)
- `prototype/` 초기 웹 프로토타입 (HTML)
