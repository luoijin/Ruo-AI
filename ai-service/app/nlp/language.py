import re
from dataclasses import dataclass

SUPPORTED_LANGUAGES = {"auto", "en", "tl-PH", "taglish", "ceb", "ceb-en"}

_OVERRIDE_PATTERNS: list[tuple[re.Pattern[str], str]] = [
    (
        re.compile(
            r"\b(?:reply|answer|explain|respond|write|speak|talk|switch|gamitin|use)\s+(?:to\s+me\s+)?(?:in|sa)\s+(?:bisaya[- ]english|bislish)\b",
            re.IGNORECASE,
        ),
        "ceb-en",
    ),
    (
        re.compile(r"\b(?:in|sa)\s+(?:bisaya[- ]english|bislish)\b", re.IGNORECASE),
        "ceb-en",
    ),
    (
        re.compile(
            r"\b(?:reply|answer|explain|respond|write|speak|talk|switch|use|tubag|tubaga|pasabot|pasabta|isulti)\s+(?:to\s+me\s+)?(?:in|sa)\s+(?:bisaya|cebuano|binisaya)\b",
            re.IGNORECASE,
        ),
        "ceb",
    ),
    (
        re.compile(r"\b(?:in|sa)\s+(?:bisaya|cebuano|binisaya)\b", re.IGNORECASE),
        "ceb",
    ),
    (
        re.compile(
            r"\b(?:reply|answer|explain|respond|write|speak|talk|switch|use|sagutin|sagot|paliwanag|ipaliwanag)\s+(?:to\s+me\s+)?(?:in|sa)\s+taglish\b",
            re.IGNORECASE,
        ),
        "taglish",
    ),
    (
        re.compile(r"\b(?:in|sa)\s+taglish\b", re.IGNORECASE),
        "taglish",
    ),
    (
        re.compile(
            r"\b(?:reply|answer|explain|respond|write|speak|talk|switch|use|sagutin|sagot|paliwanag|ipaliwanag)\s+(?:to\s+me\s+)?(?:in|sa)\s+(?:filipino|tagalog)\b",
            re.IGNORECASE,
        ),
        "tl-PH",
    ),
    (
        re.compile(r"\b(?:in|sa)\s+(?:filipino|tagalog)\b", re.IGNORECASE),
        "tl-PH",
    ),
    (
        re.compile(
            r"\b(?:reply|answer|explain|respond|write|speak|talk|switch|use|sagutin|tubaga)\s+(?:to\s+me\s+)?(?:in|sa)\s+english\b",
            re.IGNORECASE,
        ),
        "en",
    ),
    (
        re.compile(r"\b(?:in|sa)\s+english\b", re.IGNORECASE),
        "en",
    ),
]

_CEBUANO_STRONG = {
    "unsa",
    "unsaon",
    "ngano",
    "nganong",
    "giunsa",
    "kanus-a",
    "kinsa",
    "diin",
    "pila",
    "naa",
    "walay",
    "dili",
    "gyud",
    "jud",
    "gud",
    "kaayo",
    "bitaw",
    "lage",
    "lagi",
    "palihug",
    "palihog",
    "pasabta",
    "sabta",
    "tabangi",
    "lisod",
    "sayon",
    "nindot",
    "gwapo",
    "nako",
    "nimo",
    "namo",
    "ninyo",
    "akoa",
    "imo",
    "karon",
    "ganiha",
    "unya",
    "ugma",
    "kani",
    "kini",
    "kadto",
    "diri",
    "dinhi",
    "didto",
    "ganahan",
    "tungod",
    "busa",
    "bisan",
    "samtang",
    "pagkahuman",
    "ambot",
    "ug",
    "og",
    "mao",
    "maayong",
    "buntag",
    "daghan",
    "gamay",
    "dako",
    "sakto",
    "sayop",
    "pangutana",
    "tubag",
    "tubaga",
    "kinahanglan",
    "mahimo",
    "kay",
    "usa",
}

_TAGALOG_STRONG = {
    "ano",
    "anong",
    "paano",
    "bakit",
    "saan",
    "kailan",
    "sino",
    "magkano",
    "ilan",
    "alin",
    "meron",
    "mayroon",
    "walang",
    "hindi",
    "oo",
    "opo",
    "po",
    "ho",
    "naman",
    "kasi",
    "dahil",
    "ngunit",
    "subalit",
    "datapwat",
    "kailangan",
    "maaari",
    "dapat",
    "paki",
    "pakipaliwanag",
    "ipaliwanag",
    "paliwanag",
    "tulungan",
    "tulong",
    "tanong",
    "sagot",
    "sagutin",
    "sagutan",
    "marunong",
    "mahirap",
    "madali",
    "maganda",
    "mabuti",
    "mali",
    "ngayon",
    "kanina",
    "mamaya",
    "bukas",
    "kahapon",
    "diyan",
    "doon",
    "ito",
    "iyan",
    "iyon",
    "tayo",
    "namin",
    "natin",
    "ninyo",
    "akin",
    "amin",
    "inyo",
    "kanila",
    "ng",
    "mga",
    "nang",
    "yung",
    "ung",
    "yun",
    "lang",
    "din",
    "rin",
    "daw",
    "raw",
    "pala",
    "sana",
    "talaga",
    "kumusta",
    "kamusta",
    "halimbawa",
    "hakbang",
    "solusyon",
    "gumagana",
    "subukan",
    "pwede",
    "puwede",
    "kaya",
    "intindihin",
    "maintindihan",
    "maunawaan",
    "aralin",
    "pag-aaral",
    "ako",
    "ko",
    "mo",
    "dito",
    "tama",
}

_SHARED_PH = {"ang", "sa", "nga", "pero", "kung", "gusto", "para", "siya", "salamat", "wala", "ba", "na", "pa", "man"}

_ENGLISH_MARKERS = {
    "the",
    "is",
    "are",
    "was",
    "were",
    "be",
    "been",
    "what",
    "how",
    "why",
    "when",
    "where",
    "who",
    "which",
    "can",
    "could",
    "would",
    "should",
    "will",
    "please",
    "explain",
    "solve",
    "find",
    "calculate",
    "compute",
    "between",
    "about",
    "with",
    "from",
    "that",
    "this",
    "these",
    "those",
    "for",
    "and",
    "or",
    "not",
    "does",
    "do",
    "did",
    "have",
    "has",
    "had",
    "into",
    "your",
    "you",
    "my",
    "me",
    "we",
    "help",
    "understand",
    "step",
    "steps",
    "example",
    "answer",
    "solution",
    "because",
    "therefore",
    "equals",
    "equation",
    "function",
    "derivative",
    "integral",
    "velocity",
    "force",
    "gravity",
    "acceleration",
    "mass",
    "energy",
    "distance",
    "speed",
    "time",
    "photosynthesis",
    "cell",
    "atom",
    "molecule",
    "history",
    "essay",
    "grammar",
    "sentence",
    "mean",
    "meaning",
    "difference",
    "compare",
    "give",
    "show",
    "hint",
    "need",
    "want",
    "like",
    "using",
    "use",
    "work",
    "works",
    "first",
    "second",
    "third",
    "next",
    "wrong",
    "right",
    "check",
    "got",
    "think",
    "law",
    "formula",
    "ratio",
    "fraction",
    "percent",
    "area",
    "volume",
    "triangle",
}

_AMBIGUOUS_SHORT = {"ok", "okay", "yes", "no", "y", "n", "next", "continue", "more", "ha", "huh", "idk", "sige", "oo"}

_TOKEN_RE = re.compile(r"[a-zA-Z]+(?:[-'][a-zA-Z]+)*")


def normalize_language_code(value: str | None) -> str:
    if not value:
        return "auto"
    raw = value.strip()
    lowered = raw.lower()
    mapping = {
        "auto": "auto",
        "en": "en",
        "en-us": "en",
        "en-gb": "en",
        "english": "en",
        "tl": "tl-PH",
        "tl-ph": "tl-PH",
        "fil": "tl-PH",
        "filipino": "tl-PH",
        "tagalog": "tl-PH",
        "taglish": "taglish",
        "ceb": "ceb",
        "cebuano": "ceb",
        "bisaya": "ceb",
        "binisaya": "ceb",
        "ceb-en": "ceb-en",
        "bisaya-english": "ceb-en",
        "bislish": "ceb-en",
    }
    return mapping.get(lowered, "auto")


def detect_explicit_language_override(text: str) -> str | None:
    for pattern, lang in _OVERRIDE_PATTERNS:
        if pattern.search(text):
            return lang
    return None


def _strip_override_phrases(text: str) -> str:
    cleaned = text
    for pattern, _ in _OVERRIDE_PATTERNS:
        cleaned = pattern.sub(" ", cleaned)
    return cleaned


def detect_message_language(text: str) -> tuple[str, float]:
    """Detect language/register of a single user message.

    Returns (language_code, confidence) where language_code is one of:
    'en', 'tl-PH', 'taglish', 'ceb', 'ceb-en', or 'unknown' for short/ambiguous follow-ups.
    """
    cleaned = _strip_override_phrases(text)
    tokens = [t.lower() for t in _TOKEN_RE.findall(cleaned)]
    if not tokens:
        return ("unknown", 0.0)

    if len(tokens) <= 2 and all(t in _AMBIGUOUS_SHORT or len(t) <= 2 for t in tokens):
        # Short confirmations ("oo", "sige") carry a gentle signal only if distinctly Filipino.
        if any(t in ("oo", "opo") for t in tokens):
            return ("tl-PH", 0.6)
        return ("unknown", 0.0)

    ceb_score = 0.0
    tl_score = 0.0
    en_score = 0.0

    for tok in tokens:
        if tok in _CEBUANO_STRONG:
            ceb_score += 3.0
        if tok in _TAGALOG_STRONG:
            tl_score += 3.0
        if tok in _SHARED_PH:
            ceb_score += 0.5
            tl_score += 0.5
        if tok in _ENGLISH_MARKERS:
            en_score += 1.5

        # Hyphenated Taglish / Bislish loanword verbs (e.g., "mag-solve", "i-explain", "gi-compute")
        if "-" in tok and tok not in _CEBUANO_STRONG and tok not in _TAGALOG_STRONG:
            prefix, stem = tok.split("-", 1)
            if prefix in {"gi", "gipa", "nagpa", "pagpa"} and stem in _ENGLISH_MARKERS:
                ceb_score += 2.0
                en_score += 1.5
            elif (
                prefix in {"i", "mag", "nag", "pag", "ipa", "pinag", "naka", "maka", "ipag"}
                and stem in _ENGLISH_MARKERS
            ):
                tl_score += 2.0
                en_score += 1.5

        # Common Filipino/Cebuano morphological prefixes
        if tok.startswith(("gi", "gipa", "pag-", "nagpa")) and tok not in _ENGLISH_MARKERS:
            ceb_score += 1.5
        elif tok.startswith(("nag", "mag", "naka", "maka", "pinaka", "paki")) and tok not in _ENGLISH_MARKERS:
            tl_score += 1.0
            ceb_score += 0.8

    # Mixed code-switching: requires clear English words alongside PH markers.
    if ceb_score >= 3.0 and ceb_score > tl_score:
        if en_score >= 3.0 or (en_score >= 1.5 and len(tokens) >= 4):
            return ("ceb-en", 0.85)
        return ("ceb", 0.9)

    if tl_score >= 3.0:
        if en_score >= 3.0 or (en_score >= 1.5 and len(tokens) >= 4):
            return ("taglish", 0.85)
        return ("tl-PH", 0.9)

    if ceb_score >= 1.5 and en_score >= 1.5:
        return ("ceb-en", 0.7)
    if tl_score >= 1.5 and en_score >= 1.5:
        return ("taglish", 0.7)

    if en_score >= 1.5:
        return ("en", 0.9)

    # Fallback for English-only academic text with uncommon vocabulary (no PH markers).
    if ceb_score == 0.0 and tl_score == 0.0 and len(tokens) >= 3:
        return ("en", 0.6)

    return ("unknown", 0.0)


@dataclass(frozen=True)
class LanguageResolution:
    detected_user_language: str
    reply_language: str
    conversation_active_language: str
    override_applied: bool


def resolve_turn_language(
    content: str,
    conversation_active_language: str,
    conversation_language_locked: bool,
    user_preferred_ai_lang: str,
) -> LanguageResolution:
    """Determine detected user language, reply language, and updated conversation active_language."""
    detected, _ = detect_message_language(content)
    explicit_override = detect_explicit_language_override(content)
    pref_lang = normalize_language_code(user_preferred_ai_lang)
    conv_lang = normalize_language_code(conversation_active_language)

    if explicit_override is not None:
        user_lang = explicit_override if detected == "unknown" else detected
        return LanguageResolution(
            detected_user_language=user_lang,
            reply_language=explicit_override,
            conversation_active_language=explicit_override,
            override_applied=True,
        )

    if conversation_language_locked and conv_lang != "auto":
        user_lang = conv_lang if detected == "unknown" else detected
        return LanguageResolution(
            detected_user_language=user_lang,
            reply_language=conv_lang,
            conversation_active_language=conv_lang,
            override_applied=True,
        )

    if pref_lang != "auto":
        user_lang = pref_lang if detected == "unknown" else detected
        return LanguageResolution(
            detected_user_language=user_lang,
            reply_language=pref_lang,
            conversation_active_language=pref_lang,
            override_applied=True,
        )

    if detected != "unknown":
        return LanguageResolution(
            detected_user_language=detected,
            reply_language=detected,
            conversation_active_language=detected,
            override_applied=False,
        )

    fallback_lang = conv_lang if conv_lang != "auto" else "en"
    return LanguageResolution(
        detected_user_language=fallback_lang,
        reply_language=fallback_lang,
        conversation_active_language=fallback_lang,
        override_applied=False,
    )
