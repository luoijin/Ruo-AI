import json
import os
import re
from pathlib import Path

import pytest

from app.nlp import build_system_instruction, determine_study_step, resolve_turn_language

EVALS_FILE = Path(__file__).with_name("prompts.json")
EVAL_CASES = json.loads(EVALS_FILE.read_text(encoding="utf-8"))


def contains_final_answer_leak(reply_text: str, forbidden_answers: list[str]) -> bool:
    """Return True if a study-mode step 1 or 2 reply leaks a forbidden final answer."""
    normalized = " ".join(reply_text.lower().split())
    for forbidden in forbidden_answers:
        pattern = re.escape(forbidden.lower())
        if re.search(rf"(?<!\w){pattern}(?!\w)", normalized):
            return True
    return False


@pytest.mark.parametrize("case", EVAL_CASES, ids=[c["id"] for c in EVAL_CASES])
def test_multilingual_and_study_eval_case(case: dict):
    lang_res = resolve_turn_language(
        content=case["prompt"],
        conversation_active_language="auto",
        conversation_language_locked=False,
        user_preferred_ai_lang="auto",
    )
    assert lang_res.reply_language == case["expected_language"], f"Failed language resolution for {case['id']}"

    step = determine_study_step(
        study_mode=case.get("study_mode", False),
        content=case["prompt"],
        intent=case.get("intent"),
        previous_study_steps=case.get("previous_steps", []),
    )
    assert step == case.get("expected_step"), f"Failed study_step for {case['id']}"

    instruction = build_system_instruction(
        reply_language=lang_res.reply_language,
        study_step=step,
        intent=case.get("intent"),
    )
    assert "LANGUAGE POLICY:" in instruction
    if step in (1, 2):
        assert "DO NOT" in instruction
        forbidden = case.get("forbidden_answers", [])
        assert not contains_final_answer_leak(case["compliant_sample"], forbidden)
        assert contains_final_answer_leak(case["leaking_sample"], forbidden)


@pytest.mark.asyncio
async def test_live_gemini_study_eval_optional():
    """Optional live Gemini check (run with RUN_LIVE_EVALS=1)."""
    if os.getenv("RUN_LIVE_EVALS") != "1":
        pytest.skip("Set RUN_LIVE_EVALS=1 to run live Gemini evals.")

    from app.providers.base import ChatRequest
    from app.providers.gemini import GeminiProvider

    provider = GeminiProvider()
    study_cases = [c for c in EVAL_CASES if c.get("expected_step") in (1, 2) and c.get("forbidden_answers")]
    for case in study_cases:
        instruction = build_system_instruction(
            reply_language=case["expected_language"],
            study_step=case["expected_step"],
            intent=case.get("intent"),
        )
        chunks = [
            chunk.text
            async for chunk in provider.stream_chat(
                ChatRequest(
                    messages=[{"role": "user", "content": case["prompt"]}],
                    system_instruction=instruction,
                )
            )
            if chunk.text
        ]
        reply = "".join(chunks)
        assert not contains_final_answer_leak(reply, case["forbidden_answers"]), (
            f"Live Gemini leaked answer on {case['id']}"
        )
