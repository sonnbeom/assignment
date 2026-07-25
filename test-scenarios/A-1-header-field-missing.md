# A-1. HEADER 필드 누락 (`INVALID_HEADER_FIELD`)

## 테스트 목적

HEADER의 `NAME` 또는 `ADDRESS`가 비어 있는 경우, 그 `USER_ID` 그룹 전체(해당 HEADER + 소속 ITEM 전부)가 배제되는지 확인한다. 나머지 정상 그룹은 영향을 받지 않고 그대로 처리되어야 한다.

관련 코드: `OrderMapperImpl.classifyHeaders()` / `buildMissingHeaderFieldMessage()`
```java
boolean nameBlank = name.isBlank();
boolean addressBlank = address.isBlank();
if (nameBlank || addressBlank) {
    invalidHeaderReasonByUserId.put(userId, MappingExclusionReason.INVALID_HEADER_FIELD);
    invalidHeaderMessageByUserId.put(userId, buildMissingHeaderFieldMessage(userId, nameBlank, addressBlank));
    continue;
}
```
(`reason`은 여전히 `INVALID_HEADER_FIELD` 하나로 분류되지만, `message`는 실제로 어느 필드가 비었는지에 따라 `NAME`/`ADDRESS`/`NAME, ADDRESS`로 구체적으로 달라진다.)

## Input

`POST /api/orders`, Body(raw):

```xml
<HEADER>
    <USER_ID>T101</USER_ID>
    <NAME>김테스트</NAME>
    <ADDRESS>서울특별시 강남구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T101</USER_ID>
    <ITEM_ID>I101</ITEM_ID>
    <ITEM_NAME>가방</ITEM_NAME>
    <PRICE>20000</PRICE>
</ITEM>

<ITEM>
    <USER_ID>T101</USER_ID>
    <ITEM_ID>I102</ITEM_ID>
    <ITEM_NAME>모자</ITEM_NAME>
    <PRICE>15000</PRICE>
</ITEM>

<HEADER>
    <USER_ID>T102</USER_ID>
    <NAME>이테스트</NAME>
    <ADDRESS>서울특별시 서초구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T102</USER_ID>
    <ITEM_ID>I103</ITEM_ID>
    <ITEM_NAME>신발</ITEM_NAME>
    <PRICE>50000</PRICE>
</ITEM>

<HEADER>
    <USER_ID>T103</USER_ID>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T103</USER_ID>
    <ITEM_ID>I104</ITEM_ID>
    <ITEM_NAME>장갑</ITEM_NAME>
    <PRICE>10000</PRICE>
</ITEM>

<ITEM>
    <USER_ID>T103</USER_ID>
    <ITEM_ID>I105</ITEM_ID>
    <ITEM_NAME>목도리</ITEM_NAME>
    <PRICE>12000</PRICE>
</ITEM>

<HEADER>
    <USER_ID>T104</USER_ID>
    <NAME>박테스트</NAME>
    <ADDRESS>서울특별시 송파구</ADDRESS>
    <STATUS>N</STATUS>
</HEADER>

<ITEM>
    <USER_ID>T104</USER_ID>
    <ITEM_ID>I106</ITEM_ID>
    <ITEM_NAME>우산</ITEM_NAME>
    <PRICE>8000</PRICE>
</ITEM>
```

`T103` HEADER에만 의도적으로 `NAME`/`ADDRESS`를 둘 다 뺐다(`NAME`이나 `ADDRESS` 중 하나만 없어도 배제되는 건 동일 — `||` 조건. 다만 메시지는 실제로 없는 필드만 정확히 명시된다 — 둘 다 없으면 `필드(NAME, ADDRESS)`, 하나만 없으면 `필드(NAME)` 또는 `필드(ADDRESS)`로 표시).

## 예상 결과

**HTTP Status**: `200 OK`

**응답 바디** (`orderIds`는 실행 시점 시퀀스 값이라 실제 문자열은 달라질 수 있음 — **개수(4개)** 와 **excludedItems 값**만 비교하면 됨):
```json
{
  "message": "일부 주문은 정상 처리되었고, 일부는 검증에 실패하여 제외되었습니다.",
  "traceId": "(랜덤 UUID)",
  "orderIds": ["...", "...", "...", "..."],
  "excludedItems": [
    {
      "userId": "T103",
      "itemId": "I104",
      "reason": "INVALID_HEADER_FIELD",
      "message": "USER_ID=T103의 HEADER에 필수 필드(NAME, ADDRESS)가 누락되어 해당 그룹을 배제합니다."
    },
    {
      "userId": "T103",
      "itemId": "I105",
      "reason": "INVALID_HEADER_FIELD",
      "message": "USER_ID=T103의 HEADER에 필수 필드(NAME, ADDRESS)가 누락되어 해당 그룹을 배제합니다."
    }
  ]
}
```

- `orderIds.length == 4` (T101×2, T102×1, T104×1 — T103은 통째로 빠짐)
- `excludedItems.length == 2` (T103의 ITEM 2건)
- **`message`가 실패 메시지가 아니라 "일부 성공" 메시지라는 점이 핵심 포인트** — `orders`도 있고 `excludedItems`도 있는 상태라 완전 성공(`"주문 처리가 완료되었습니다."`)도 완전 실패도 아닌 부분 성공 메시지로 응답한다. `excludedItems`가 하나도 없었다면 완전 성공 메시지가 나온다.

**DB 확인**:
```sql
SELECT USER_ID, COUNT(*) FROM ORDER_TB WHERE USER_ID IN ('T101','T102','T103','T104') GROUP BY USER_ID;
```
→ `T101=2`, `T102=1`, `T104=1` 만 나오고 `T103`은 아예 안 나와야 정상(그룹째로 DB에 안 들어감).

**FTP 확인**: 방금 올라간 파일에 `T101`/`T102`/`T104` 관련 4줄만 있고 `T103` 관련 줄은 없어야 정상.

## 왜 이렇게 나와야 하는가 (설계 근거)

`OrderMapperImpl`은 HEADER를 먼저 `USER_ID` 기준으로 그룹핑하고, 각 그룹을 개별적으로 유효성 검사한다(`classifyHeaders`). `NAME`/`ADDRESS` 중 하나라도 비어 있으면 그 `USER_ID`는 `invalidHeaderReasonByUserId`에 `INVALID_HEADER_FIELD`로 기록되고, 이후 `processItemGroup()`에서 이 맵에 사유가 있으면 **해당 그룹의 ITEM 전체**를 `excludeAll()`로 배제한다(개별 ITEM 단위가 아니라 그룹 단위 배제). 이건 `docs/Common.MD`/설계 원칙에 따라 "개별 데이터 이상은 전체 요청을 실패시키지 않고 배제 처리"한다는 요구사항을 그룹 단위로 구현한 것이다. 다른 그룹(`T101`,`T102`,`T104`)은 `itemElementsByUserId`를 순회하며 독립적으로 처리되므로 T103의 문제와 무관하게 정상적으로 `Order`로 변환되어 DB/FTP까지 그대로 진행된다.

## 예상 로그

`logs/mapping/error.log`에 아래 형식으로 2줄(각 ITEM마다 1줄) 찍혀야 한다:
```
... WARN ... MAPPING_ERROR - 주문 매핑 배제: userId=T103, itemId=I104, reason=INVALID_HEADER_FIELD, message=USER_ID=T103의 HEADER에 필수 필드(NAME, ADDRESS)가 누락되어 해당 그룹을 배제합니다.
... WARN ... MAPPING_ERROR - 주문 매핑 배제: userId=T103, itemId=I105, reason=INVALID_HEADER_FIELD, message=USER_ID=T103의 HEADER에 필수 필드(NAME, ADDRESS)가 누락되어 해당 그룹을 배제합니다.
```
같은 `traceId`로 두 줄 다 찍혀야 하고, `logs/monitoring/monitoring.log`에는 `SUCCESS orderIds=[...4개...]`가 찍혀야 한다(실패가 아니므로).
