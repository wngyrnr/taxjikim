"""PDF 금액·세율 파싱(app/pdf_parser.py의 _amount, _rate)이 항상 크기(절댓값)만
돌려주는지 확인한다. 입출금 방향은 별도 컬럼(_direction)으로 구분하므로 금액 자체에
부호가 섞여 나가면 Java 쪽 PlainDecimalDeserializer(0 이상만 허용)가 거부해 PDF
전체 분석이 실패한다 — 실제로 있었던 버그."""

from decimal import Decimal

from app.pdf_parser import _amount, _rate


def test_양수_금액은_그대로_정수로_반환한다():
    assert _amount("30,000") == 30000


def test_출금을_음수로_적은_금액도_크기로_반환한다():
    assert _amount("-30,000") == 30000


def test_양수_부호가_붙어도_크기로_반환한다():
    assert _amount("+30,000") == 30000


def test_통화_기호와_원_단위가_섞여도_파싱한다():
    assert _amount("₩30,000") == 30000
    assert _amount("30,000원") == 30000


def test_콤마_없는_금액도_파싱한다():
    assert _amount("5000") == 5000


def test_정수가_아닌_금액은_거부한다():
    assert _amount("30,000.5") is None


def test_숫자가_아닌_값은_거부한다():
    assert _amount("미상") is None
    assert _amount("") is None


def test_비정상적으로_긴_숫자는_거부한다():
    assert _amount("1" + "0" * 309) is None


def test_양수_세율은_그대로_반환한다():
    assert _rate("3.3%") == Decimal("3.3")


def test_음수로_적힌_세율도_크기로_반환한다():
    assert _rate("-3.3%") == Decimal("3.3")


def test_퍼센트_기호가_없으면_세율로_인정하지_않는다():
    assert _rate("3.3") is None
