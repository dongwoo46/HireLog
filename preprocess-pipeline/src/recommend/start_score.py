# src/recommend/start_score.py
#
# 평점이 없어도 매기는 카테고리 시작 점수 12개(ml-recommendation.md 3절)
#
# 점수는 직군 안의 순위(0~1)이고 모르면 싣지 않음. 종합은 비중을 아는 Spring 이 더함

import math
from typing import Any, Dict, List, NamedTuple, Optional, Sequence

import numpy as np

from recommend.line_match import nearest_interest, posting_topics
from recommend.profile_file import TOPIC_CODES
from recommend.ranking import group_rank, mean_known, remove_length_effect
from recommend.salary_model import SalaryModel, SalaryRange
from recommend.score_input import Member, Posting

# 계산식을 바꾸면 올림. 저장된 점수와 견줄 수 없음
SCORER = "start-1"

# 같은 경험을 두 번 세지 않게 주제마다 카테고리 하나에만 씀. 성장과 규모가 0.81 로 함께 움직였음(26-12-27)
SCALE_TOPICS = ("SCALE_CONCURRENCY", "REALTIME", "PERFORMANCE")
ROLE_TOPICS = ("LEADERSHIP", "OWNERSHIP")
CULTURE_TOPICS = ("CODE_QUALITY", "LEARNING")
GROWTH_TOPICS = (
    "STABILITY",
    "CONSISTENCY",
    "OPERATION",
    "DATA_ML",
    "DEPLOYMENT",
    "TROUBLESHOOTING",
    "IMPROVEMENT",
    "COMMON_PLATFORM",
)

# 근거로 보일 만큼 뚜렷한 주제의 순위
_CLEAR_TOPIC = 0.7
_MAX_REASONS = 2
_MAX_MISSING_SKILLS = 3
# 아래 값은 모두 이 설계의 시작값. 별점이 쌓이면 묶음 3에서 배운 차이로 옮겨 감
_AWARD_BONUS = 0.15
_SENIOR_TITLE = 0.95
_VENTURE = 0.7
_INTEREST_SKILL_WEIGHT = 0.5
# 기술을 하나만 적은 공고가 비율만으로 맨 위에 오지 않게 분모에 더함
_SKILL_PRIOR = 2
# 적힌 공고만 아는 값이라 가운데(0.5)보다 위에서만 매김. 순위로 바꾸면 적은 공고가 안 적은 공고보다 내려감
_CULTURE_SCORES = (0.65, 0.8, 0.9, 1.0)
_REMOTE, _FLEXIBLE, _REMOTE_AND_FLEXIBLE = 0.9, 0.75, 1.0
# 로그 연봉에 더하는 값. 0.02 는 약 2%
_SALARY_PER_YEAR, _MAX_YEARS_ABOVE = 0.03, 5
_SALARY_EXTRA = 0.02

_TOPICS = list(TOPIC_CODES.values())


class CategoryScore(NamedTuple):
    # 공고마다 0~1, 모르면 NaN
    values: np.ndarray
    # 공고마다 화면에 보일 근거. 모르는 값은 싣지 않음
    evidence: List[Dict[str, Any]]


class PostingScore(NamedTuple):
    job_summary_id: int
    scores: Dict[str, float]
    evidence: Dict[str, Dict[str, Any]]
    # 예상 별점을 모르는 정도(별 개수). 배운 적이 없으면 None
    uncertainty: Optional[float] = None


def score_postings(
    postings: Sequence[Posting],
    member: Member,
    salary: Optional[SalaryModel],
    year: int,
) -> List[PostingScore]:
    """공고마다 카테고리 점수와 근거. 순위라서 공고 전체를 한 번에 계산."""
    if not postings:
        return []
    topics = _topic_ranks(postings, member)
    categories = {
        "GROWTH": _growth(topics, member, postings),
        "DIRECTION": _direction(postings, member),
        "SCALE": _scale(topics, postings),
        "DOMAIN": _domain(postings, member),
        "PAY": _pay(postings, salary),
        "FAME": _fame(postings),
        "ROLE": _role(topics, postings),
        "TECH": _tech(postings, member),
        "STABILITY": _stability(postings, year),
        "COMPANY_GROWTH": _company_growth(postings),
        "CULTURE": _culture(topics, postings),
        "WORK_STYLE": _work_style(postings),
    }
    return [
        _posting_score(posting, index, categories)
        for index, posting in enumerate(postings)
    ]


def _posting_score(
    posting: Posting, index: int, categories: Dict[str, CategoryScore]
) -> PostingScore:
    known = {
        name: category
        for name, category in categories.items()
        if math.isfinite(category.values[index])
    }
    return PostingScore(
        job_summary_id=posting.job_summary_id,
        scores={
            name: round(float(item.values[index]), 4) for name, item in known.items()
        },
        evidence={
            name: item.evidence[index]
            for name, item in known.items()
            if item.evidence[index]
        },
    )


def _rank(values: Sequence[Optional[float]], postings: Sequence[Posting]) -> np.ndarray:
    numbers = np.array([math.nan if item is None else item for item in values], float)
    return group_rank(numbers, [posting.group for posting in postings])


def _company(postings: Sequence[Posting], key: str) -> List[Any]:
    return [posting.company.get(key) for posting in postings]


def _company_rank(postings: Sequence[Posting], key: str) -> np.ndarray:
    return _rank(_company(postings, key), postings)


def _facts(**values: Any) -> Dict[str, Any]:
    return {key: value for key, value in values.items() if value not in (None, [], ())}


# --- 공고 글에서 재는 카테고리


def _topic_ranks(postings: Sequence[Posting], member: Member) -> Dict[str, np.ndarray]:
    lines = [posting.work for posting in postings]
    fair = remove_length_effect(
        posting_topics(lines, member.classifier),
        np.array([len(rows) for rows in lines]),
        np.array([posting.work_length for posting in postings]),
    )
    return {
        topic: _rank(fair[:, column], postings) for column, topic in enumerate(_TOPICS)
    }


def _clear_topics(
    topics: Dict[str, np.ndarray], names: Sequence[str], index: int
) -> List[str]:
    clear = [name for name in names if topics[name][index] >= _CLEAR_TOPIC]
    return sorted(clear, key=lambda name: -topics[name][index])[:_MAX_REASONS]


def _growth(
    topics: Dict[str, np.ndarray], member: Member, postings: Sequence[Posting]
) -> CategoryScore:
    weights = {name: member.growth_need.get(name, 0.0) for name in GROWTH_TOPICS}
    needed = [name for name in GROWTH_TOPICS if weights[name] > 0]
    total = sum((topics[name] * weights[name] for name in needed), np.zeros(1))
    values = np.broadcast_to(total, len(postings))
    # 많이 부족한 주제를 먼저 근거로 보임
    by_need = {name: topics[name] * weights[name] for name in needed}
    evidence = [
        _facts(
            topics=sorted(
                (name for name in needed if topics[name][index] >= _CLEAR_TOPIC),
                key=lambda name: -by_need[name][index],
            )[:_MAX_REASONS]
        )
        for index in range(len(postings))
    ]
    return CategoryScore(_rank(list(values), postings), evidence)


def _direction(postings: Sequence[Posting], member: Member) -> CategoryScore:
    values = nearest_interest(
        [posting.work for posting in postings], member.interest_work
    ) + nearest_interest(
        [posting.requirement for posting in postings], member.interest_requirement
    )
    return CategoryScore(_rank(list(values), postings), [{} for _ in postings])


def _scale(topics: Dict[str, np.ndarray], postings: Sequence[Posting]) -> CategoryScore:
    users = _rank([posting.facts.users for posting in postings], postings)
    values = mean_known([*(topics[name] for name in SCALE_TOPICS), users])
    evidence = [
        _facts(
            topics=_clear_topics(topics, SCALE_TOPICS, index),
            users=posting.facts.users,
        )
        for index, posting in enumerate(postings)
    ]
    return CategoryScore(_rank(list(values), postings), evidence)


def _role(topics: Dict[str, np.ndarray], postings: Sequence[Posting]) -> CategoryScore:
    senior = np.array(
        [_SENIOR_TITLE if posting.facts.is_senior else math.nan for posting in postings]
    )
    years = _rank([posting.min_years for posting in postings], postings)
    values = mean_known([*(topics[name] for name in ROLE_TOPICS), senior, years])
    evidence = [
        _facts(
            topics=_clear_topics(topics, ROLE_TOPICS, index),
            senior=posting.facts.is_senior or None,
            minYears=posting.min_years,
        )
        for index, posting in enumerate(postings)
    ]
    return CategoryScore(_rank(list(values), postings), evidence)


def _tech(postings: Sequence[Posting], member: Member) -> CategoryScore:
    values: List[Optional[float]] = []
    evidence = []
    for posting in postings:
        techs = posting.tech_stack
        mine = {name.lower() for name in posting.judgement.get("matchedSkills") or ()}
        missing = [name for name in techs if name.lower() not in mine]
        wanted = [name for name in missing if name.lower() in member.interest_skills]
        wanted.sort(key=lambda name: -member.interest_skills[name.lower()])
        demand = sum(member.interest_skills[name.lower()] for name in wanted)
        values.append(
            (len(mine) + _INTEREST_SKILL_WEIGHT * demand) / (len(techs) + _SKILL_PRIOR)
            if techs
            else None
        )
        evidence.append(
            _facts(
                matched=len(mine),
                total=len(techs),
                wantedSkills=wanted[:_MAX_MISSING_SKILLS],
            )
        )
    return CategoryScore(_rank(values, postings), evidence)


def _culture(
    topics: Dict[str, np.ndarray], postings: Sequence[Posting]
) -> CategoryScore:
    values, evidence = [], []
    for index, posting in enumerate(postings):
        written = posting.facts.culture
        # 글에 적힌 것이 하나는 있어야 주제도 셈. 주제만으로는 정확도가 낮음
        clear = _clear_topics(topics, CULTURE_TOPICS, index) if written else []
        count = min(len(written) + len(clear), len(_CULTURE_SCORES))
        values.append(_CULTURE_SCORES[count - 1] if written else math.nan)
        evidence.append(_facts(practices=list(written), topics=clear))
    return CategoryScore(np.array(values), evidence)


def _work_style(postings: Sequence[Posting]) -> CategoryScore:
    scores = {
        (True, True): _REMOTE_AND_FLEXIBLE,
        (True, False): _REMOTE,
        (False, True): _FLEXIBLE,
        (False, False): math.nan,
    }
    facts = [posting.facts for posting in postings]
    return CategoryScore(
        np.array([scores[item.is_remote, item.is_flexible] for item in facts]),
        [
            _facts(remote=item.is_remote or None, flexible=item.is_flexible or None)
            for item in facts
        ],
    )


# --- 회사 값으로 재는 카테고리


def _domain(postings: Sequence[Posting], member: Member) -> CategoryScore:
    domain_of = {
        posting.company["companyId"]: posting.company.get("domain")
        for posting in postings
        if posting.company
    }
    # 회사에서 도메인을 모르면 공고에 적힌 도메인. 카드의 비교와 같은 값
    domains = [
        posting.basis.get("domain") or posting.company.get("domain")
        for posting in postings
    ]
    liked = [domain_of.get(company) for company in member.interested_companies]
    known = [domain for domain in liked if domain]
    choices = [posting.judgement.get("wantedDomain") for posting in postings]
    has_basis = bool(known) or any(choice is not None for choice in choices)
    values: List[Optional[float]] = []
    for domain, wanted in zip(domains, choices, strict=True):
        if wanted is not None:
            # 직접 고른 도메인은 관심 회사의 비율(0~1)보다 앞이나 뒤
            values.append(2.0 if wanted else -1.0)
        elif domain and has_basis:
            values.append(known.count(domain) / max(len(known), 1))
        else:
            values.append(None)
    evidence = [
        _facts(domain=domain, wanted=wanted)
        for domain, wanted in zip(domains, choices, strict=True)
    ]
    return CategoryScore(_rank(values, postings), evidence)


def _pay(postings: Sequence[Posting], model: Optional[SalaryModel]) -> CategoryScore:
    values: List[Optional[float]] = []
    evidence = []
    for posting in postings:
        actual = posting.company.get("averageSalary")
        expected = _expected_salary(posting, model)
        salary = actual or (expected.expected if expected else None)
        facts = posting.facts
        extra = _SALARY_EXTRA * (facts.has_bonus + facts.has_stock)
        years = max(-(posting.judgement.get("yearsGap") or 0), 0)
        raised = _SALARY_PER_YEAR * min(years, _MAX_YEARS_ABOVE)
        values.append(math.log(salary) + extra + raised if salary else None)
        evidence.append(
            _facts(
                actual=actual,
                low=_round_salary(expected.low) if expected else None,
                high=_round_salary(expected.high) if expected else None,
                versusNow=_versus_now(
                    posting.basis.get("baseSalary"), actual, expected
                ),
                yearsAbove=years or None,
                bonus=facts.has_bonus or None,
                stock=facts.has_stock or None,
            )
        )
    return CategoryScore(_rank(values, postings), evidence)


def _versus_now(
    base: Optional[int], actual: Optional[int], expected: Optional[SalaryRange]
) -> Optional[str]:
    """회사 평균이 내 비교 연봉보다 높은지. 예상 범위 안이면 어느 쪽인지 알 수 없음."""
    if actual:
        low, high = actual, actual
    elif expected:
        low, high = expected.low, expected.high
    else:
        return None
    if base is None:
        return None
    if low > base:
        return "HIGHER"
    return "LOWER" if high < base else "SIMILAR"


def _round_salary(won: int) -> int:
    # 다시 학습할 때마다 몇 원씩 달라져 모든 공고가 새 행을 남기지 않게 함
    return round(won, -6)


def _expected_salary(
    posting: Posting, model: Optional[SalaryModel]
) -> Optional[SalaryRange]:
    company = posting.company
    # 규모를 하나도 모르면 모든 회사의 평균을 돌려줄 뿐이라 모름으로 둠
    sizes = ("employees", "sales", "estimatedSalary")
    if model is None or company.get("averageSalary"):
        return None
    if not any(company.get(key) for key in sizes):
        return None
    return model.predict(company)


def _fame(postings: Sequence[Posting]) -> CategoryScore:
    size = mean_known(
        [
            _company_rank(postings, key)
            for key in ("employees", "sales", "isListed", "isDisclosed")
        ]
    )
    award = np.array([posting.facts.has_award for posting in postings])
    evidence = [
        _facts(
            employees=posting.company.get("employees"),
            sales=posting.company.get("sales"),
            listed=posting.company.get("isListed"),
            award=posting.facts.has_award or None,
        )
        for posting in postings
    ]
    return CategoryScore(_rank(list(size + award * _AWARD_BONUS), postings), evidence)


def _stability(postings: Sequence[Posting], year: int) -> CategoryScore:
    profits = _company(postings, "operatingProfit")
    founded = _company(postings, "foundedYear")
    leavers = _company(postings, "leaverPercent")
    ages = [None if item is None else max(year - item, 0) for item in founded]
    values = mean_known(
        [
            _rank([None if item is None else item > 0 for item in profits], postings),
            _rank(ages, postings),
            _rank([None if item is None else -item for item in leavers], postings),
        ]
    )
    evidence = [
        _facts(
            profitable=None if profit is None else profit > 0,
            age=age,
            leaverPercent=leaver,
        )
        for profit, age, leaver in zip(profits, ages, leavers, strict=True)
    ]
    return CategoryScore(_rank(list(values), postings), evidence)


def _company_growth(postings: Sequence[Posting]) -> CategoryScore:
    keys = ("salesGrowthPercent", "employeeGrowthPercent")
    venture = np.array(
        [_VENTURE if item else math.nan for item in _company(postings, "isVenture")]
    )
    values = mean_known([*(_company_rank(postings, key) for key in keys), venture])
    evidence = [
        _facts(
            salesGrowthPercent=posting.company.get("salesGrowthPercent"),
            employeeGrowthPercent=posting.company.get("employeeGrowthPercent"),
            venture=posting.company.get("isVenture") or None,
        )
        for posting in postings
    ]
    return CategoryScore(_rank(list(values), postings), evidence)
