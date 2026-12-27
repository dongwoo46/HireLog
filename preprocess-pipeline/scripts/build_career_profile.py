"""
맥북에서만 실행. 관심 공고와 커리어 기록을 프로필 화면에 올릴 파일로 바꿈

    uv run --no-project --python 3.12 --with sentence-transformers==3.4.1 --with 'transformers<5' \\
        --with scikit-learn --with numpy==1.26.4 --with pyyaml \\
        python scripts/build_career_profile.py ~/career-log ~/Downloads/career-profile.json

문장, 회사명, 제목은 파일에 넣지 않고 화면에도 출력하지 않음. 기술은 사전에 있는 이름과 횟수만 넣음
"""

import json
import sys
from datetime import date
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "src"))

from recommend.career_source import (
    KIND_REQUIREMENT,
    KIND_WORK,
    read_career_lines,
    read_interest_lines,
    read_interest_skills,
    read_topic_needs,
)
from recommend.embedding_model import load_encoder
from recommend.profile_file import LineVectors, build_profile
from recommend.topic_training import score_topics, train_topics


def main(base: Path, output: Path) -> None:
    lines = read_interest_lines(base)
    career = read_career_lines(base)
    print(
        f"관심 공고 {len({line.posting for line in lines})}건, 줄 {len(lines)}개, 커리어 {len(career)}건"
    )

    encode = load_encoder()
    vectors = encode([line.text for line in lines])
    kinds = [line.kind for line in lines]
    print("주제별 정확도(처음 보는 회사의 줄, 괄호는 찍었을 때)")
    for topic, score in score_topics(vectors, lines).items():
        print(f"  {topic:18s} {score.precision:.2f} ({score.base_rate:.2f})")

    profile = build_profile(
        created_on=date.today().isoformat(),
        vectors=LineVectors(
            interest_work=vectors[[kind == KIND_WORK for kind in kinds]],
            interest_requirement=vectors[[kind == KIND_REQUIREMENT for kind in kinds]],
            career=encode(career),
        ),
        needs=read_topic_needs(base),
        classifier=train_topics(vectors, lines),
        skills=read_interest_skills(base),
    )
    output.write_text(json.dumps(profile), encoding="utf-8")
    print(f"저장: {output} ({output.stat().st_size / 1024 / 1024:.1f}MB)")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit("사용법: build_career_profile.py <커리어 기록 폴더> <결과 파일>")
    main(Path(sys.argv[1]).expanduser(), Path(sys.argv[2]).expanduser())
