① ORDER_TB INSERT (STATUS = NULL)
│
├─ 실패 → 응답: FAILURE
│
▼ 성공
② FTP 전송 시도 (타임아웃 O)
│
├─ 성공 → UPDATE STATUS = 'N' → 응답: SUCCESS
│
└─ 실패
│
▼
③ 재시도 (2~3회, 동기, 짧은 타임아웃)
│
├─ 성공 → UPDATE STATUS = 'N' → 응답: SUCCESS
│
└─ 모두 실패
│
▼
STATUS는 NULL 그대로 둠 (스케줄러가 절대 못 건드림)
│
▼
강한 로그(ERROR) 기록: "ORDER_ID=X 영수증 실패, 관리 필요"
│
▼
응답: FAILURE