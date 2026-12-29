# 개발 및 빌드 가이드

Mabinogi Trade Manager는 Java Swing으로 작성된 로컬 데스크톱 프로그램입니다. 외부 DB나 별도의 서버를 요구하지 않습니다.

## 빌드

JDK 17 이상(21 권장)에서 실행합니다.

| 환경 | 명령 |
| --- | --- |
| Windows | `build.bat` |
| macOS / Linux | `sh build.sh` |
| JAR 직접 실행 | `java -jar dist/Mabinogi-Trade-Manager.jar` |
| Windows 앱 이미지 생성 | `package-windows.bat` |

빌드 스크립트는 컴파일, 자동 검증, JAR 패키징을 수행합니다. 빌드 산출물은 `dist/Mabinogi-Trade-Manager.jar`입니다.

배포용 포터블 ZIP은 Windows에서 `portable/build-portable.bat`을 사용합니다. 공식 Eclipse Temurin 21 Windows x64 JDK ZIP의 SHA-256 확인, 축소 런타임 구성, 검증 및 jpackage 패키징을 수행합니다. `portable/output/`에서 결과물을 확인합니다. 자세한 사항은 [포터블 빌더 안내](../portable/README.txt)를 참고합니다.

## 구조

| 구성 | 역할 |
| --- | --- |
| `MainFrame`, `MainPanel` | 메인 창, 화면 전환, 데이터 동기화 |
| `CSVDataProvider`, `TradeItem` | CSV 파싱 및 검증, 교역 데이터 모델 |
| `StateManager` | 주차·인원 계획, 확보량, 재료 집계 및 로컬 저장 |
| `TabContentPanel` | 교역소별 교역품 및 재료 체크리스트 |
| `MaterialSummaryPanel`, `MaterialSkills` | 전체 재료, 생활 스킬 분류, 검색·복사·이동 |
| `RemoteData` | 공개 CSV 검증, 캐시 및 오프라인 지원 |
| `AppTest` | 계산, 데이터 검증, 저장·복원, 날짜 경계 및 Swing UI 자동 검증 |

## 데이터 및 저장

- 배포 원본: [`data/items.csv`](../data/items.csv). 내장 데이터: `src/main/resources/items.csv`.
- 설정 및 체크 저장: 사용자 홈 디렉터리의 `.mabi-trade-calc/state.properties`.
- [월별 데이터 관리 안내](../data/README.md)를 참고합니다.
- 실행 작업 폴더에 `items.csv`를 두면 수동 데이터를 우선하고 원격 동기화하지 않습니다.

### CSV 구조

UTF-8 CSV의 한 행은 교역품에 필요한 재료 한 종류를 의미합니다.

```csv
region,tier,trade_item,weekly_limit,material,quantity_per_exchange,weekly_required,rotation_month,image_path
카루 숲,1,우드 테이블,25,새우 조련 미끼,4,100,,img/카루 숲_1.png
```

- `weekly_required = weekly_limit × quantity_per_exchange`.
- 네 교역소 각각 1~6티어의 데이터를 갖춰야 합니다.
- `rotation_month`는 1~5티어는 공란, 6티어는 `YYYY-MM` 형식입니다.
- `image_path`는 선택 열입니다. 기존 8열 CSV도 지원합니다.
- 적용 월 또는 교역 데이터가 달라지면 해당 변경 품목의 이전 확보 체크를 재사용하지 않습니다.

### 이미지 교체

기본 아이콘은 자체 제작한 설명용 이미지입니다. 게임 공식 이미지가 아닙니다.
실행 폴더의 `img/`에 CSV의 `image_path`와 일치하는 PNG/JPG/JPEG 파일을 두고 재실행하면 사용할 수 있습니다. 외부 이미지 → 내장 이미지 → 기본 대체 이미지 순으로 적용됩니다.

## 검증

- 정식 배포판 v2.9: Windows 축소 Java 런타임에서 회귀 검증 489개 통과.
- v2.10 검토 브랜치: Linux Java 21 환경에서 회귀 검증 519개 통과. 추가된 1·2티어 제외 옵션은 기존 수량·확보 상태를 보존하며 전체 집계·복사 및 준비 계획에 반영됩니다. Windows 실행 검증과 정식 릴리즈는 별도 진행합니다.

변경된 기능은 [Releases](https://github.com/hw1hwa33/Mabinogi-Trade-Manager/releases)에서 배포판별로 확인할 수 있습니다.
