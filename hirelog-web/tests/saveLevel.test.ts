import assert from "node:assert/strict";
import { after, beforeEach, test } from "node:test";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { createElement, type ReactElement } from "react";
import { renderToString } from "react-dom/server";
import { MemoryRouter } from "react-router-dom";
import { createServer } from "vite";
import type { JobSummaryView } from "../src/types/jobSummary.ts";

// src 는 확장자 없는 import 와 import.meta.env 를 써서 vite 로 읽음
const vite = await createServer({
  root: new URL("..", import.meta.url).pathname,
  logLevel: "error",
  appType: "custom",
  server: { middlewareMode: true, ws: false, watch: null },
});
after(() => vite.close());

const { apiClient } = await vite.ssrLoadModule("/src/utils/apiClient.ts");
const { jdSummaryService } = await vite.ssrLoadModule(
  "/src/services/jdSummaryService.ts",
);
const { useAuthStore } = await vite.ssrLoadModule("/src/store/authStore.ts");
const { useCompanyInterestStore } = await vite.ssrLoadModule(
  "/src/store/companyInterestStore.ts",
);
const { useBookmark } = await vite.ssrLoadModule("/src/hooks/useBookmark.ts");
const { JobSummaryCard } = await vite.ssrLoadModule(
  "/src/components/JobSummaryCard.tsx",
);
const { JobResults } = await vite.ssrLoadModule(
  "/src/components/jobs/JobResults.tsx",
);
const { default: JobSummaryListPage } = await vite.ssrLoadModule(
  "/src/pages/JobSummaryListPage.tsx",
);

let calls: string[] = [];
let reply: { status: number; data: unknown };

apiClient.defaults.adapter = async (config: {
  method: string;
  url: string;
  data?: string;
}) => {
  calls.push(`${config.method} ${config.url} ${config.data ?? ""}`.trim());
  if (reply.status >= 400) {
    throw Object.assign(new Error(`status ${reply.status}`), { config });
  }
  return { ...reply, statusText: "", headers: {}, config };
};

// 서버 렌더링은 저장소의 첫 상태만 읽음
const signIn = (isAuthenticated: boolean) => {
  Object.assign(useAuthStore.getInitialState(), { isAuthenticated });
};

const COMPANY_ID = 7;

const posting = (extra: Partial<JobSummaryView> = {}): JobSummaryView => ({
  id: 1,
  brandName: "예시회사",
  brandPositionName: "백엔드",
  careerType: "BOTH",
  summaryText: "",
  companyProfileId: COMPANY_ID,
  ...extra,
});

const render = (element: ReactElement) =>
  renderToString(
    createElement(
      QueryClientProvider,
      { client: new QueryClient() },
      createElement(MemoryRouter, { initialEntries: ["/jd"] }, element),
    ),
  );

type Bookmark = ReturnType<typeof useBookmark>;

interface ProbeProps {
  summary: JobSummaryView;
  onRender: (bookmark: Bookmark) => void;
}

const Probe = ({ summary, onRender }: ProbeProps) => {
  onRender(useBookmark(summary));
  return null;
};

const bookmarkOf = (summary: JobSummaryView): Bookmark => {
  const seen: Bookmark[] = [];
  const onRender = (bookmark: Bookmark) => seen.push(bookmark);
  render(createElement(Probe, { summary, onRender }));
  return seen[0];
};

const changedLevels = () => useCompanyInterestStore.getState().changed;

beforeEach(() => {
  calls = [];
  reply = { status: 200, data: {} };
  useCompanyInterestStore.setState({ changed: {} });
  signIn(true);
});

test("저장을 해제하면 회사에 남은 단계를 돌려준다", async () => {
  reply.data = { interestLevel: "TOP" };
  assert.equal(await jdSummaryService.unsave(1), "TOP");
  assert.deepEqual(calls, [
    'patch /member-job-summary/1/save-type {"saveType":"UNSAVED"}',
  ]);
});

test("남은 단계가 없거나 본문이 비면 null 을 돌려준다", async () => {
  for (const data of [{ interestLevel: null }, {}, ""]) {
    reply.data = data;
    assert.equal(await jdSummaryService.unsave(1), null);
  }
});

test("저장을 해제하면 같은 회사 카드에 남은 단계를 알린다", async () => {
  reply.data = { interestLevel: "WATCHING" };
  await bookmarkOf(
    posting({ isSaved: true, interestLevel: "WATCHING" }),
  ).release();
  assert.deepEqual(changedLevels(), { [COMPANY_ID]: "WATCHING" });
});

test("제외하면 단계를 보내고 같은 회사 카드에 알린다", async () => {
  await bookmarkOf(posting()).save("EXCLUDED");
  assert.deepEqual(calls, [
    'put /member-job-summary/1/save-level {"level":"EXCLUDED"}',
  ]);
  assert.deepEqual(changedLevels(), { [COMPANY_ID]: "EXCLUDED" });
});

test("제외한 회사는 저장 해제가 아니라 단계만 지운다", async () => {
  await bookmarkOf(posting({ interestLevel: "EXCLUDED" })).release();
  assert.deepEqual(calls, ["delete /member-job-summary/1/save-level"]);
  assert.deepEqual(changedLevels(), { [COMPANY_ID]: null });
});

test("회사를 모르는 공고는 단계 없이 저장한다", async () => {
  await bookmarkOf(posting({ companyProfileId: null })).save("TOP");
  assert.equal(calls.length, 1);
  assert.match(calls[0], /^post \/member-job-summary /);
  assert.deepEqual(changedLevels(), {});
});

test("요청이 실패하면 단계를 바꾸지 않는다", async (t) => {
  t.mock.method(console, "error", () => {});
  reply.status = 500;
  await bookmarkOf(posting()).save("TOP");
  assert.equal(calls.length, 1);
  assert.deepEqual(changedLevels(), {});
});

test("로그인하지 않으면 요청을 보내지 않는다", async () => {
  signIn(false);
  await bookmarkOf(posting()).save("TOP");
  assert.deepEqual(calls, []);
});

test("회원이 바뀌거나 로그아웃하면 앞 회원이 고른 단계를 지운다", () => {
  const { change } = useCompanyInterestStore.getState();
  useAuthStore.setState({ isAuthenticated: true, user: { id: 1 } });
  change(COMPANY_ID, "TOP");
  useAuthStore.setState({ user: { id: 1, username: "새 이름" } });
  assert.deepEqual(changedLevels(), { [COMPANY_ID]: "TOP" });

  useAuthStore.setState({ user: { id: 2 } });
  assert.deepEqual(changedLevels(), {});

  change(COMPANY_ID, "TOP");
  useAuthStore.setState({ isAuthenticated: false, user: null });
  assert.deepEqual(changedLevels(), {});
});

test("저장 목록의 공고에 마감과 공고 등록일을 옮긴다", async () => {
  const saved = { jobSummaryId: 3, saveType: "SAVED", createdAt: "2026-12-27" };
  reply.data = {
    items: [
      {
        ...saved,
        postedAt: "2026-01-02",
        closed: true,
        closedDate: "2026-02-01",
      },
      { ...saved, postedAt: null },
    ],
  };
  const { items } = await jdSummaryService.getMySaves();
  assert.equal(items[0].closed, true);
  assert.equal(items[0].closedDate, "2026-02-01");
  assert.equal(items[0].createdAt, "2026-01-02");
  assert.equal(items[1].createdAt, "2026-12-27");
});

test("카드에 회사, 공고, 연차와 상세 주소가 나온다", () => {
  const html = render(
    createElement(JobSummaryCard, {
      summary: posting({ careerYears: "3~7년" }),
      openedFrom: { screen: "LIST" },
    }),
  );
  for (const text of ["예시회사", "백엔드", "3~7년", 'href="/jd/1?from=LIST"'])
    assert.ok(html.includes(text), `${text} 없음`);
});

test("목록 화면은 필터와 이어서 평가하기를 보인다", () => {
  const html = render(createElement(JobSummaryListPage));
  for (const text of [
    'aria-label="필터"',
    'aria-label="공고 목록"',
    "/jd/rate",
  ])
    assert.ok(html.includes(text), `${text} 없음`);
});

test("추천 단계로 0건이면 계산한 적이 없는 것과 맞는 공고가 없는 것을 다르게 알린다", () => {
  const emptyList = (recommendLevels?: string[], rankedUntil?: string | null) =>
    render(
      createElement(JobResults, {
        req: { sortBy: "CREATED_AT_DESC", recommendLevels },
        jds: [],
        ranking: null,
        // undefined 는 상태를 읽지 못한 것
        recommend: {
          compute:
            rankedUntil === undefined
              ? undefined
              : { hasProfile: true, rankedUntil },
        },
      }),
    );
  const notComputed = "아직 추천을 계산하지 않았어요";
  const noMatch = "조건에 맞는 공고가 없어요";

  assert.ok(emptyList(["STRONG"], null).includes(notComputed));
  assert.ok(!emptyList(["STRONG"]).includes(notComputed));
  const ranked = emptyList(["STRONG"], "2026-12-28T00:41:10");
  assert.ok(ranked.includes(noMatch) && !ranked.includes(notComputed));
  assert.ok(emptyList(undefined, null).includes(noMatch));
});

test("목록의 필터는 스크롤을 따라오고, 긴 필터는 안에서 스크롤한다", () => {
  const html = render(createElement(JobSummaryListPage));
  const aside = html.match(/<aside aria-label="필터" class="([^"]*)"/)?.[1];
  for (const name of [
    "lg:sticky",
    "lg:top-24",
    "lg:max-h-[calc(100dvh-7rem)]",
    "lg:overflow-y-auto",
  ])
    assert.ok(aside?.split(" ").includes(name), `${name} 없음`);
});
