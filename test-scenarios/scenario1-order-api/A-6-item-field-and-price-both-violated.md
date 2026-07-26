# A-6. ITEM 필드 부실 + PRICE 위반 동시 발생 (사유 2개 모두 기록)

## 테스트 목적

한 그룹 안에서 `INVALID_ITEM_FIELD`(ITEM_ID/ITEM_NAME 누락)와 `INVALID_PRICE_FORMAT`(PRICE 형식 위반)이 **동시에** 발생하면, 두 검사가 서로 독립적으로 돌아서 **사유별로 별도의 배제 레코드**가 남는지 확인한다. 즉 그룹 내 ITEM 2개짜리 그룹이면 배제 레코드가 2개가 아니라 **4개**(ITEM 2개 × 사유 2개) 나와야 한다.

관련 코드: `OrderMapperImpl.processItemGroup()`
```java
boolean itemFieldViolation = hasItemFieldViolation(items);
boolean priceViolation = hasPriceViolation(items);
if (itemFieldViolation) {
    excludeItemFieldViolations(userId, items, excludedItems);
}
if (priceViolation) {
    excludeAll(userId, items, MappingExclusionReason.INVALID_PRICE_FORMAT, ..., excludedItems);
}
```
두 `if`가 `else if`가 아니라 **독립된 `if` 두 개**라는 게 핵심 — 두 조건이 동시에 참이면 같은 `items` 리스트에 대해 배제 로직이 두 번 돌아서, 그룹 내 ITEM마다 레코드가 2개씩(사유별로 하나씩) 쌓인다.

## Input

`POST /api/orders`, Body(raw):

```xml
<HEADER>
    <USER_ID>T601</USER_ID>
    <NAME>가테스트</NAME>
    <ADDRESS>서울특별시 노원구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T601</USER_ID>
    <ITEM_ID>I601</ITEM_ID>
    <ITEM_NAME>컵</ITEM_NAME>
    <PRICE>7000</PRICE>
</ITEM>

<ITEM>
    <USER_ID>T601</USER_ID>
    <ITEM_ID>I602</ITEM_ID>
    <ITEM_NAME>접시</ITEM_NAME>
    <PRICE>11000</PRICE>
</ITEM>

<HEADER>
    <USER_ID>T602</USER_ID>
    <NAME>나테스트</NAME>
    <ADDRESS>서울특별시 도봉구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T602</USER_ID>
    <ITEM_ID>I603</ITEM_ID>
    <ITEM_NAME>냄비</ITEM_NAME>
    <PRICE>34000</PRICE>
</ITEM>

<HEADER>
    <USER_ID>T603</USER_ID>
    <NAME>다테스트</NAME>
    <ADDRESS>서울특별시 은평구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T603</USER_ID>
    <ITEM_ID>I604</ITEM_ID>
    <PRICE>10000</PRICE>
</ITEM>

<ITEM>
    <USER_ID>T603</USER_ID>
    <ITEM_ID>I605</ITEM_ID>
    <ITEM_NAME>도마</ITEM_NAME>
    <PRICE>05000</PRICE>
</ITEM>

<HEADER>
    <USER_ID>T604</USER_ID>
    <NAME>라테스트</NAME>
    <ADDRESS>서울특별시 강북구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T604</USER_ID>
    <ITEM_ID>I606</ITEM_ID>
    <ITEM_NAME>주걱</ITEM_NAME>
    <PRICE>2500</PRICE>
</ITEM>
```

`T603` 그룹에 일부러 두 종류의 문제를 각각 다른 ITEM에 심었다: `I604`는 `ITEM_NAME`이 없고(PRICE는 `10000`으로 정상), `I605`는 `ITEM_NAME`은 있지만 `PRICE`가 `05000`(앞자리 0)으로 위반이다. 그룹 전체로 보면 `hasItemFieldViolation`도 `true`, `hasPriceViolation`도 `true`가 된다.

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
      "userId": "T603",
      "itemId": "I604",
      "reason": "INVALID_ITEM_FIELD",
      "message": "USER_ID=T603 그룹 내 ITEM에 필수 필드(ITEM_NAME)가 누락되어 해당 그룹을 배제합니다."
    },
    {
      "userId": "T603",
      "itemId": "I605",
      "reason": "INVALID_ITEM_FIELD",
      "message": "USER_ID=T603 그룹 내 다른 ITEM의 필수 필드 누락으로 그룹 전체가 배제되어 이 ITEM도 함께 제외되었습니다."
    },
    {
      "userId": "T603",
      "itemId": "I604",
      "reason": "INVALID_PRICE_FORMAT",
      "message": "USER_ID=T603 그룹 내 ITEM의 PRICE 형식이 올바르지 않아 해당 그룹을 배제합니다."
    },
    {
      "userId": "T603",
      "itemId": "I605",
      "reason": "INVALID_PRICE_FORMAT",
      "message": "USER_ID=T603 그룹 내 ITEM의 PRICE 형식이 올바르지 않아 해당 그룹을 배제합니다."
    }
  ]
}
```

- `orderIds.length == 4` (T601×2, T602×1, T604×1)
- **`excludedItems.length == 4`** — T603 그룹의 ITEM은 2개뿐인데 레코드는 4개! `I604`/`I605` 각각 `INVALID_ITEM_FIELD` 1건 + `INVALID_PRICE_FORMAT` 1건씩 총 4건. 이게 이 케이스의 핵심 확인 포인트.
- `INVALID_ITEM_FIELD` 쪽 메시지는 A-2처럼 ITEM별로 다름(`I604`는 자기 필드 문제, `I605`는 연좌) — 반면 `INVALID_PRICE_FORMAT` 쪽 메시지는 A-3처럼 그룹 공통(둘 다 동일 문구, `I605`만 실제 PRICE가 잘못됐어도 `I604`도 같은 문구를 받음)

**DB 확인**:
```sql
SELECT USER_ID, COUNT(*) FROM ORDER_TB WHERE USER_ID IN ('T601','T602','T603','T604') GROUP BY USER_ID;
```
→ `T603`은 안 나와야 정상.

**FTP 확인**: 업로드 파일에 `T603` 관련 줄이 없어야 정상.

## 왜 이렇게 나와야 하는가 (설계 근거)

`processItemGroup()`은 `INVALID_ITEM_FIELD`와 `INVALID_PRICE_FORMAT`을 `if`/`else if`가 아니라 **각각 독립된 `if`**로 검사한다. 이건 `plan/scenario1-order-api.md`에 구현 단계에서 추가로 확정된 규칙으로 명시돼 있다: "한 그룹에 `INVALID_ITEM_FIELD`와 `INVALID_PRICE_FORMAT`이 동시에 해당하면 두 사유 모두 배제 레코드로 남긴다." 배제 여부 자체는 어느 쪽이든 하나만 걸려도 그룹 전체가 배제되지만(둘 다 걸렸다고 더 강하게 배제되는 건 아님 — 이미 그룹 전체 배제라 "더" 배제될 게 없음), **왜 배제됐는지에 대한 기록은 두 가지 독립된 이유를 둘 다 남겨야 나중에 이 데이터를 보는 사람이 "필드도 비었고 가격도 잘못됐었다"는 걸 알 수 있다**는 게 설계 의도다. 두 사유의 판정 로직 자체는 서로를 전혀 참조하지 않는 완전히 독립적인 함수(`hasItemFieldViolation`/`hasPriceViolation`)라서, 우연히 둘 다 걸리는 경우가 자연스럽게 발생할 수 있다.

## 예상 로그

`logs/mapping/error.log`에 4줄(같은 `traceId`):
```
... WARN ... MAPPING_ERROR - 주문 매핑 배제: userId=T603, itemId=I604, reason=INVALID_ITEM_FIELD, message=USER_ID=T603 그룹 내 ITEM에 필수 필드(ITEM_NAME)가 누락되어 해당 그룹을 배제합니다.
... WARN ... MAPPING_ERROR - 주문 매핑 배제: userId=T603, itemId=I605, reason=INVALID_ITEM_FIELD, message=USER_ID=T603 그룹 내 다른 ITEM의 필수 필드 누락으로 그룹 전체가 배제되어 이 ITEM도 함께 제외되었습니다.
... WARN ... MAPPING_ERROR - 주문 매핑 배제: userId=T603, itemId=I604, reason=INVALID_PRICE_FORMAT, message=USER_ID=T603 그룹 내 ITEM의 PRICE 형식이 올바르지 않아 해당 그룹을 배제합니다.
... WARN ... MAPPING_ERROR - 주문 매핑 배제: userId=T603, itemId=I605, reason=INVALID_PRICE_FORMAT, message=USER_ID=T603 그룹 내 ITEM의 PRICE 형식이 올바르지 않아 해당 그룹을 배제합니다.
```
`logs/monitoring/monitoring.log`에는 `SUCCESS orderIds=[...4개...]` 기록.
