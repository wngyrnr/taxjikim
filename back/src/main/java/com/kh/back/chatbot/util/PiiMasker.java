package com.kh.back.chatbot.util;

import java.util.regex.Pattern;

public final class PiiMasker {

    // 2020년부터 외국인 등록번호는 뒷자리 7번째 숫자가 5~8이다. 내국인(1~4)만 잡으면
    // 외국인 등록번호가 그대로 외부 챗봇 API로 나간다.
    private static final Pattern RRN   = Pattern.compile("\\d{6}\\s?-?\\s?[1-8]\\d{6}");              // 주민등록번호
    private static final Pattern CARD  = Pattern.compile("\\d{4}[- ]?\\d{4}[- ]?\\d{4}[- ]?\\d{4}");  // 카드번호
    // 국가번호(+82)가 붙으면 앞자리 0이 빠지는 국제 표기도 잡는다. 앞자리 0을 무조건 선택적으로
    // 두면 계좌번호 같은 일반 숫자열까지 전화번호로 오매칭하므로, 국가번호가 있을 때만 0 없는
    // 형태를 허용한다.
    private static final Pattern PHONE =
            Pattern.compile("(?:(?:\\+?82[-\\s]?)1[016789]|01[016789])[-\\s]?\\d{3,4}[-\\s]?\\d{4}"); // 휴대전화
    private static final Pattern ACCOUNT = Pattern.compile("\\d{2,6}-\\d{2,6}-\\d{4,8}");            // 계좌번호 (마지막 4자리 이상 → 날짜 2026-10-27 은 걸리지 않는다)
    // 구분자 없이 붙여 쓴 계좌번호(국내 계좌번호는 대개 10~14자리)도 가린다. RRN·CARD·PHONE·ACCOUNT를
    // 먼저 적용한 뒤에 돌리므로, 주민번호·카드번호·전화번호로 이미 마스킹된 숫자는 여기 걸리지 않는다.
    private static final Pattern ACCOUNT_PLAIN = Pattern.compile("(?<!\\d)\\d{10,14}(?!\\d)");
    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+\\.[\\w.]+");

    private PiiMasker() {}

    public static String mask(String text) {
        String result = RRN.matcher(text).replaceAll("[주민번호]");
        result = CARD.matcher(result).replaceAll("[카드번호]");
        result = PHONE.matcher(result).replaceAll("[전화번호]");
        result = ACCOUNT.matcher(result).replaceAll("[계좌번호]");
        result = ACCOUNT_PLAIN.matcher(result).replaceAll("[계좌번호]");
        result = EMAIL.matcher(result).replaceAll("[이메일]");
        return result;
    }
}