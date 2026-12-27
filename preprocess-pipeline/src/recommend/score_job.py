# src/recommend/score_job.py
#
# 스케줄러와 점수 계산 프로세스가 함께 쓰는 이름. 기다리는 스케줄러가 numpy 를 읽지 않게 score_runner 와 나눔

# Spring 의 RECOMMEND_SCORE 와 같은 값
JOB_NAME = "recommend-score"
CRASHED = "SCORE_CRASHED"
MEMORY_LOW = "MEMORY_LOW"
FAILED = "SCORE_FAILED"
SALARY_FAILED = "SALARY_FAILED"
# 배운 취향이 시작 점수보다 다음 별점을 못 맞혀 되돌림
TASTE_REVERTED = "TASTE_REVERTED"
INTERRUPTED = "RUN_INTERRUPTED"
ALL_INCIDENTS = [
    CRASHED,
    MEMORY_LOW,
    FAILED,
    SALARY_FAILED,
    TASTE_REVERTED,
    INTERRUPTED,
]
