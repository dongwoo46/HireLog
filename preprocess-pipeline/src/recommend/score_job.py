# src/recommend/score_job.py
#
# 스케줄러와 점수 계산 프로세스가 함께 쓰는 이름. 기다리는 스케줄러가 numpy 를 읽지 않게 score_runner 와 나눔

# Spring 의 RECOMMEND_SCORE 와 같은 값
JOB_NAME = "recommend-score"
CRASHED = "SCORE_CRASHED"
MEMORY_LOW = "MEMORY_LOW"
FAILED = "SCORE_FAILED"
SALARY_FAILED = "SALARY_FAILED"
INTERRUPTED = "RUN_INTERRUPTED"
ALL_INCIDENTS = [CRASHED, MEMORY_LOW, FAILED, SALARY_FAILED, INTERRUPTED]
