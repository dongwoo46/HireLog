# src/recommend/categories.py
#
# 추천 카테고리 12개와 처음 비중. Spring 의 RecommendCategory.kt 와 같은 이름, 순서, 값

DEFAULT_WEIGHTS = {
    "GROWTH": 18,
    "DIRECTION": 18,
    "SCALE": 12,
    "DOMAIN": 12,
    "PAY": 12,
    "FAME": 4,
    "ROLE": 4,
    "TECH": 4,
    "STABILITY": 4,
    "COMPANY_GROWTH": 4,
    "CULTURE": 4,
    "WORK_STYLE": 4,
}
CATEGORIES = tuple(DEFAULT_WEIGHTS)

# 하는 일로 정해지는 카테고리. 나머지는 회사로 정해짐
WORK_CATEGORIES = ("GROWTH", "DIRECTION", "SCALE", "ROLE", "TECH")
COMPANY_CATEGORIES = tuple(name for name in CATEGORIES if name not in WORK_CATEGORIES)
