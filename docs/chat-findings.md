# 채팅 기능 점검 기록

1:1 상담 채팅(회원 위젯 `ChatWidget` + 관리자 `AdminChatsPage` + WebSocket)을 로컬에서 직접 실행해 점검한 결과다.
조사 2026-11-25, 수정 2026-11-27. 챗봇(`ChatbotPage`)은 대상이 아니다.

## 요약

| 항목 | 상태 |
| --- | --- |
| 1. 종료된 상담의 마지막 메시지를 회원 위젯에서 볼 수 없음 | 해결 (`a3f59c2`) |
| 1-B. 관리자 REST 폴백 전송이 실시간으로 안 가고 읽음 플래그가 덮임 | 해결 (`e90bdab`) |
| 2. 회원이 취소한 대기방 입장 시 잘못된 안내 | 해결 (`e55a677`) |
| 3. 종료된 방에도 WebSocket 핸드셰이크 성공 | 해결 (`f09f8fe`) |
| 4. `ChatMessageDto.isRead`가 JSON에서 `read`로 나감 | 해결 (`00c32a0`) |
| 5. 첫 연결 중에도 "연결이 끊어졌습니다" 경고 | 해결 (`53ba81a`) |
| 6. 관리자 목록 폴링이 방 수만큼 요청을 더 보냄 | 해결 (`{커밋 해시}`) |
| 7. 그 외 작은 것들 | 해결 (`{커밋 해시}`) |

## 실행 환경과 재현 방법

- 백엔드: Spring Boot 4 / Java 17, 로컬 MySQL(`taxjikim`) + 로컬 Redis, 포트 8080

  ```bash
  cd back
  DB_URL="jdbc:mysql://127.0.0.1:3306/taxjikim?useSSL=false&serverTimezone=UTC&allowPublicKeyRetrieval=true" \
    DB_USERNAME=root DB_PASSWORD= sh gradlew bootRun
  ```

  `gradlew`에 실행 권한이 없어(Windows 환경에서 커밋됨) `sh gradlew`로 실행한다. 파일 모드는 바꾸지 않았다.
  팀 DB(192.168.10.16:3306)는 연결되지 않아 로컬 DB를 썼다. 새 로컬 DB는 `back/local/schema.sql` 참고.
- 프런트: `cd front && npm run dev` (5173). `/api`·`/ws`는 8080으로 프록시된다.
- 점검 방법: REST와 WebSocket을 프런트와 같은 경로·형식으로 직접 호출(`ws://localhost:8080/ws/chat/{roomId}`,
  쿠키 인증)하고, 회원 위젯은 브라우저에서 직접 확인했다. `npm run lint`·`npm run build`도 돌렸다.
- 테스트 계정은 로컬 DB에 임시로 넣고 점검 후 삭제했다. 재현할 때는 회원 1명·관리자 1명이 필요하다.

## 정상 동작 확인

| 항목 | 결과 |
| --- | --- |
| 첫 문의 → 대기방 자동 생성 | OK (`POST /chat/messages` → WAITING 방 생성) |
| 관리자 대기목록 조회 / 입장 | OK (WAITING → IN_PROGRESS, adminId 배정) |
| 양방향 실시간 송수신 | OK |
| 접속 시점 즉시 읽음처리 (`9281f10`) | OK — 관리자 미접속 중 쌓인 메시지가 접속 직후 `IS_READ=1` |
| 상담 종료 실시간 전달 | OK (`roomClosed:true` 프레임) |
| 종료된 방 전송 차단 | OK (`CHAT_ROOM_CLOSED`) |
| 하트비트 | OK (`ping` → `pong`) |
| 입력 검증 | OK (빈 내용 `VALIDATION_ERROR`, 깨진 JSON `INVALID_PAYLOAD`) |
| 핸드셰이크 인가 | OK — 비로그인 401 / 남의 방 403 / 없는 방 404 |
| 커서 페이징 | OK (`hasMore`, `nextCursor`) |
| lint / build | 통과 (에러 없음, 경고만) |

## 해결된 항목

### 1. 종료된 상담의 마지막 메시지를 회원이 채팅 위젯에서 볼 수 없었다 — `a3f59c2`

`GET /chat/rooms/me`는 열린 방(WAITING/IN_PROGRESS)만 돌려준다. 그래서 회원이 패널을 닫아 둔 사이에 상담이
종료되면 `room=null` → `roomIdForMessages=null` → `useRoomMessages`가 메시지를 비웠다. 배지를 눌러 패널을
열어도 "궁금한 점을 남겨 주세요"만 보이고 관리자의 마지막 답변과 종료 안내가 사라졌다. 종료 후 새로고침하면
배지조차 0이라 끝까지 알 수 없었다. 당시 확인 경로는 마이페이지 > 상담 내역뿐이었다.

수정은 `front/src/stores/useChatStore.js`의 `useMemberChat`에만 들어갔다. 열린 방이 없으면 종료 상담 최신
1건을 보고, 안읽은 메시지가 남아 있을 때만 표시 대상으로 잡은 뒤 그 자리에서 읽음 처리한다. 배지 기준도 그
방을 포함하도록 넓혔다. 패널을 닫으면 잊어버려서 다음에 열면 새 상담 화면으로 돌아간다.

브라우저 검증: 배지 2 → 패널 열면 답변·종료 안내 표시 → `IS_READ` 반영 → 배지 0 → 닫았다 열면 새 상담 화면.

### 1-B. 관리자의 REST 폴백 전송이 실시간으로 전달되지 않고 읽음 플래그가 덮였다 — `e90bdab`

`useRoomMessages.send`는 소켓이 `OPEN`이 아니면 REST로 폴백한다(`useChatSocket.js`의 `sendText`가 false).
입장 직후 핸드셰이크 전, 재연결 백오프 대기(1·2·4·8·16초, 최대 5회), 재연결 포기 후, 선택한 방이 바뀌는 순간이
해당된다. 회원 위젯은 끊김 중 보내기 버튼이 막혀 있어, 실질적으로 관리자 경로다.

그때 두 가지 문제가 있었다.

1. REST 전송 경로(`ChatApiController`·`AdminChatApiController`)는 `chatService.sendMessage`만 호출하고
   소켓 푸시(`deliverToCounterpart`)를 거치지 않았다. 회원 패널이 열려 있어도 화면에 뜨지 않았다.
   (패널이 닫혀 있으면 SSE `chat-unread`로 배지가 올라가 다음에 열 때 보였다.)
2. 이어서 소켓으로 다른 메시지가 전달되면 `markMessagesAsRead(roomId, readerId)`가 메시지 범위 없이 방 전체를
   읽음 처리해, 회원이 못 본 메시지까지 `IS_READ=1`이 됐다. 배지로 알 기회까지 사라진다.

수정은 전송 경로를 하나로 합쳤다. `ChatMessageSentEvent`를 추가하고 `ChatServiceImpl.sendMessage`가 커밋 후
발행하면 `ChatWebSocketHandler`가 전달한다. 소켓 핸들러의 직접 전달 호출은 제거했다(중복 전달 방지). 그리고
전달에 성공한 메시지 1건만 읽음 처리하도록 `markMessageAsRead`를 추가했다. 접속 시점의 backlog 일괄 처리는
그대로 뒀다 — 그 시점에는 클라이언트가 메시지를 전체 재조회하므로 방 전체를 읽음 처리하는 게 맞다.

**이 구조에서 주의할 점**

- `@TransactionalEventListener(AFTER_COMMIT)`는 트랜잭션이 없으면 이벤트를 조용히 버린다. 지금
  `sendMessage` 호출 경로는 모두 `@Transactional`이지만(`insertCloseNotice`도 같은 구조), 트랜잭션 밖에서
  호출하는 곳이 생기면 그 메시지는 전달되지 않는다.
- 전달이 커밋 이후 리스너로 옮겨가서, 전달 중 생긴 예외는 보낸 사람에게 `ERROR` 프레임으로 돌아가지 않는다
  (`handleTextMessage`의 try/catch 밖). 로그로만 남는다 — 의도한 절충이다. 저장 실패 에러는 그대로 돌아간다.

### 2. 회원이 취소한 대기방에 관리자가 입장하면 잘못된 안내가 떴다 — `e55a677`

```
회원이 WAITING 방 취소 → 관리자 입장 시도 → 409 ROOM_ALREADY_CLAIMED
서버 메시지: "이미 다른 상담으로 처리 중이거나 대기 상태가 아닙니다."
프런트 표시: "이미 다른 관리자가 입장한 상담방입니다."   ← 사실과 다름
```

`useChatStore.js`의 `useAdminChat.open`에서 `ROOM_ALREADY_CLAIMED`를 "다른 관리자가 입장"으로 단정하고
있었다. 서버 메시지는 이미 두 상황(다른 관리자가 먼저 입장 / 회원이 취소해 대기 상태가 아님)을 모두
포괄하므로, 서버 메시지를 그대로 보여주도록 바꿨다. 코드별 메시지 분기(`ROOM_NOT_WAITING` 등)는 하지
않았다 — 서버 메시지 자체가 두 경우를 정확히 설명하고 있어 추가 분기가 필요하지 않았다.

### 3. 종료된(CLOSED) 방에도 WebSocket 핸드셰이크가 성공했다 — `f09f8fe`

`ChatHandshakeInterceptor`는 방 존재와 소유자만 보고 `STATUS`는 확인하지 않았다. CLOSED 방에 연결이 열리고
`afterConnectionEstablished`의 읽음 처리까지 실행됐다. 프런트는 CLOSED 방에 연결하지 않아 화면 문제는 없었지만
API 레벨에서는 열려 있었다.

`beforeHandshake`의 소유자 확인 다음 단계로 `STATUS == CLOSED`면 409로 거절하는 검사를 추가했다. 로그인
플로우를 거친 실제 브라우저/WebSocket 재현은 하지 않았고, 회귀 테스트(`ChatHandshakeInterceptorTest`,
`3871b8b`)로 CLOSED 방 거절과 기존 정상 동작(IN_PROGRESS 방 회원 입장 허용)을 확인했다. 수정 전 코드에
같은 테스트를 돌려 실제로 실패하는 것도 확인했다. `back/src/test/`는 기본적으로 git 추적 대상이 아니라서
(`.gitignore`) 이 파일만 강제로 추가했다(`chatbot-recovery.md`의 `ChatbotRecoveryTest`와 같은 방식).

### 4. `ChatMessageDto.isRead`가 JSON에서 `read`로 나갔다 — `00c32a0`

응답 실측: `{"content":"...","messageId":1344,"read":false,...}`. 반면 프런트의 낙관적 갱신 메시지
(`useChatStore.js`의 `useRoomMessages.send`)는 `isRead: false`로 만든다 → 키가 다르다. 지금은 이 값을 읽는
곳이 없어 증상이 없지만, 읽음 표시를 붙이는 순간 어긋난다.

원인은 Lombok이 boolean 필드 `isRead`에 만드는 getter 이름이 `isRead()`인데, Jackson은 boolean getter의
`is` 접두사를 항상 떼어내 JSON 키를 `read`로 만들기 때문이다. Lombok 기본 getter 생성을 끄고
(`@Getter(AccessLevel.NONE)`) `@JsonGetter("isRead")`를 붙인 getter를 직접 선언해 키를 `isRead`로 맞췄다.
MyBatis는 getter가 아니라 setter(`setRead`, Lombok이 그대로 생성)로 컬럼을 매핑하므로 이 변경과 무관하다.
프런트는 이 값을 읽는 곳이 없어 수정하지 않았다.

회귀 테스트(`ChatMessageDtoTest`)로 직렬화한 JSON에 `isRead` 키가 있고 `read` 키는 없는지 확인했다.
수정 전 코드로 같은 테스트를 돌려 실제로 실패하는 것도 확인했다.

### 5. 첫 연결 중에도 "연결이 끊어졌습니다" 경고가 떴다 — `53ba81a`

`ChatWidget.jsx`의 `disconnected = hasActiveRoom && !connected`는 패널을 연 순간부터 소켓이 열릴 때까지
true였다 → 그 사이 빨간 경고가 깜빡였다. 같은 상태를 관리자 화면은 "연결 중입니다…"로 표시하고 있어 둘이
달랐다.

소켓이 한 번도 연결된 적이 있는지를 상태(`hasConnectedOnce`)로 따로 들고, 연결된 적이 없으면 "연결
중입니다…"(`connecting`), 연결된 뒤에 끊기면 "연결이 끊어졌습니다…"(`disconnected`)로 나눠 보여준다.
전송 버튼 비활성화는 기존처럼 연결 여부(`notConnected`) 기준으로 유지했다 — 최초 연결 중에도 보낼 수
없는 건 맞다.

lint(`npm run lint`)·build(`npm run build`) 통과 확인. 로컬 백엔드·프런트를 띄우고 테스트 회원으로
브라우저에서 직접 확인했다 — room이 있는 상태로 패널을 처음 열면(소켓이 아직 안 열렸을 때) 경고 없이
"연결 중입니다…" 계열 문구만 보이고, 백엔드를 강제로 내려 실제로 끊었을 때는 기존처럼 "연결이
끊어졌습니다. 다시 연결 중입니다…" 경고와 함께 보내기 버튼이 막히는 것을 확인했다.

### 6. 관리자 목록 폴링이 방 수만큼 요청을 더 보냈다 — `{커밋 해시}`

`useChatStore.js`의 `useAdminChat` — 8초마다 목록을 새로 받고, 그 결과로 `unreadByRoom`을 방마다 1건씩
(`getAdminRoomUnreadCount`) 조회했다. 담당 방 10개면 8초마다 11개 요청. 기존 합계 API
(`GET /api/v1/admin/chat/unread-count`)는 합계만 줘서 방별 배지를 대체하지 못했다.

방별 안읽은 수를 한 번에 주는 엔드포인트를 추가했다. `ChatMapper.countUnreadByRoomsForAdmin`이
`chat_messages`를 `chat_rooms`와 조인해 담당 관리자의 `IN_PROGRESS` 방 전체를 `ROOM_ID`로 `GROUP BY`해
한 번의 쿼리로 돌려준다(안읽은 메시지가 없는 방은 결과에서 빠진다 — 0으로 간주). 이를
`ChatService.getUnreadCountsForAdmin`이 `Map<Long, Long>`으로 모아 `GET
/api/v1/admin/chat/rooms/unread-counts`로 노출하고, 프런트의 `getAdminRoomUnreadCounts`가 이 엔드포인트를
한 번만 호출하도록 `useAdminChat`의 `Promise.all` 반복 호출을 대체했다. 기존 방별 엔드포인트
(`GET /rooms/{roomId}/unread-count`)는 다른 곳에서 쓰지 않아 그대로 뒀다.

브라우저로 직접 실행해 확인하지는 않았다(코드·쿼리 기준 수정). 백엔드 컴파일(`gradlew compileJava`), 프런트
lint(`npm run lint`)·build(`npm run build`) 통과는 확인했다.

### 7. 그 외 작은 것들 — `{커밋 해시}`

- 관리자 화면은 훅이 주는 `messagesError`를 표시하지 않아 관리자가 전송 실패(예: 재연결 5회 실패)를 알 방법이
  없었다. 보내기 자체를 막는 건 의도한 동작이다 — `useRoomMessages.send`가 소켓이 끊겨 있으면 REST로
  폴백해(`1-B` 참고) 관리자는 끊긴 동안에도 보낼 수 있어야 한다. `AdminChatsPage.jsx`에서 `messagesError`를
  구독해 회원 위젯과 같은 방식(`chat-warn`)으로 보여주도록 추가했다.
- `useChatSocket.js`: 최신 콜백을 담는 `handlersRef.current = {...}` 대입이 렌더 중에 실행돼 oxlint가
  `react(refs)` 경고를 냈다. 같은 대입을 `useEffect`(의존성 배열 없음, 매 렌더 후 실행)로 옮겼다 — 동작은
  그대로고(여전히 매 렌더 후 최신 콜백으로 갱신됨) 렌더 중 ref 접근만 없앴다.
- 회원 입력창 `maxLength`를 관리자 입력창·서버 한도와 같은 1000으로 맞췄다(기존 500).

lint(`npm run lint`)·build(`npm run build`) 통과 확인 — `useChatSocket.js`의 `react(refs)` 경고가 사라진 것도
lint 출력으로 확인했다. 브라우저로 직접 띄워 확인하지는 않았다.
