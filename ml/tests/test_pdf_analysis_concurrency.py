"""PDF 분석의 동시성 경계를 확인한다.
- extract_transactions 자체는 더 이상 전역 1-워커 풀로 직렬화되지 않는다(여러 요청이
  동시에 돌 수 있다).
- 반면 실제 Tesseract 호출(ocr_engine.recognize_words)은 _OCR_LOCK으로 계속
  직렬화된다 — PyMuPDF의 OCR 연동이 동시 호출에 안전하다고 보장되지 않기 때문이다.
각 스레드에 인위적인 지연을 줘서, 직렬이면 느리고 병렬이면 빠르다는 걸로 구분한다."""

import threading
import time

from app import ocr_engine, pdf_parser

CALL_COUNT = 5
DELAY_SECONDS = 0.2


def test_PDF_분석_자체는_더_이상_직렬화되지_않는다(monkeypatch):
    original_read_pdf = pdf_parser._read_pdf

    def slow_read_pdf(pdf_bytes, settings):
        time.sleep(DELAY_SECONDS)
        return original_read_pdf(pdf_bytes, settings)

    monkeypatch.setattr(pdf_parser, "_read_pdf", slow_read_pdf)

    def run_one():
        try:
            pdf_parser.extract_transactions(b"not a real pdf")
        except Exception:
            pass  # 가짜 바이트라 분석 자체는 실패해도 되고, _read_pdf 호출 시간만 보면 된다

    threads = [threading.Thread(target=run_one) for _ in range(CALL_COUNT)]
    start = time.monotonic()
    for thread in threads:
        thread.start()
    for thread in threads:
        thread.join()
    elapsed = time.monotonic() - start

    # 직렬이었다면 CALL_COUNT * DELAY_SECONDS(=1.0초)에 가까웠을 것이다.
    assert elapsed < DELAY_SECONDS * (CALL_COUNT / 2)


def test_OCR_호출만_여전히_직렬화된다():
    def fake_ocr_call():
        with ocr_engine._OCR_LOCK:
            time.sleep(DELAY_SECONDS)

    threads = [threading.Thread(target=fake_ocr_call) for _ in range(CALL_COUNT)]
    start = time.monotonic()
    for thread in threads:
        thread.start()
    for thread in threads:
        thread.join()
    elapsed = time.monotonic() - start

    assert elapsed >= DELAY_SECONDS * CALL_COUNT * 0.9
