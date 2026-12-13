> 데모용 가상 데이터입니다. 실제 ENSAPIA의 기록이나 규정이 아닙니다.

## M-01 [REQUIRED_INFO] 기기 정보
대상: REVIEW, INQUIRY
키: DEVICE
제보자가 쓰는 기기 모델을 확인한다. 없으면 되물어서 받는다.

## M-02 [REQUIRED_INFO] OS 버전
대상: REVIEW, INQUIRY
키: OS_VERSION
안드로이드나 iOS의 버전을 확인한다.

## M-03 [REQUIRED_INFO] 앱 버전
대상: REVIEW, INQUIRY
키: APP_VERSION
설정 화면에 보이는 앱 버전을 확인한다.

## M-04 [REQUIRED_INFO] 재현 방법
대상: REVIEW, INQUIRY
키: REPRO_STEPS
어떤 화면에서 무엇을 눌렀을 때 문제가 생기는지 순서대로 받는다.

## M-05 [ORDER] 확인 순서
대상: REVIEW, INQUIRY
키: ORDER
기기, OS, 앱 버전, 재현 방법 순서로 확인한다.

## M-06 [HANDOFF] 개발팀 전달
대상: INQUIRY
키: HANDOFF
필수 정보가 모이면 개발팀에 티켓으로 넘긴다.

## M-07 [ANSWER_GUIDE] 답변 안내
대상: INQUIRY
키: ANSWER_GUIDE
확인 중이라는 점과 다음 안내 시점을 유저에게 알린다.

## 참고 메모
이 머리말은 조항이 아니다.
