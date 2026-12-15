"""수입 분류(app/income_classifier.py)의 미분류 기준에 대한 회귀 테스트.
expense_classifier와 같은 기준을 쓰지만, 카테고리가 2개뿐일 때 decision_function이
스칼라 하나만 돌려주는 사이킷런 이진분류 특유의 동작까지 확인한다."""

import numpy as np
import pytest

from app.income_classifier import CLASSIFICATION_LIMITS, classify_descriptions


class FakeMultiClassModel:
    """카테고리 3개 이상일 때처럼 클래스별 점수 배열을 그대로 돌려주는 가짜 모델."""

    def __init__(self, scores, classes):
        self._scores = scores
        self.classes_ = np.array(classes)

    def decision_function(self, descriptions):
        assert len(descriptions) == 1
        return np.array([self._scores])


class FakeBinaryModel:
    """카테고리가 2개뿐일 때 사이킷런이 그렇듯, 샘플 하나당 점수 하나(스칼라)만 돌려준다."""

    def __init__(self, score, classes):
        self._score = score
        self.classes_ = np.array(classes)

    def decision_function(self, descriptions):
        assert len(descriptions) == 1
        return np.array([self._score])


def test_빈_설명은_모델을_부르지_않고_바로_미분류로_반환한다():
    model = FakeMultiClassModel([0.9, 0.1], ["SALARY", "GIFT"])

    result = classify_descriptions(model, [""])[0]

    assert result == {
        "category": "UNCLASSIFIED",
        "predicted_category": None,
        "score": None,
        "gap": None,
        "reason": "설명 없음",
    }


def test_카테고리가_셋_이상이면_expense와_동일하게_분류한다():
    min_score, min_gap = CLASSIFICATION_LIMITS
    # B만 확실히 높고(점수·격차 모두 기준 통과), 나머지 둘은 0으로 동률.
    model = FakeMultiClassModel([0.0, min_score + min_gap + 0.2, 0.0], ["A", "B", "C"])

    result = classify_descriptions(model, ["프리랜서 정산"])[0]

    assert result["category"] == "B"
    assert result["reason"] == ""


def test_카테고리가_2개뿐이면_스칼라_점수를_2개짜리_배열로_펼쳐서_계산한다():
    # 양수는 두 번째 클래스 쪽으로 분류되고, 격차는 점수의 절댓값의 2배다.
    model = FakeBinaryModel(0.5, ["EXPENSE_LIKE", "INCOME_LIKE"])

    result = classify_descriptions(model, ["입금"])[0]

    assert result["predicted_category"] == "INCOME_LIKE"
    assert result["score"] == pytest.approx(0.5)
    assert result["gap"] == pytest.approx(1.0)
    assert result["category"] == "INCOME_LIKE"


def test_카테고리가_2개뿐이고_점수가_음수면_첫_번째_클래스로_분류한다():
    model = FakeBinaryModel(-0.5, ["EXPENSE_LIKE", "INCOME_LIKE"])

    result = classify_descriptions(model, ["출금"])[0]

    assert result["predicted_category"] == "EXPENSE_LIKE"
    assert result["score"] == pytest.approx(0.5)
    assert result["gap"] == pytest.approx(1.0)


def test_이진_분류여도_점수가_기준_미달이면_미분류한다():
    # 펼친 뒤 점수는 0.05, 격차는 0.1 — 둘 다 기준(0.10, 0.75) 미달.
    model = FakeBinaryModel(0.05, ["A", "B"])

    result = classify_descriptions(model, ["애매한 입금"])[0]

    assert result["category"] == "UNCLASSIFIED"
    assert result["reason"] == "최고 점수 부족, 1·2위 차이 부족"


def test_카테고리가_하나뿐이면_오류를_던진다():
    model = FakeMultiClassModel([0.9], ["ONLY_ONE"])

    with pytest.raises(ValueError):
        classify_descriptions(model, ["설명"])
