# A-3. PRICE 형식 위반 4종 (`INVALID_PRICE_FORMAT`)

## 테스트 목적

`PRICE`가 "0 또는 앞자리 0 없는 자연수" 패턴을 벗어나는 4가지 케이스(앞자리 0, 소수점, 음수, 비숫자)가 전부 배제되는지 확인한다. `INVALID_HEADER_FIELD`/`INVALID_ITEM_FIELD`와 달리 `PRICE` 위반은 이번 변경 범위가 아니라서 여전히 **그룹 공통 메시지**를 쓴다(어느 ITEM의 PRICE가 잘못됐는지 개별 명시는 안 함).

관련 코드: `OrderMapperImpl.hasPriceViolation()` / `PRICE_PATTERN`
```java
private static final Pattern PRICE_PATTERN = Pattern.compile("^(0|[1-9][0-9]*)$");

private boolean hasPriceViolation(List<Element> items) {
    for (Element item : items) {
        String price = textOf(item, TAG_PRICE);
        if (!PRICE_PATTERN.matcher(price).matches()) {
            return true;
        }
    }
    return false;
}
```
그룹 내 ITEM 중 하나라도 이 정규식에 안 맞으면 `processItemGroup()`이 `excludeAll(..., INVALID_PRICE_FORMAT, ...)`로 그룹 전체를 배제한다.

## Input

`POST /api/orders`, Body(raw):

```xml
<HEADER>
    <USER_ID>T301</USER_ID>
    <NAME>가테스트</NAME>
    <ADDRESS>서울특별시 강동구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T301</USER_ID>
    <ITEM_ID>I301</ITEM_ID>
    <ITEM_NAME>모자</ITEM_NAME>
    <PRICE>18000</PRICE>
</ITEM>

<ITEM>
    <USER_ID>T301</USER_ID>
    <ITEM_ID>I302</ITEM_ID>
    <ITEM_NAME>장갑</ITEM_NAME>
    <PRICE>9000</PRICE>
</ITEM>

<HEADER>
    <USER_ID>T302</USER_ID>
    <NAME>나테스트</NAME>
    <ADDRESS>서울특별시 강북구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T302</USER_ID>
    <ITEM_ID>I303</ITEM_ID>
    <ITEM_NAME>신발</ITEM_NAME>
    <PRICE>52000</PRICE>
</ITEM>

<HEADER>
    <USER_ID>T303</USER_ID>
    <NAME>다테스트</NAME>
    <ADDRESS>서울특별시 도봉구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T303</USER_ID>
    <ITEM_ID>I304</ITEM_ID>
    <ITEM_NAME>가방</ITEM_NAME>
    <PRICE>021000</PRICE>
</ITEM>

<HEADER>
    <USER_ID>T304</USER_ID>
    <NAME>라테스트</NAME>
    <ADDRESS>서울특별시 중랑구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T304</USER_ID>
    <ITEM_ID>I305</ITEM_ID>
    <ITEM_NAME>목걸이</ITEM_NAME>
    <PRICE>15000.5</PRICE>
</ITEM>

<HEADER>
    <USER_ID>T305</USER_ID>
    <NAME>마테스트</NAME>
    <ADDRESS>서울특별시 성북구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T305</USER_ID>
    <ITEM_ID>I306</ITEM_ID>
    <ITEM_NAME>귀걸이</ITEM_NAME>
    <PRICE>-9000</PRICE>
</ITEM>

<HEADER>
    <USER_ID>T306</USER_ID>
    <NAME>바테스트</NAME>
    <ADDRESS>서울특별시 동대문구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T306</USER_ID>
    <ITEM_ID>I307</ITEM_ID>
    <ITEM_NAME>반지</ITEM_NAME>
    <PRICE>만원</PRICE>
</ITEM>

<HEADER>
    <USER_ID>T307</USER_ID>
    <NAME>사테스트</NAME>
    <ADDRESS>서울특별시 중구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T307</USER_ID>
    <ITEM_ID>I308</ITEM_ID>
    <ITEM_NAME>양말</ITEM_NAME>
    <PRICE>3000</PRICE>
</ITEM>
```

`T303`(앞자리 0) / `T304`(소수점) / `T305`(음수) / `T306`(비숫자) 4개 그룹에 각각 다른 유형의 PRICE 위반을 하나씩 심었고, 앞뒤로 정상 그룹(`T301`,`T302`,`T307`)을 섞어서 서로 영향 없는지 같이 확인한다.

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
      "userId": "T303",
      "itemId": "I304",
      "reason": "INVALID_PRICE_FORMAT",
      "message": "USER_ID=T303 그룹 내 ITEM의 PRICE 형식이 올바르지 않아 해당 그룹을 배제합니다."
    },
    {
      "userId": "T304",
      "itemId": "I305",
      "reason": "INVALID_PRICE_FORMAT",
      "message": "USER_ID=T304 그룹 내 ITEM의 PRICE 형식이 올바르지 않아 해당 그룹을 배제합니다."
    },
    {
      "userId": "T305",
      "itemId": "I306",
      "reason": "INVALID_PRICE_FORMAT",
      "message": "USER_ID=T305 그룹 내 ITEM의 PRICE 형식이 올바르지 않아 해당 그룹을 배제합니다."
    },
    {
      "userId": "T306",
      "itemId": "I307",
      "reason": "INVALID_PRICE_FORMAT",
      "message": "USER_ID=T306 그룹 내 ITEM의 PRICE 형식이 올바르지 않아 해당 그룹을 배제합니다."
    }
  ]
}
```

- `orderIds.length == 4` (T301×2, T302×1, T307×1)
- `excludedItems.length == 4` (T303/T304/T305/T306 각 1건씩)
- 메시지는 4건 다 동일한 문구(그룹 공통) — A-1/A-2와 달리 "어느 필드가 왜 잘못됐는지"까지는 안 파고들고 "PRICE 형식이 올바르지 않다"까지만 안내. `reason`은 전부 `INVALID_PRICE_FORMAT`이지만 어떤 위반 유형(앞자리0/소수점/음수/비숫자)인지는 메시지만 봐서는 구분 안 됨 — 이 문서의 Input을 보고 대조해야 알 수 있음

**DB 확인**:
```sql
SELECT USER_ID, COUNT(*) FROM ORDER_TB WHERE USER_ID IN ('T301','T302','T303','T304','T305','T306','T307') GROUP BY USER_ID;
```
→ `T301=2`, `T302=1`, `T307=1`만 나오고 `T303`~`T306`은 안 나와야 정상.

**FTP 확인**: 업로드 파일에 `T301`/`T302`/`T307` 관련 4줄만 있어야 정상.

## 왜 이렇게 나와야 하는가 (설계 근거)

`PRICE_PATTERN = ^(0|[1-9][0-9]*)$`는 "0 하나" 또는 "1~9로 시작하는 자연수"만 허용한다. 4개 위반 케이스가 각각 왜 걸리는지:
- `021000`(앞자리 0): `[1-9]`로 시작해야 하는데 `0`으로 시작 → 패턴 불일치
- `15000.5`(소수점): 패턴에 `.`을 위한 자리가 없음 → 전체 매치 실패
- `-9000`(음수): `-`로 시작 → `[1-9]`/`0` 어느 쪽에도 안 걸림
- `만원`(비숫자): 숫자가 아예 아님 → 매치 실패

`hasPriceViolation()`은 A-2의 `hasItemFieldViolation()`과 같은 패턴으로 그룹 내 ITEM을 순회하며 하나라도 위반이면 그룹 전체를 배제 대상으로 표시한다. 다만 A-2와 달리 이번 요청 범위(A-1/A-2 메시지 세분화)에 PRICE는 포함되지 않았으므로, 어떤 ITEM의 PRICE가 왜 잘못됐는지는 메시지에 안 담기고 그룹 공통 메시지만 나간다 — 이 부분은 필요하면 추후 A-2처럼 세분화할 수 있다.

## 예상 로그

`logs/mapping/error.log`:
```
... WARN ... MAPPING_ERROR - 주문 매핑 배제: userId=T303, itemId=I304, reason=INVALID_PRICE_FORMAT, message=USER_ID=T303 그룹 내 ITEM의 PRICE 형식이 올바르지 않아 해당 그룹을 배제합니다.
... WARN ... MAPPING_ERROR - 주문 매핑 배제: userId=T304, itemId=I305, reason=INVALID_PRICE_FORMAT, message=USER_ID=T304 그룹 내 ITEM의 PRICE 형식이 올바르지 않아 해당 그룹을 배제합니다.
... WARN ... MAPPING_ERROR - 주문 매핑 배제: userId=T305, itemId=I306, reason=INVALID_PRICE_FORMAT, message=USER_ID=T305 그룹 내 ITEM의 PRICE 형식이 올바르지 않아 해당 그룹을 배제합니다.
... WARN ... MAPPING_ERROR - 주문 매핑 배제: userId=T306, itemId=I307, reason=INVALID_PRICE_FORMAT, message=USER_ID=T306 그룹 내 ITEM의 PRICE 형식이 올바르지 않아 해당 그룹을 배제합니다.
```
`logs/monitoring/monitoring.log`에는 `SUCCESS orderIds=[...4개...]` 기록.
