# src/crawl/gov_sources.py
#
# 정부 출처 목록. 앞 출처의 값을 쓰는 출처가 있어 이 순서로 읽음

from crawl.fsc_client import FscClient
from crawl.fsc_lookup import lookup_corporation
from crawl.gov_repository import SOURCE_FSC, SOURCE_NPS
from crawl.gov_runner import GovSource
from crawl.nps_client import NpsClient
from crawl.nps_lookup import lookup_company
from crawl.company_repository import SOURCE_WANTED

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
GOV_SOURCES = (NPS, FSC)
