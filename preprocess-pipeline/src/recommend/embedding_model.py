# src/recommend/embedding_model.py
#
# 추천에 쓰는 문장 모델. 맥북 도구와 서버가 같은 판을 써야 벡터를 비교할 수 있음

from typing import TYPE_CHECKING, Callable, List

if TYPE_CHECKING:
    import numpy as np

MODEL_NAME = "intfloat/multilingual-e5-small"
# Dockerfile 의 RECOMMEND_MODEL_REVISION 과 같은 값
MODEL_REVISION = "614241f622f53c4eeff9890bdc4f31cfecc418b3"
DIMENSION = 384
# 저장한 벡터와 커리어 파일에 적는 값. 판이 다르면 비교할 수 없어 이름에 붙임. 서버의 CareerProfile.MODEL 과 같음
MODEL_KEY = f"{MODEL_NAME}@{MODEL_REVISION[:8]}"

# 짧은 글끼리 견줄 때 모델이 요구하는 앞말
_PREFIX = "query: "
_BATCH_SIZE = 32

Encoder = Callable[[List[str]], "np.ndarray"]


def load_encoder() -> Encoder:
    """문장 목록을 길이 1인 벡터로 바꾸는 함수. 부를 때 모델을 메모리에 올림."""
    # 기다리는 스케줄러도 이 파일의 이름을 씀. torch 가 수백 MB 라 계산할 때만 읽음
    import numpy as np
    from sentence_transformers import SentenceTransformer

    model = SentenceTransformer(MODEL_NAME, revision=MODEL_REVISION)

    def encode(lines: List[str]) -> "np.ndarray":
        return np.asarray(
            model.encode(
                [_PREFIX + line for line in lines],
                normalize_embeddings=True,
                batch_size=_BATCH_SIZE,
                show_progress_bar=False,
            )
        )

    return encode
