const BAD_REQUEST = 400;
const TOO_LARGE = 413;

const KIND = "hirelog-career-profile";
const KEYS = [
  "classifier",
  "createdOn",
  "kind",
  "model",
  "skills",
  "topics",
  "vectors",
  "version",
];

export type ProfileFile =
  | { profile: Record<string, unknown> }
  | { failure: string };

/** 파일을 올리지 못한 이유 */
export const uploadFailureMessage = (
  status: number | undefined,
  serverMessage?: string,
): string => {
  if ((status === BAD_REQUEST || status === TOO_LARGE) && serverMessage)
    return serverMessage;
  // 앞단 프록시가 막으면 서버 메시지가 없음
  if (status === TOO_LARGE)
    return "파일이 커서 서버가 받지 못했어요. 서버의 크기 제한을 늘려야 해요.";
  return "파일을 올리지 못했어요. 잠시 뒤에 다시 올려 주세요.";
};

const parseProfile = (text: string): Record<string, unknown> | null => {
  try {
    const parsed: unknown = JSON.parse(text);
    if (parsed === null || typeof parsed !== "object") return null;
    const profile: Record<string, unknown> = { ...parsed };
    const hasSameKeys =
      Object.keys(profile).sort().join() === KEYS.join() &&
      profile.kind === KIND;
    return hasSameKeys ? profile : null;
  } catch (error) {
    // 메시지에 파일 내용이 실려 종류만 남김
    console.warn(
      "Career profile file is not JSON",
      error instanceof Error ? error.name : "unknown",
    );
    return null;
  }
};

/**
 * 도구가 만든 파일만 돌려줌. 자세한 검사는 서버가 함
 *
 * 원문이 든 다른 파일을 잘못 골라도 맥북 밖으로 나가지 않게 보내기 전에 거름
 */
export const readProfileFile = async (
  file: Pick<File, "text">,
): Promise<ProfileFile> => {
  try {
    const profile = parseProfile(await file.text());
    return profile
      ? { profile }
      : {
          failure: "커리어 파일이 아니에요. 도구가 만든 파일을 골라 주세요.",
        };
  } catch (error) {
    // 고른 뒤 도구가 파일을 다시 쓰면 읽지 못함
    console.error("Failed to read career profile file", error);
    return { failure: "파일을 읽지 못했어요. 파일을 다시 골라 주세요." };
  }
};
