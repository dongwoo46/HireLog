export const JOB_SEARCH_KEY = "job-search";

// member-job-events 제외: 화면을 보기만 해도 보내는 행동 기록
const LIST_WRITES =
  /^\/(member-job-summary|member-job-preference|member-career-profile|recommendation|job-summary|admin\/job-summary)(\/|$)/;

export const changesJobList = (method = "get", url = ""): boolean =>
  method.toLowerCase() !== "get" && LIST_WRITES.test(url);
