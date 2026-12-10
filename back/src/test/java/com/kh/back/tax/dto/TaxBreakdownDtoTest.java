package com.kh.back.tax.dto;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * TaxBreakdownDto의 계산 체인(calculateIncomeBeforeDonation ~ calculateTotalTax)에 대한 회귀 테스트.
 * DB·Spring 컨텍스트 없이 순수 계산 로직만 검증한다.
 */
class TaxBreakdownDtoTest {

    private TaxCalculationInputDto input(long income, long expense, int dependentCount,
                                          long specialDonation, long generalDonation) {
        TaxCalculationInputDto dto = new TaxCalculationInputDto();
        dto.setTaxYear(2026);
        dto.setDependentCount(dependentCount);
        dto.setTotalIncome(BigDecimal.valueOf(income));
        dto.setTotalExpense(BigDecimal.valueOf(expense));
        dto.setSpecialDonationAmount(BigDecimal.valueOf(specialDonation));
        dto.setGeneralDonationAmount(BigDecimal.valueOf(generalDonation));
        return dto;
    }

    private TaxBreakdownDto calculate(TaxCalculationInputDto input) {
        return TaxBreakdownDto.from(input)
                .calculateIncomeBeforeDonation()
                .calculateSpecialDonation()
                .calculateGeneralDonation()
                .calculateIncomeAfterDonation()
                .calculateBasicDeduction()
                .calculateTaxBase()
                .calculateAssessedTax()
                .calculateIncomeTax()
                .calculateLocalIncomeTax()
                .calculateTotalTax();
    }

    @Test
    void 기부금과_부양가족이_없으면_기본공제와_표준세액공제만_적용한다() {
        TaxBreakdownDto result = calculate(input(50_000_000, 10_000_000, 0, 0, 0));

        assertThat(result.getTaxBase()).isEqualByComparingTo("38500000");
        assertThat(result.getAssessedTax()).isEqualByComparingTo("4515000");
        assertThat(result.getIncomeTax()).isEqualByComparingTo("4445000");
        assertThat(result.getLocalIncomeTax()).isEqualByComparingTo("444500");
        assertThat(result.getTotalTax()).isEqualByComparingTo("4889500");
    }

    @Test
    void 특례기부금_인정액을_먼저_차감한_뒤_일반기부금_한도를_계산한다() {
        TaxBreakdownDto result = calculate(input(40_000_000, 0, 1, 5_000_000, 20_000_000));

        assertThat(result.getSpecialDonationAllowed()).isEqualByComparingTo("5000000");
        assertThat(result.getGeneralDonationLimit()).isEqualByComparingTo("10500000");
        assertThat(result.getGeneralDonationAllowed()).isEqualByComparingTo("10500000");
        assertThat(result.getTaxBase()).isEqualByComparingTo("21500000");
        assertThat(result.getTotalTax()).isEqualByComparingTo("2084500");
    }

    @Test
    void 지출이_수입보다_많아도_과세표준과_세액은_0원_미만으로_내려가지_않는다() {
        TaxBreakdownDto result = calculate(input(1_000_000, 5_000_000, 0, 0, 0));

        assertThat(result.getIncomeBeforeDonation()).isEqualByComparingTo("-4000000");
        assertThat(result.getDonationBaseAmount()).isEqualByComparingTo("0");
        assertThat(result.getTaxBase()).isEqualByComparingTo("0");
        assertThat(result.getAssessedTax()).isEqualByComparingTo("0");
        assertThat(result.getTotalTax()).isEqualByComparingTo("0");
    }

    @Test
    void 과세표준_구간_경계를_넘으면_다음_세율과_누진공제를_적용한다() {
        TaxBreakdownDto atLimit = calculate(input(15_500_000, 0, 0, 0, 0));
        TaxBreakdownDto overLimit = calculate(input(15_500_001, 0, 0, 0, 0));

        assertThat(atLimit.getTaxBase()).isEqualByComparingTo("14000000");
        assertThat(atLimit.getTaxRate()).isEqualByComparingTo("0.06");

        assertThat(overLimit.getTaxBase()).isEqualByComparingTo("14000001");
        assertThat(overLimit.getTaxRate()).isEqualByComparingTo("0.15");
    }
}
