# 스토어 화면 이커머스 개선

상품을 찾고 비교한 뒤 주문하거나 예약하는 고객 흐름을 중심으로 홈·목록·상세를 개선했다. G마켓의 검색과 카테고리 진입 구조를 참고하고, 화면 구성과 이미지는 Marry Market의 웨딩 상품에 맞춰 제작했다. [G마켓](https://www.gmarket.co.kr/)

## 구현과 결정

- 공통 상단에 검색, 전체 상품, 청첩장·본식 스냅, 내 주문·내 예약을 배치했다. 홈은 웨딩 사진과 상품 탐색 버튼에 이어 실제 API 상품을 사진·가격 카드로 보여 준다.
- 목록은 이미지, 이름, 기본가와 배송·예약 유형을 비교할 수 있게 구성했다. 상세는 큰 이미지와 가격·옵션·주문 또는 예약 영역을 나란히 배치하고, 모바일에서는 한 열로 읽도록 했다. 리뷰와 기존 고객 흐름은 같은 데이터와 API를 사용한다.
- 상품 검색은 서버에서 이름과 카테고리명 부분 일치로 처리하고 카테고리·가격순·페이지와 함께 적용한다. 기존 상품·주문·예약 계약은 유지한다. [상품 조회 계약](../../docs/TECH_SPEC.md#p0-03-상품-조회)
- 본식 스냅과 청첩장 사진은 카테고리 예시다. 별도 이미지가 없는 카테고리에는 카테고리명을 표시한다. 로컬 이미지 3개를 WebP로 최적화했다. [이미지 파일](../../frontend/public/market/) · [공통 헤더](../../frontend/app/components/store-header.tsx)

## 이미지 생성

내장 ImageGen을 사용했다. 모델에 전달한 프롬프트는 아래와 같다.

- `garden-wedding.webp` · Wide landscape editorial photograph for a modern Korean wedding ecommerce storefront hero, aspect 3:2. Elegant Korean bride and groom seen from behind holding hands walking along a sunlit garden wedding aisle, white hydrangea and garden roses, a layered lawn and soft trees behind, warm ivory dresses and a tuxedo, true-to-life film photography. Couple centered slightly right; cinematic moment, architectural plants, no text, no logos, no graphic elements. Soft but richly detailed. Muted warm greens and ivory.
- `invitation.webp` · Square true-to-life studio ecommerce product photo showing a classic ivory folded wedding invitation card and open warm white envelope with a tiny black typographic line that is abstract and unreadable, on light beige linen, a small ivory flower in corner, beautiful paper texture, angled daylight shadows, restrained modern Korean wedding stationery, centered clean product photo, no text overlay, no brand.
- `wedding-photo.webp` · Square true-to-life wedding photographer portfolio photo, joyful stylish Korean bride and groom in an elegant ivory indoor wedding venue, candid mid-walk from the front slightly from side, cream flowers, softly lit, authentic modern high end film photography, full medium shot, soft almond tones with black tuxedo, no logos or text.

## 검증

- Node.js 22의 `pnpm lint`, `pnpm typecheck`, `pnpm build --webpack`을 통과했다.
- JDK 21의 `./gradlew build --rerun-tasks`에서 PostgreSQL·Redis Testcontainers를 포함한 43건이 통과했다. 새 검색 검증에서 상품·카테고리명, 다른 필터와의 조합, 와일드카드처럼 보이는 문자의 문자 그대로 검색, 입력 길이 제한을 확인했다. [카탈로그 테스트](../../backend/src/test/kotlin/com/marrymarket/catalog/ProductCatalogTest.kt)
- `DEMO_API_PORT=8083 DEMO_WEB_PORT=3003 DEMO_DB_PORT=55446 DEMO_REDIS_PORT=56382 DEMO_MOCK_PORT=18096 bash infra/demo.sh`로 격리된 데모를 실행했다. Headless Chrome의 1440×1050·390×844 뷰포트에서 홈 이미지와 상품 카드, 검색 결과·카테고리 링크, 배송 주문·내역, 예약·취소를 확인했다. 모바일 가로 넘침도 점검했다.
- 실제 모바일 기기와 원격 배포는 확인하지 않았다.

## 입력 여백과 주문·예약 내역 탐색 보완

- 카테고리·가격 정렬·별점의 네이티브 select에 공통 화살표를 적용했다. 화살표는 오른쪽 테두리에서 약 14px 떨어뜨리고, 텍스트에는 오른쪽 36px 공간을 확보했다. 상품 필터와 적용 버튼은 모바일에서 정렬하고, 360px 이하에서는 적용 버튼을 아래줄에 둔다. 검색창의 최소 높이와 리뷰 입력 여백도 맞췄다.
- 내 주문과 내 예약은 공통 내역 헤더를 사용한다. 상품 목록 돌아가기, 현재 내역 탭, 로그아웃 버튼에 서로 다른 역할을 표시했다. 좁은 화면에서 예약 시간의 시간대 표기가 한 덩어리로 줄바꿈되도록 했다.
- Node.js 22에서 `pnpm lint`, `pnpm typecheck`, `pnpm build --webpack`을 실행했다. `bash /tmp/marry-store-padding-browser.sh <데모 상태 디렉터리>`로 Chrome 1440·390·320px 화면의 여백·가로 넘침, 키보드 필터 제출, 고객 로그인, 주문·예약 탭 전환과 로그아웃을 검증했다. 브라우저 테스트의 초기 실행에서 설정 디렉터리 전달과 CSS 로딩 대기를 수정했다. 실제 모바일 기기와 다른 브라우저는 검증하지 않았다.

## 청첩장과 본식 사진을 조합한 홈 첫 화면

- 기존 정원 웨딩 사진을 인화 사진처럼 배치하고 그 위에 아이보리 청첩장을 겹쳤다. 자두색 배경과 명조 계열 제목을 홈 첫 화면에 적용했다. 청첩장과 본식 스냅 버튼은 기존 상품 검색으로 연결하고, 아래에는 API 상품 카드를 배치한다. [홈 코드](../../frontend/app/page.tsx) · [스타일](../../frontend/app/globals.css) · [제품 요구사항](../../docs/PRD.md)
- 스크롤 애니메이션을 지원하는 데스크톱에서 첫 200px 동안 청첩장이 옆으로 이동한다. 모바일, 동작 줄이기 설정, 미지원 브라우저에는 펼쳐진 구도를 표시한다.
- 320px 화면에서 공통 헤더의 로고와 고객 메뉴가 한 행에 들어가지 않아 검색창까지 가로로 넘쳤다. 360px 이하에서 로고·고객 메뉴·검색창을 각각 한 행에 배치한 뒤 재검증했다.
- 처음에는 pnpm 실행 경로에서 Node.js 16을 사용해 검사가 시작되지 않았다. Node.js 22.13.1 경로를 명시한 뒤 `pnpm lint`, `pnpm typecheck`, `pnpm build --webpack`을 모두 통과했다.
- `bash /tmp/marry-hero-check.sh`로 로컬 서버의 Headless Chrome에서 1440·390·320px의 사진 로딩, 실제 상품 카드, 가로 넘침 여부를 확인했다. 데스크톱의 스크롤 시 청첩장 이동과 동작 줄이기 설정, 모바일 정지 구도, 두 상품 검색 결과를 확인했다.
- 실제 모바일 기기, Chrome 이외 브라우저, 원격 배포는 확인하지 않았다.

## Zelple 배포본을 참고한 홈 첫 화면 보완

- `curl -fLsS --max-time 12 https://www.zelple.com/ -o /tmp/marry-zelple-reference.html`로 내려받은 배포 HTML이 제공된 로컬 `index.html`과 일치했다. 배포 HTML의 배경 조명과 스크롤에 맞춰 기울기가 펴지는 제품 목업을 참고했다. 브라우저 연결 도구에서 Zelple 렌더링 화면을 열지 못해 배포 HTML과 로컬 모션 코드로 확인했다. [Zelple](https://www.zelple.com/)
- Marry Market 홈은 사진 뒤에 자두색 조명을 더하고, 청첩장이 이동하는 동안 인화 사진이 정면에 가까워지도록 했다. 제목은 초대와 기록을, 설명은 청첩장 선택과 본식 스냅 예약을 안내한다. [홈](../../frontend/app/page.tsx) · [스타일](../../frontend/app/globals.css)
- `bash /tmp/marry-hero-check.sh`로 로컬 Headless Chrome의 1440px에서 두 요소의 스크롤 변화를 확인했다. 동작 줄이기 및 390·320px의 정지 구도, 사진과 실제 상품 카드 로딩, 가로 넘침 여부, 두 검색 결과를 확인했다. 실제 모바일 기기, 다른 브라우저, 원격 배포는 확인하지 않았다.
- Node.js 22.13.1에서 `pnpm lint`, `pnpm typecheck`, `pnpm build --webpack`을 통과했다.
