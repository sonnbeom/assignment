# 시나리오 2 — 운송회사 전송 배치 (5분 주기 스케줄러)

## 흐름
1. 5분마다 스케줄러 실행 (Scheduler + JDBC Target)
2. `ORDER_TB`에서 `APPLICANT_KEY` + `STATUS = 'N'` 조건으로 **미전송 주문 조회**
3. 조회된 주문을 운송회사 스키마로 변환하여 `SHIPMENT_TB`에 적재
4. **적재 성공 건에 한해** `ORDER_TB.STATUS`를 `'Y'`로 업데이트 (실패 건은 STATUS 유지 → 다음 배치에서 재시도되도록)

## SHIPMENT_TB 적재 시 특이사항
- 정확한 컬럼 타입/제약조건은 `schema/ddl.sql` 참고
- `SHIPMENT_ID`: **자동 채번이 아니므로 지원자가 직접 생성**해야 함. 형식: 알파벳 대문자 1개 + 숫자 3개 (예: A113)
- `APPLICANT_KEY`: 발급받은 지원자 키를 고정 삽입
- 매핑 대상 컬럼(PPT 기준 참고, 실제는 DDL 우선): `SHIPMENT_ID`, `APPLICANT_KEY`, `ORDER_ID`, `ITEM_ID`, `ADDRESS`

## 설계 시 고려사항
- **멱등성**: 배치가 중복 실행되거나 재시작돼도 같은 주문이 SHIPMENT_TB에 중복 적재되지 않아야 함
- **부분 실패 처리**: 조회된 주문 중 일부만 적재에 실패할 경우, 성공/실패 건을 구분해서 처리 (전체 롤백 대신 건별 처리 권장)
- **스케줄링 방식**: 사용 언어/프레임워크에 맞는 스케줄러 선택 (예: Java의 `@Scheduled`, Node의 `node-cron`, Python의 `APScheduler` 등) — 실제 채택한 스택에 맞춰 CLAUDE.md 스택 항목에 기록
- 시나리오1에서 적재된 주문(`STATUS='N'`)이 이 배치의 조회 대상이 되므로, 두 시나리오 간 데이터 흐름 연결을 코드/문서에서 명확히 표현할 것