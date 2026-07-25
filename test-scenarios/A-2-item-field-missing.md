# A-2. ITEM 필드 누락 (`INVALID_ITEM_FIELD`)

## 테스트 목적

한 그룹 안의 ITEM 중 **하나라도** `ITEM_ID` 또는 `ITEM_NAME`이 비어 있으면, 그 그룹의 HEADER는 멀쩡해도 **그룹 내 ITEM 전체**(필드가 정상인 ITEM 포함)가 배제되는지 확인한다. 즉 "옥에 티 하나가 그룹 전체를 끌어내리는" 정책을 검증한다.

관련 코드: `OrderMapperImpl.hasItemFieldViolation()` (배제 여부 판단) + `excludeItemFieldViolations()` / `buildItemFieldMessage()` (배제 시 ITEM별 메시지 조립)
```java
private boolean hasItemFieldViolation(List<Element> items) {
    for (Element item : items) {
        String itemId = textOf(item, TAG_ITEM_ID);
        String itemName = textOf(item, TAG_ITEM_NAME);
        if (itemId.isBlank() || itemName.isBlank()) {
            return true;
        }
    }
    return false;
}
```
그룹 내 ITEM 중 하나라도 위반이면(`true` 반환) `processItemGroup()`이 `excludeItemFieldViolations()`를 호출해서 그룹 내 ITEM 전체를 배제한다 — 문제 있는 ITEM만 골라서 빼지 않는다. 다만 **메시지는 ITEM별로 다르게** 조립된다: 그 ITEM 자신이 `ITEM_ID`/`ITEM_NAME`이 없으면 어느 필드인지 명시하고, 그 ITEM 자신은 멀쩡한데 그룹의 다른 ITEM 때문에 배제된 경우엔 "다른 ITEM 때문에 함께 제외됨"이라고 별도로 안내한다.

## Input

`POST /api/orders`, Body(raw):

```xml
<HEADER>
    <USER_ID>T201</USER_ID>
    <NAME>최테스트</NAME>
    <ADDRESS>서울특별시 마포구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T201</USER_ID>
    <ITEM_ID>I201</ITEM_ID>
    <ITEM_NAME>가디건</ITEM_NAME>
    <PRICE>30000</PRICE>
</ITEM>

<ITEM>
    <USER_ID>T201</USER_ID>
    <ITEM_ID>I202</ITEM_ID>
    <ITEM_NAME>니트</ITEM_NAME>
    <PRICE>25000</PRICE>
</ITEM>

<HEADER>
    <USER_ID>T202</USER_ID>
    <NAME>정테스트</NAME>
    <ADDRESS>서울특별시 은평구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T202</USER_ID>
    <ITEM_ID>I203</ITEM_ID>
    <ITEM_NAME>코트</ITEM_NAME>
    <PRICE>80000</PRICE>
</ITEM>

<HEADER>
    <USER_ID>T203</USER_ID>
    <NAME>조테스트</NAME>
    <ADDRESS>서울특별시 용산구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T203</USER_ID>
    <ITEM_ID>I204</ITEM_ID>
    <PRICE>10000</PRICE>
</ITEM>

<ITEM>
    <USER_ID>T203</USER_ID>
    <ITEM_ID>I205</ITEM_ID>
    <ITEM_NAME>양말</ITEM_NAME>
    <PRICE>3000</PRICE>
</ITEM>

<HEADER>
    <USER_ID>T204</USER_ID>
    <NAME>강테스트</NAME>
    <ADDRESS>서울특별시 노원구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T204</USER_ID>
    <ITEM_ID>I206</ITEM_ID>
    <ITEM_NAME>장화</ITEM_NAME>
    <PRICE>17000</PRICE>
</ITEM>
```

`T203` 그룹의 `I204`에만 `ITEM_NAME` 태그를 통째로 뺐다. 같은 그룹의 `I205`는 필드가 전부 정상이라는 점이 포인트 — 그런데도 같이 배제되어야 한다.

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
      "userId": "T203",
      "itemId": "I204",
      "reason": "INVALID_ITEM_FIELD",
      "message": "USER_ID=T203 그룹 내 ITEM에 필수 필드(ITEM_NAME)가 누락되어 해당 그룹을 배제합니다."
    },
    {
      "userId": "T203",
      "itemId": "I205",
      "reason": "INVALID_ITEM_FIELD",
      "message": "USER_ID=T203 그룹 내 다른 ITEM의 필수 필드 누락으로 그룹 전체가 배제되어 이 ITEM도 함께 제외되었습니다."
    }
  ]
}
```

- `orderIds.length == 4` (T201×2, T202×1, T204×1)
- `excludedItems.length == 2` — **`I205`도 포함된다는 걸 꼭 확인**(필드 자체는 멀쩡했는데도 그룹 배제 정책 때문에 같이 빠짐)
- **`I204`와 `I205`의 메시지가 서로 다르다는 게 이번 변경의 핵심** — `I204`는 자신의 `ITEM_NAME`이 없다고 정확히 명시되고, `I205`는 자기 필드는 멀쩡하지만 "다른 ITEM 때문에" 함께 빠졌다고 구분되어 안내된다.
- A-1과 동일하게 `orders`도 있고 `excludedItems`도 있으므로 부분 성공 메시지

**DB 확인**:
```sql
SELECT USER_ID, ITEM_ID FROM ORDER_TB WHERE USER_ID IN ('T201','T202','T203','T204') ORDER BY USER_ID, ITEM_ID;
```
→ `T203` 관련 행(`I204`, `I205` 둘 다)이 하나도 없어야 정상.

**FTP 확인**: 업로드된 파일에 `T203` 관련 줄이 하나도 없어야 정상(`I205`도 없어야 함).

## 왜 이렇게 나와야 하는가 (설계 근거)

A-1은 HEADER 필드 검증(`classifyHeaders`)에서 그룹을 배제하는 경우였고, A-2는 ITEM 필드 검증(`hasItemFieldViolation`)에서 배제되는 경우다. 두 검증 모두 **그룹(=같은 `USER_ID`) 단위로 배제 여부를 판단**하지, ITEM 하나하나를 개별적으로 골라내지 않는다. `hasItemFieldViolation()`은 그룹 내 모든 ITEM을 순회하면서 단 하나라도 `ITEM_ID`/`ITEM_NAME`이 비어 있으면 `true`를 반환하고, 이 값이 그룹 전체의 운명을 결정한다. 그래서 `I205`처럼 필드가 멀쩡한 ITEM도 "같은 그룹에 속해 있다"는 이유만으로 함께 배제된다. 이는 "ITEM 하나의 부분 성공"이라는 애매한 상태를 만들지 않기 위한 설계 판단이다 — 주문 그룹(HEADER 기준)을 원자적 단위로 취급한다.

다만 배제 여부는 그룹 단위로 결정하더라도, **배제 사유 메시지는 `excludeItemFieldViolations()`가 ITEM별로 다시 판단해서** 그 ITEM 자신의 `ITEM_ID`/`ITEM_NAME` 공백 여부를 확인한다. `I204`는 자신이 `ITEM_NAME`이 없어서 직접 위반한 케이스라 "필드(ITEM_NAME)가 누락"이라고 명시되고, `I205`는 자기 필드는 정상인데 그룹 배제 정책 때문에 끌려온 케이스라 "다른 ITEM 때문에 함께 제외" 메시지를 받는다 — 응답만 보고도 "내가 왜 빠졌는지"를 ITEM 단위로 정확히 알 수 있게 하려는 목적이다.

## 예상 로그

`logs/mapping/error.log`:
```
... WARN ... MAPPING_ERROR - 주문 매핑 배제: userId=T203, itemId=I204, reason=INVALID_ITEM_FIELD, message=USER_ID=T203 그룹 내 ITEM에 필수 필드(ITEM_NAME)가 누락되어 해당 그룹을 배제합니다.
... WARN ... MAPPING_ERROR - 주문 매핑 배제: userId=T203, itemId=I205, reason=INVALID_ITEM_FIELD, message=USER_ID=T203 그룹 내 다른 ITEM의 필수 필드 누락으로 그룹 전체가 배제되어 이 ITEM도 함께 제외되었습니다.
```
`logs/monitoring/monitoring.log`에는 `SUCCESS orderIds=[...4개...]` 기록.
