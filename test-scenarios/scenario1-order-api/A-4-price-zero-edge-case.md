# A-4. PRICE `"0"` 허용 (엣지케이스)

## 테스트 목적

`PRICE_PATTERN = ^(0|[1-9][0-9]*)$`에서 `"0"` 자체는 **유효한 값**으로 허용되지만(사은품 등 무료 아이템), `"00"`처럼 `0`으로 시작하는 두 자리 이상 숫자는 여전히 **무효**라는 걸 같이 확인한다. "0은 되는데 00은 안 된다"는 게 얼핏 헷갈릴 수 있는 경계값이라 이번에 명확히 짚고 넘어간다.

관련 코드는 A-3과 동일한 `PRICE_PATTERN`/`hasPriceViolation()`이며, 정규식 자체에 두 값이 어떻게 다르게 매치되는지가 핵심이다:
- `"0"` → `(0|...)` 왼쪽 대안에 정확히 일치 → **유효**
- `"00"` → 왼쪽 대안(`0` 단독)과 길이가 달라 불일치, 오른쪽 대안(`[1-9][0-9]*`)은 첫 글자가 `0`이라 애초에 불일치 → **무효**

## Input

`POST /api/orders`, Body(raw):

```xml
<HEADER>
    <USER_ID>T401</USER_ID>
    <NAME>아테스트</NAME>
    <ADDRESS>서울특별시 구로구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T401</USER_ID>
    <ITEM_ID>I401</ITEM_ID>
    <ITEM_NAME>볼펜</ITEM_NAME>
    <PRICE>1500</PRICE>
</ITEM>

<ITEM>
    <USER_ID>T401</USER_ID>
    <ITEM_ID>I402</ITEM_ID>
    <ITEM_NAME>노트</ITEM_NAME>
    <PRICE>2500</PRICE>
</ITEM>

<HEADER>
    <USER_ID>T402</USER_ID>
    <NAME>자테스트</NAME>
    <ADDRESS>서울특별시 관악구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T402</USER_ID>
    <ITEM_ID>I403</ITEM_ID>
    <ITEM_NAME>사은품 스티커</ITEM_NAME>
    <PRICE>0</PRICE>
</ITEM>

<HEADER>
    <USER_ID>T403</USER_ID>
    <NAME>차테스트</NAME>
    <ADDRESS>서울특별시 동작구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T403</USER_ID>
    <ITEM_ID>I404</ITEM_ID>
    <ITEM_NAME>사은품 뱃지</ITEM_NAME>
    <PRICE>00</PRICE>
</ITEM>

<HEADER>
    <USER_ID>T404</USER_ID>
    <NAME>카테스트</NAME>
    <ADDRESS>서울특별시 서대문구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T404</USER_ID>
    <ITEM_ID>I405</ITEM_ID>
    <ITEM_NAME>연필</ITEM_NAME>
    <PRICE>800</PRICE>
</ITEM>
```

`T402`는 `PRICE=0`(유효해야 함), `T403`은 `PRICE=00`(무효여야 함)으로 대조되게 설계했다. `T401`/`T404`는 일반 정상 그룹.

## 예상 결과

**HTTP Status**: `200 OK`

**응답 바디**:
```json
{
  "message": "일부 주문은 정상 처리되었고, 일부는 검증에 실패하여 제외되었습니다.",
  "traceId": "(랜덤 UUID)",
  "orderIds": ["...", "...", "...", "..."],
  "excludedItems": [
    {
      "userId": "T403",
      "itemId": "I404",
      "reason": "INVALID_PRICE_FORMAT",
      "message": "USER_ID=T403 그룹 내 ITEM의 PRICE 형식이 올바르지 않아 해당 그룹을 배제합니다."
    }
  ]
}
```

- `orderIds.length == 4` (T401×2, **T402×1(PRICE=0 포함, 정상 처리됨)**, T404×1)
- `excludedItems.length == 1` (`T403`만 — `PRICE=00`)
- **가장 중요한 확인 포인트**: `orderIds` 안에 `T402`의 주문이 정상적으로 포함돼 있어야 한다(=PRICE 0이 배제되지 않았다는 뜻). `excludedItems`엔 `T403`만 있어야 한다.

**DB 확인**:
```sql
SELECT USER_ID, ITEM_ID, PRICE FROM ORDER_TB WHERE USER_ID IN ('T401','T402','T403','T404') ORDER BY USER_ID;
```
→ `T402`/`ITEM I403`/`PRICE='0'` 행이 정상적으로 존재해야 하고, `T403`(`I404`) 행은 없어야 한다.

**FTP 확인**: 업로드 파일에 `T402^I403^...^0` 줄이 있어야 하고(PRICE 컬럼 값이 `0`), `T403` 줄은 없어야 한다.

## 왜 이렇게 나와야 하는가 (설계 근거)

`docs/Scenario1.MD`의 PRICE 규칙 자체는 "순수 자연수"만 언급하고 `0` 허용 여부는 명시돼 있지 않았는데, 구현 중 논의를 거쳐 **`0`은 유효한 값으로 허용**하기로 결정했다(사은품처럼 실제로 가격이 0원인 정상 케이스가 있을 수 있다는 판단, `plan/scenario1-order-api.md`에도 이 결정이 기록돼 있음). 그래서 정규식을 `^[1-9][0-9]*$`가 아니라 `^(0|[1-9][0-9]*)$`로 설계해서 `0` 하나만 예외적으로 허용하고, 그 외 `0`으로 시작하는 모든 값(`00`, `01`, `021000` 등)은 여전히 앞자리 0 위반으로 막는다. 이 테스트는 그 경계가 정확히 `"0"` 딱 한 글자에서만 열려있다는 걸 확인한다.

## 예상 로그

`logs/mapping/error.log`:
```
... WARN ... MAPPING_ERROR - 주문 매핑 배제: userId=T403, itemId=I404, reason=INVALID_PRICE_FORMAT, message=USER_ID=T403 그룹 내 ITEM의 PRICE 형식이 올바르지 않아 해당 그룹을 배제합니다.
```
`T402`(PRICE=0)는 배제가 아니므로 `MAPPING_ERROR` 로그에 아무것도 안 남고, `logs/monitoring/monitoring.log`에 `SUCCESS orderIds=[...4개...]`만 기록되면 정상.
