# src/recommend/readiness.py
#
# 지금 지원할 만한지. 합격 확률이 아니며 순위에 섞지 않음
#
# 커리어 기록과 요건 줄의 유사도는 쓰지 않음. 가장 닮은 줄도 0.44 이고 가운데 값의 줄은 서로 관계가 없었음(26-12-27)

from typing import Any, Dict, List, Sequence

import numpy as np

from recommend.line_match import topic_logits
from recommend.profile_file import TOPIC_CODES
from recommend.score_input import Member, Posting

# 자격 요건이 그 주제를 뚜렷하게 말한다고 볼 로짓과, 준비가 필요하다고 볼 부족한 정도(가장 부족한 주제가 1)
# 이 값이면 개발 공고의 68%, 기획 공고의 61%가 지금 지원할 만함
_CLEAR_LOGIT = 1.0
_LARGE_GAP = 0.6
# 요구 연차가 이만큼 많은 것까지는 지원할 만하고, 모자란 것으로 알리지도 않음
_ALLOWED_SHORT_YEARS = 1
_MAX_TOPICS = 2

_TOPICS = list(TOPIC_CODES.values())


def read_readiness(postings: Sequence[Posting], member: Member) -> List[Dict[str, Any]]:
    """공고마다 {isReady, topics, shortYears}. 모자란 것이 없으면 뒤의 두 칸은 없음."""
    gaps = np.array([member.topic_gap.get(topic, 0.0) for topic in _TOPICS])
    return [_read_one(posting, member, gaps) for posting in postings]


def _read_one(posting: Posting, member: Member, gaps: np.ndarray) -> Dict[str, Any]:
    required = topic_logits(posting.requirement, member.classifier).max(0)
    lacking = np.flatnonzero((required > _CLEAR_LOGIT) & (gaps >= _LARGE_GAP))
    lacking = lacking[np.argsort(-gaps[lacking], kind="stable")]
    # 음수면 모자란 연차(Spring 의 JobJudgement.yearsGap)
    short_years = max(-(posting.judgement.get("yearsGap") or 0), 0)

    readiness: Dict[str, Any] = {
        "isReady": len(lacking) == 0 and short_years <= _ALLOWED_SHORT_YEARS
    }
    if len(lacking):
        readiness["topics"] = [_TOPICS[index] for index in lacking[:_MAX_TOPICS]]
    if short_years > _ALLOWED_SHORT_YEARS:
        readiness["shortYears"] = short_years
    return readiness
