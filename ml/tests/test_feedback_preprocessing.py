"""추가 학습 후보 정리(scripts/feedback_preprocessing.py)에 대한 회귀 테스트."""

from pathlib import Path

from scripts.feedback_preprocessing import filter_feedback, normalized, write_feedback_review


def approved_row(sample_id: str, description: str, category_code: str) -> dict[str, str]:
    return {
        "sample_id": sample_id,
        "group_id": sample_id,
        "description": description,
        "category_code": category_code,
        "review_status": "APPROVED",
    }


BASE_ROWS = [
    {"description": "스타벅스 강남점", "category_code": "FOOD_CAFE"},
    {"description": "GS25 편의점", "category_code": "CONVENIENCE"},
]


def test_새로운_설명과_카테고리는_그대로_승인한다():
    row = approved_row("s1", "교보문고 강남점", "FOOD_CAFE")

    accepted, excluded = filter_feedback(BASE_ROWS, [row])

    assert accepted == [row]
    assert excluded == []


def test_기본_자료에_없는_카테고리_코드는_판정하지_않고_그대로_둔다():
    row = approved_row("s1", "새로운 가게", "UNKNOWN_CODE")

    accepted, excluded = filter_feedback(BASE_ROWS, [row])

    assert accepted == [row]
    assert excluded == []


def test_승인_대기중인_후보는_판정하지_않고_그대로_둔다():
    row = {**approved_row("s1", "교보문고 강남점", "FOOD_CAFE"), "review_status": "PENDING"}

    accepted, excluded = filter_feedback(BASE_ROWS, [row])

    assert accepted == [row]
    assert excluded == []


def test_기본_자료와_같은_설명에_다른_카테고리는_충돌로_제외한다():
    row = approved_row("s2", "스타벅스 강남점", "CONVENIENCE")

    accepted, excluded = filter_feedback(BASE_ROWS, [row])

    assert accepted == []
    assert len(excluded) == 1
    assert excluded[0]["reason"] == "카테고리 충돌"
    assert excluded[0]["detail"] == "CONVENIENCE, FOOD_CAFE"


def test_기본_자료와_같은_설명_같은_카테고리는_중복으로_제외한다():
    row = approved_row("s3", "스타벅스 강남점", "FOOD_CAFE")

    accepted, excluded = filter_feedback(BASE_ROWS, [row])

    assert accepted == []
    assert excluded == [{
        "sample_id": "s3",
        "description": "스타벅스 강남점",
        "category_code": "FOOD_CAFE",
        "reason": "중복",
        "detail": "동일한 설명과 카테고리",
    }]


def test_기본_자료에_없는_설명을_후보끼리_다른_카테고리로_제안하면_둘_다_제외한다():
    row_a = approved_row("s4", "새로운가게", "FOOD_CAFE")
    row_b = approved_row("s5", "새로운가게", "CONVENIENCE")

    accepted, excluded = filter_feedback(BASE_ROWS, [row_a, row_b])

    assert accepted == []
    assert [item["reason"] for item in excluded] == ["카테고리 충돌", "카테고리 충돌"]


def test_후보끼리_같은_설명과_카테고리를_반복하면_처음만_승인한다():
    row_a = approved_row("s6", "또다른가게", "FOOD_CAFE")
    row_b = approved_row("s7", "또다른가게", "FOOD_CAFE")

    accepted, excluded = filter_feedback(BASE_ROWS, [row_a, row_b])

    assert accepted == [row_a]
    assert len(excluded) == 1
    assert excluded[0]["reason"] == "중복"


def test_normalized은_전각문자를_반각으로_바꾸고_공백을_정리한_뒤_대소문자를_없앤다():
    assert normalized("  GS25   Mart  ") == "gs25 mart"
    assert normalized("ＡＢＣ") == "abc"


def test_write_feedback_review는_제외_내역이_없고_기존_파일도_없으면_만들지_않는다(tmp_path: Path):
    incoming_dir = tmp_path / "expense" / "user_approved"
    incoming_dir.mkdir(parents=True)

    write_feedback_review(incoming_dir, [])

    assert not (tmp_path / "expense" / "user_approved_review.csv").exists()


def test_write_feedback_review는_제외_내역을_CSV로_저장하고_다음_호출에서_비우면_덮어쓴다(tmp_path: Path):
    incoming_dir = tmp_path / "expense" / "user_approved"
    incoming_dir.mkdir(parents=True)
    review_path = tmp_path / "expense" / "user_approved_review.csv"
    excluded = [{
        "sample_id": "s3",
        "description": "스타벅스 강남점",
        "category_code": "FOOD_CAFE",
        "reason": "중복",
        "detail": "동일한 설명과 카테고리",
    }]

    write_feedback_review(incoming_dir, excluded)

    assert review_path.exists()
    assert "스타벅스 강남점" in review_path.read_text(encoding="utf-8-sig")

    write_feedback_review(incoming_dir, [])

    content = review_path.read_text(encoding="utf-8-sig")
    assert "스타벅스 강남점" not in content
    assert "sample_id" in content
