import re

_FULL_SOLUTION_PATTERNS = [
    re.compile(r"\b(?:show|give|tell)\s+(?:me\s+)?(?:the\s+)?full\s+(?:solution|walkthrough|answer)\b", re.IGNORECASE),
    re.compile(r"\bfull\s+(?:solution|walkthrough)\b", re.IGNORECASE),
    re.compile(r"\bjust\s+(?:give|tell|show)\s+(?:me\s+)?(?:the\s+)?(?:final\s+)?answer\b", re.IGNORECASE),
    re.compile(r"\b(?:buong|kumpletong)\s+(?:solusyon|paliwanag)\b", re.IGNORECASE),
    re.compile(r"\b(?:ibigay|sabihin)\s+(?:na\s+)?(?:ang\s+)?(?:tamang\s+)?sagot\b", re.IGNORECASE),
    re.compile(r"\b(?:kompletong|tibuok)\s+(?:solusyon|tubag)\b", re.IGNORECASE),
    re.compile(r"\bihatag\s+(?:na\s+)?(?:ang\s+)?tubag\b", re.IGNORECASE),
]


def is_full_solution_request(content: str, intent: str | None = None) -> bool:
    if intent == "solve":
        return True
    return any(p.search(content) for p in _FULL_SOLUTION_PATTERNS)


def determine_study_step(
    *,
    study_mode: bool,
    content: str,
    intent: str | None,
    previous_study_steps: list[int | None],
) -> int | None:
    """Compute the 3-step study ladder index (1=nudge, 2=scaffold, 3=full walkthrough).

    Steps 1 and 2 withhold the final answer; step 3 is reached only when explicitly
    requested or after two misses/attempts (previous steps 1 -> 2 -> 3).
    """
    if not study_mode:
        return None

    if is_full_solution_request(content, intent=intent):
        return 3

    last_step = previous_study_steps[-1] if previous_study_steps else None
    if last_step is None or last_step >= 3:
        return 1
    if last_step == 1:
        return 2
    return 3
