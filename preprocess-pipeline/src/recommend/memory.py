# src/recommend/memory.py

import resource
import sys
from pathlib import Path
from typing import Optional

_MEMINFO = Path("/proc/meminfo")
_KB_PER_MB = 1024


def available_memory_mb() -> Optional[int]:
    """기계 전체에서 더 쓸 수 있는 메모리. 컨테이너 안에서도 서버의 값. 리눅스가 아니면 None."""
    if not _MEMINFO.exists():
        return None
    for line in _MEMINFO.read_text(encoding="ascii").splitlines():
        if line.startswith("MemAvailable:"):
            return int(line.split()[1]) // _KB_PER_MB
    return None


def peak_memory_mb() -> int:
    """이 프로세스가 가장 많이 쓴 메모리."""
    peak = resource.getrusage(resource.RUSAGE_SELF).ru_maxrss
    # 맥은 바이트, 리눅스는 KB
    return peak // (_KB_PER_MB**2 if sys.platform == "darwin" else _KB_PER_MB)
