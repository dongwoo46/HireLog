# src/crawl/gov_sources.py
#
# 정부 출처 목록. 앞 출처의 값을 쓰는 출처가 있어 이 순서로 읽음

from crawl.company_repository import SOURCE_WANTED
from crawl.dart_client import DartClient
from crawl.dart_lookup import NO_DART_NUMBER, NO_REPORT, lookup_disclosure
from crawl.fsc_client import FscClient
from crawl.fsc_lookup import lookup_corporation
from crawl.gov_repository import SOURCE_DART, SOURCE_FSC, SOURCE_NPS, SOURCE_VENTURE
from crawl.gov_runner import GovSource
from crawl.nps_client import NpsClient
from crawl.nps_lookup import lookup_company
from crawl.venture_client import VentureClient
from crawl.venture_lookup import NOT_LISTED, lookup_certificate

# 디코딩된 인증키. 인코딩된 값을 넣으면 주소를 만들 때 한 번 더 인코딩돼 거절됨
_DATA_GO_KR_KEY = "DATA_GO_KR_KEY"

NPS = GovSource(
    code=SOURCE_NPS,
    label="국민연금",
    job_name="company-gov",
    key_name=_DATA_GO_KR_KEY,
    # 원티드 값이 없으면 같은 회사인지 대조할 수 없음
    basis=SOURCE_WANTED,
    open_client=NpsClient,
    lookup=lookup_company,
)
FSC = GovSource(
    code=SOURCE_FSC,
    label="금융위",
    job_name="company-fsc",
    key_name=_DATA_GO_KR_KEY,
    # 사업자번호 앞자리로 대조함
    basis=SOURCE_NPS,
    open_client=FscClient,
    lookup=lookup_corporation,
)
DART = GovSource(
    code=SOURCE_DART,
    label="전자공시(DART)",
    job_name="company-dart",
    key_name="OPENDART_KEY",
    # DART 번호와 법인번호를 줌
    basis=SOURCE_FSC,
    open_client=DartClient,
    lookup=lookup_disclosure,
    # 사업보고서를 내지 않는 회사가 대부분
    absent_reasons=frozenset({NO_REPORT, NO_DART_NUMBER}),
    read_reasons=frozenset({NO_REPORT}),
)
VENTURE = GovSource(
    code=SOURCE_VENTURE,
    label="벤처기업명단",
    job_name="company-venture",
    key_name=None,
    # 국민연금과 금융위에서 확인하지 못한 회사도 원티드 주소로 찾음
    basis=SOURCE_WANTED,
    open_client=lambda _key: VentureClient(),
    lookup=lookup_certificate,
    # 벤처 확인을 받지 않은 회사가 많음
    absent_reasons=frozenset({NOT_LISTED}),
    read_reasons=frozenset({NOT_LISTED}),
    is_single_file=True,
)
GOV_SOURCES = (NPS, FSC, DART, VENTURE)
