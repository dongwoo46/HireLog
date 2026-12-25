# src/crawl/run_report.py
#
# 수집 한 회차의 결과를 모으고 장애인지 판정

from dataclasses import dataclass, field
from enum import Enum
from typing import Any, Dict, List, NamedTuple, Optional

from crawl.detail_runner import DetailResult

# 이보다 적으면 우연히 전부 빌 수 있음
MIN_DETAILS_TO_JUDGE_FIELDS = 5


class RunStatus(str, Enum):
    SUCCEEDED = "SUCCEEDED"
    FAILED = "FAILED"
    BLOCKED = "BLOCKED"


@dataclass
class RunReport:
    status: RunStatus = RunStatus.FAILED
    interrupted: bool = False
    # 모든 목록을 끝까지 시도했는지. 중간에 멈춘 회차로 «목록 정상» 을 판정하지 않기 위함
    lists_done: bool = False
    # DSN 비밀번호가 메시지에 실릴 수 있어 예외 종류만 저장
    error_type: Optional[str] = None
    lists: Dict[str, Dict[str, int]] = field(default_factory=dict)
    empty_lists: List[str] = field(default_factory=list)
    details: DetailResult = field(default_factory=DetailResult)

    def add_list(self, source_list: str, candidates: int, skipped: int) -> None:
        self.lists[source_list] = {"candidates": candidates, "skipped": skipped}

    def add_empty_list(self, source_list: str) -> None:
        self.empty_lists.append(source_list)

    def metrics(self) -> Dict[str, Any]:
        return {
            "lists": self.lists,
            "empty_lists": self.empty_lists,
            "details": self.details.metrics(),
            "error_type": self.error_type,
        }


class Incident(NamedTuple):
    type: str
    message: str
    detail: Dict[str, Any]


class Judgement(NamedTuple):
    found: List[Incident]
    healthy: List[str]


class _Check(NamedTuple):
    # judged 가 False 면 판단할 자료가 없는 것. 열린 장애를 그대로 둠
    judged: bool
    broken: bool
    incident: Incident


def judge(report: RunReport) -> Judgement:
    checks = [*_run_checks(report), *_list_checks(report), *_detail_checks(report)]
    return Judgement(
        found=[check.incident for check in checks if check.broken],
        healthy=[
            check.incident.type
            for check in checks
            if check.judged and not check.broken
        ],
    )


def _run_checks(report: RunReport) -> List[_Check]:
    blocked = report.status == RunStatus.BLOCKED
    errored = report.error_type is not None
    return [
        _Check(
            judged=not errored,
            broken=blocked,
            incident=Incident(
                "BLOCKED", "원티드가 접근을 막아 이번 수집을 멈췄어요.", {}
            ),
        ),
        _Check(
            judged=not blocked,
            broken=errored,
            incident=Incident(
                "RUN_ERROR",
                f"수집이 오류로 중단됐어요: {report.error_type}",
                {"error_type": report.error_type},
            ),
        ),
        _Check(
            judged=True,
            broken=report.interrupted,
            incident=Incident(
                "RUN_INTERRUPTED", "이전 수집이 끝나지 않고 멈춰 있었어요.", {}
            ),
        ),
    ]


def _list_checks(report: RunReport) -> List[_Check]:
    unreadable = {
        name: counts["skipped"]
        for name, counts in report.lists.items()
        if counts["skipped"]
    }
    return [
        _Check(
            judged=report.lists_done,
            broken=bool(report.empty_lists),
            incident=Incident(
                "LIST_EMPTY",
                f"공고가 0건인 목록이 있어요: {', '.join(report.empty_lists)}",
                {"lists": report.empty_lists},
            ),
        ),
        _Check(
            judged=report.lists_done,
            broken=bool(unreadable),
            incident=Incident(
                "CARD_UNREADABLE",
                f"목록에서 읽지 못한 공고가 {sum(unreadable.values())}건 있어요.",
                {"skipped": unreadable},
            ),
        ),
    ]


def _detail_checks(report: RunReport) -> List[_Check]:
    details = report.details
    parsed = details.parsed
    empty_fields = [
        name
        for name, count in (
            ("경력", details.without_career),
            ("지역", details.without_location),
        )
        if count >= parsed
    ]
    enough = parsed >= MIN_DETAILS_TO_JUDGE_FIELDS
    return [
        _Check(
            judged=parsed > 0,
            broken=details.failed > 0,
            incident=Incident(
                "DETAIL_FAILED",
                f"상세를 읽거나 저장하지 못한 공고가 {details.failed}건 있어요.",
                {"failures": details.failures},
            ),
        ),
        _Check(
            judged=parsed > 0,
            broken=bool(details.added_keys or details.removed_keys),
            incident=Incident(
                "SCHEMA_CHANGED",
                "원티드 공고 데이터의 항목이 바뀌었어요.",
                {
                    "added": sorted(details.added_keys),
                    "removed": sorted(details.removed_keys),
                },
            ),
        ),
        _Check(
            judged=enough,
            broken=enough and bool(empty_fields),
            incident=Incident(
                "DETAIL_FIELD_EMPTY",
                f"이번에 읽은 공고 {parsed}건 모두 비어 있는 항목이 있어요: {', '.join(empty_fields)}",
                {"fields": empty_fields, "parsed": parsed},
            ),
        ),
    ]
