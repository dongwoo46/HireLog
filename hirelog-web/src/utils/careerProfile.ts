const BAD_REQUEST = 400;
const TOO_LARGE = 413;

/** 파일을 올리지 못한 이유 */
export const uploadFailureMessage = (
  status: number | undefined,
  serverMessage?: string,
): string => {
  if (status === BAD_REQUEST && serverMessage) return serverMessage;
  if (status === TOO_LARGE)
    return "파일이 커서 서버가 받지 못했어요. 서버의 크기 제한을 늘려야 해요.";
  return "파일을 올리지 못했어요. 잠시 뒤에 다시 올려 주세요.";
};

/** JSON 객체가 아니면 null. 자세한 검사는 서버가 함 */
export const parseProfileFile = (
  text: string,
): Record<string, unknown> | null => {
  try {
    const parsed: unknown = JSON.parse(text);
    return parsed !== null &&
      typeof parsed === "object" &&
      !Array.isArray(parsed)
      ? { ...parsed }
      : null;
  } catch (error) {
    console.warn("Career profile file is not JSON", error);
    return null;
  }
};
