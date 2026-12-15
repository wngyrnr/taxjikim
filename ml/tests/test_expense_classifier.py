"""지출 분류(app/expense_classifier.py)의 미분류 기준에 대한 회귀 테스트.
실제 학습된 모델 대신, decision_function과 classes_만 흉내 낸 가짜 모델을 쓴다."""

import numpy as np
import pytest

from app.expense_classifier import CLASSIFICATION_LIMITS, classify_descriptions


class FakeModel:
    """decision_function이 미리 정해둔 점수를 그대로 돌려주는 가짜 LinearSVC."""

    def __init__(self, scores, classes):
        self._scores = scores
        self.classes_ = np.array(classes)

    def decision_function(self, descriptions):
        assert len(descriptions) == 1
        return np.array([self._scores])


def test_빈_설명은_모델을_부르지_않고_바로_미분류로_반환한다():
    model = FakeModel([0.9, 0.1], ["FOOD", "TRANSPORT"])

    result = classify_descriptions(model, ["   "])[0]

    assert result == {
        "category": "UNCLASSIFIED",
        "predicted_category": None,
        "score": None,
        "gap": None,
        "reason": "설명 없음",
    }


def test_최고_점수와_1_2위_차이가_기준을_넘으면_정상_분류된다():
    min_score, min_gap = CLASSIFICATION_LIMITS
    # B만 확실히 높고(점수·격차 모두 기준 통과), 나머지 둘은 0으로 동률.
    model = FakeModel([0.0, min_score + min_gap + 0.2, 0.0], ["A", "B", "C"])

    result = classify_descriptions(model, ["스타벅스 강남점"])[0]

    assert result["category"] == "B"
    assert result["predicted_category"] == "B"
    assert result["reason"] == ""


def test_최고_점수가_기준_미달이면_미분류한다():
    model = FakeModel([0.05, -0.9], ["A", "B"])  # 점수 0.05 < 0.10, 격차 0.95 ≥ 0.75

    result = classify_descriptions(model, ["알 수 없는 거래"])[0]

    assert result["category"] == "UNCLASSIFIED"
    assert result["predicted_category"] == "A"
    assert result["reason"] == "최고 점수 부족"


def test_1_2위_점수_차이가_기준_미달이면_미분류한다():
    model = FakeModel([0.5, 0.49], ["A", "B"])  # 점수 0.5 ≥ 0.10, 격차 0.01 < 0.75

    result = classify_descriptions(model, ["애매한 거래"])[0]

    assert result["category"] == "UNCLASSIFIED"
    assert result["predicted_category"] == "A"
    assert result["reason"] == "1·2위 차이 부족"


def test_점수와_격차가_모두_기준_미달이면_사유를_함께_반환한다():
    model = FakeModel([0.05, 0.04], ["A", "B"])

    result = classify_descriptions(model, ["아주 애매한 거래"])[0]

    assert result["category"] == "UNCLASSIFIED"
    assert result["reason"] == "최고 점수 부족, 1·2위 차이 부족"


def test_카테고리가_하나뿐이면_오류를_던진다():
    model = FakeModel([0.9], ["ONLY_ONE"])

    with pytest.raises(ValueError):
        classify_descriptions(model, ["설명"])


def test_점수에_무한대나_NaN이_있으면_오류를_던진다():
    model = FakeModel([float("nan"), 0.5], ["A", "B"])

    with pytest.raises(ValueError):
        classify_descriptions(model, ["설명"])
