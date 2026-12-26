# src/crawl/run_report.py
#
# 수집 한 회차의 결과를 모으고 장애인지 판정

from dataclasses import dataclass, field
from enum import Enum
from typing import Any, Dict, List, NamedTuple, Optional, Set

from crawl.company_runner import CompanyResult
from crawl.detail_runner import DetailResult
from crawl.recheck_runner import RecheckResult

# 이보다 적으면 우연히 전부 빌 수 있음
MIN_DETAILS_TO_JUDGE_FIELDS = 5
# 회사 한두 곳이 내려간 것과 주소 변경을 가르는 수
MIN_GONE_TO_SUSPECT_URL = 3
# 목록 화면을 열거나 읽다가 실패. 나머지 값은 ListEnd
LOAD_FAILED = "LOAD_FAILED"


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
    # 응답 코드와 막힌 원티드 주소
    block_reason: Optional[str] = None
    lists: Dict[str, Dict[str, int]] = field(default_factory=dict)
    empty_lists: List[str] = field(default_factory=list)
    # 아는 공고나 목록 끝까지 못 읽은 목록과 멈춘 이유
    incomplete_lists: Dict[str, str] = field(default_factory=dict)
    listed_urls: Set[str] = field(default_factory=set)
    details: DetailResult = field(default_factory=DetailResult)
    companies: CompanyResult = field(default_factory=CompanyResult)
    rechecks: RecheckResult = field(default_factory=RecheckResult)

    def add_list(
        self,
        source_list: str,
        candidates: int,
        skipped: int,
        unread_after: Optional[int] = None,
    ) -> None:
        """unread_after 는 빈 구간이 시작되는 후보 번호. 다음 회차가 이 번호까지 다시 읽는다."""
        self.lists[source_list] = {"candidates": candidates, "skipped": skipped}
        if unread_after is not None:
            self.lists[source_list]["unread_after"] = unread_after

    def add_incomplete_list(self, source_list: str, reason: str) -> None:
        self.incomplete_lists[source_list] = reason

    def add_empty_list(self, source_list: str) -> None:
        self.empty_lists.append(source_list)

    def metrics(self) -> Dict[str, Any]:
        return {
            "lists": self.lists,
            "empty_lists": self.empty_lists,
            "incomplete_lists": self.incomplete_lists,
            "details": self.details.metrics(),
            "companies": self.companies.metrics(),
            "rechecks": self.rechecks.metrics(),
            "error_type": self.error_type,
            "block_reason": self.block_reason,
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
    checks = [
        *_run_checks(report),
        *_list_checks(report),
        *_detail_checks(report),
        *_company_checks(report),
        *_recheck_checks(report),
    ]
    return Judgement(
        found=[check.incident for check in checks if check.broken],
        healthy=[
            check.incident.type for check in checks if check.judged and not check.broken
        ],
    )


def _run_checks(report: RunReport) -> List[_Check]:
    blocked = report.status == RunStatus.BLOCKED
    errored = report.error_type is not None
    # 본문만 읽는 회차는 읽을 공고가 없으면 원티드를 열지 않음
    reached_wanted = (
        report.lists_done
        or report.details.parsed > 0
        or report.companies.saved > 0
        or report.rechecks.checked > 0
    )
    return [
        _Check(
            judged=reached_wanted and not errored,
            broken=blocked,
            incident=Incident(
                "BLOCKED",
                f"원티드가 접근을 막아 이번 수집을 멈췄어요: {report.block_reason}",
                {"reason": report.block_reason},
            ),
        ),
        _Check(
            judged=report.lists_done and not blocked,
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
    # 못 연 목록이 있으면 «빈 목록·못 읽은 카드 없음» 을 말할 수 없음
    all_loaded = (
        report.lists_done and LOAD_FAILED not in report.incomplete_lists.values()
    )
    return [
        _Check(
            judged=all_loaded,
            broken=bool(report.empty_lists),
            incident=Incident(
                "LIST_EMPTY",
                f"공고가 0건인 목록이 있어요: {', '.join(report.empty_lists)}",
                {"lists": report.empty_lists},
            ),
        ),
        _Check(
            judged=report.lists_done,
            broken=bool(report.incomplete_lists),
            incident=Incident(
                "LIST_INCOMPLETE",
                "끝까지 읽지 못한 목록이 있어요. 다음 수집에서 다시 읽어요: "
                + ", ".join(report.incomplete_lists),
                {"lists": report.incomplete_lists},
            ),
        ),
        _Check(
            judged=all_loaded,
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
            judged=report.lists_done and parsed > 0,
            broken=details.gone_suspicious,
            incident=Incident(
                "DETAIL_GONE",
                f"방금 목록에 있던 공고 {details.gone_listed}건의 상세 페이지가 없다고 나와요."
                " 원티드 주소가 바뀌었을 수 있어요.",
                {
                    "gone": details.gone,
                    "gone_listed": details.gone_listed,
                    "parsed": parsed,
                },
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


def _company_checks(report: RunReport) -> List[_Check]:
    companies = report.companies
    enough = companies.saved >= MIN_DETAILS_TO_JUDGE_FIELDS
    # 일부 회사에만 없는 항목은 구조 변경이 아님
    vanished = [
        key for key, count in companies.missing_keys.items() if count >= companies.saved
    ]
    return [
        _Check(
            judged=companies.saved > 0,
            broken=companies.failed > 0 or companies.error_type is not None,
            incident=Incident(
                "COMPANY_FAILED",
                f"회사 정보 수집이 오류로 멈췄어요: {companies.error_type}"
                if companies.error_type
                else f"회사 정보를 읽거나 저장하지 못한 회사가 {companies.failed}곳 있어요.",
                {"failures": companies.failures, "error_type": companies.error_type},
            ),
        ),
        _Check(
            judged=companies.saved > 0,
            broken=companies.saved == 0 and companies.gone >= MIN_GONE_TO_SUSPECT_URL,
            incident=Incident(
                "COMPANY_GONE",
                f"회사 페이지 {companies.gone}곳이 모두 없다고 나와요."
                " 원티드 주소가 바뀌었을 수 있어요.",
                {"gone": companies.gone},
            ),
        ),
        _Check(
            judged=enough,
            broken=enough and bool(vanished),
            incident=Incident(
                "COMPANY_SCHEMA_CHANGED",
                "원티드 회사 데이터에서 사라진 항목이 있어요: " + ", ".join(vanished),
                {"removed": vanished, "saved": companies.saved},
            ),
        ),
    ]


def _recheck_checks(report: RunReport) -> List[_Check]:
    rechecks = report.rechecks
    errored = rechecks.error_type is not None
    tried = rechecks.checked > 0 or rechecks.failed > 0
    url_suspected = rechecks.gone_unjudged >= MIN_GONE_TO_SUSPECT_URL
    not_read = rechecks.failed + rechecks.gone_unjudged
    unknown = sorted(rechecks.unknown_statuses)
    return [
        _Check(
            judged=tried or errored,
            broken=errored or rechecks.failed > 0 or url_suspected,
            incident=Incident(
                "RECHECK_FAILED",
                f"저장한 공고를 다시 읽지 못했어요: {rechecks.error_type or f'{not_read}건'}",
                {
                    "failures": rechecks.failures,
                    "gone": rechecks.gone_unjudged,
                    "error_type": rechecks.error_type,
                },
            ),
        ),
        _Check(
            # 다른 공고가 정상이어도 풀린 것이 아님. 관리자가 확인하고 닫음
            judged=False,
            broken=bool(unknown),
            incident=Incident(
                "POSTING_STATUS_UNKNOWN",
                "원티드 공고에 모르는 모집 상태가 있어요: " + ", ".join(unknown),
                {"statuses": unknown},
            ),
        ),
    ]
