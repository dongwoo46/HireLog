# src/recommend/vector_job.py
#
# 스케줄러와 계산 프로세스가 함께 쓰는 이름. 기다리는 스케줄러가 numpy 를 읽지 않게 vector_runner 와 나눔

# Spring 의 RECOMMEND_VECTOR 와 같은 값
JOB_NAME = "recommend-vector"
# 계산 프로세스가 결과를 못 남기고 끝남. 스케줄러가 올리고 다음 회차가 성공하면 닫음
CRASHED = "VECTOR_CRASHED"
MEMORY_LOW = "MEMORY_LOW"
FAILED = "VECTOR_FAILED"
INTERRUPTED = "RUN_INTERRUPTED"
ALL_INCIDENTS = [CRASHED, MEMORY_LOW, FAILED, INTERRUPTED]
