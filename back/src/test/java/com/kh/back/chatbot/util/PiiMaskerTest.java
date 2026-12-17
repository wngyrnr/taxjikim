package com.kh.back.chatbot.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 챗봇에 입력된 텍스트는 외부 LLM API로 그대로 전달되므로, 여기서 놓치면 실제 개인정보가
 * 제3자 서비스로 나간다. 이미 실제로 놓치고 있던 패턴(하이픈 없는 계좌번호, 외국인 등록번호,
 * 국가번호가 붙은 전화번호)을 포함해 확인한다.
 */
class PiiMaskerTest {

    @Test
    void 내국인_주민등록번호를_가린다() {
        assertThat(PiiMasker.mask("주민번호 900101-1234567 입니다"))
                .isEqualTo("주민번호 [주민번호] 입니다");
    }

    @Test
    void 외국인_등록번호도_가린다() {
        // 2020년부터 외국인 등록번호는 뒷자리 7번째 숫자가 5~8이다.
        assertThat(PiiMasker.mask("외국인등록번호 900101-5234567"))
                .isEqualTo("외국인등록번호 [주민번호]");
    }

    @Test
    void 카드번호를_가린다() {
        assertThat(PiiMasker.mask("카드번호 1234-5678-1234-5678"))
                .isEqualTo("카드번호 [카드번호]");
    }

    @Test
    void 하이픈_있는_휴대전화번호를_가린다() {
        assertThat(PiiMasker.mask("연락처 010-1234-5678")).isEqualTo("연락처 [전화번호]");
    }

    @Test
    void 국가번호가_붙은_휴대전화번호도_가린다() {
        assertThat(PiiMasker.mask("연락처 +82-10-1234-5678")).isEqualTo("연락처 [전화번호]");
    }

    @Test
    void 하이픈_있는_계좌번호를_가린다() {
        assertThat(PiiMasker.mask("계좌번호 110-1234-5678")).isEqualTo("계좌번호 [계좌번호]");
    }

    @Test
    void 하이픈_없이_붙여_쓴_계좌번호도_가린다() {
        assertThat(PiiMasker.mask("제 계좌번호는 11012345678이에요"))
                .isEqualTo("제 계좌번호는 [계좌번호]이에요");
    }

    @Test
    void 날짜는_계좌번호로_오인하지_않는다() {
        assertThat(PiiMasker.mask("2026-10-27에 입금됐어요")).isEqualTo("2026-10-27에 입금됐어요");
    }

    @Test
    void 짧은_숫자는_계좌번호로_오인하지_않는다() {
        assertThat(PiiMasker.mask("올해는 2026년이고 지출은 120000원이에요"))
                .isEqualTo("올해는 2026년이고 지출은 120000원이에요");
    }

    @Test
    void 이메일을_가린다() {
        assertThat(PiiMasker.mask("연락처 test@example.com")).isEqualTo("연락처 [이메일]");
    }

    @Test
    void 이미_다른_패턴으로_가려진_숫자는_계좌번호로_다시_가리지_않는다() {
        // 주민번호(13자리)가 먼저 가려지므로, 그 뒤에 남는 숫자가 없어 계좌번호 패턴에 다시 걸리지 않는다.
        String result = PiiMasker.mask("주민번호 9001011234567");
        assertThat(result).isEqualTo("주민번호 [주민번호]");
    }
}
