import { useEffect, useState } from "react";
import { useNavigate, useParams } from "react-router-dom";
import {
  TbChevronLeft,
  TbChevronDown,
  TbChevronUp,
  TbDeviceFloppy,
  TbReload,
  TbFlag3,
} from "react-icons/tb";
import { isAxiosError } from "axios";
import { toast } from "react-toastify";
import { jdSummaryService } from "../services/jdSummaryService";
import { reportService } from "../services/reportService";
import { useOpenedEvent } from "../hooks/useJobEvents";
import { useAuthStore } from "../store/authStore";
import {
  HIRING_STAGE_LABELS,
  HIRING_STAGE_RESULT_LABELS,
  type HiringStage,
  type HiringStageResult,
  type HiringStageView,
  type JobSummaryReviewView,
  type JobSummaryDetailView,
  type PagedResult,
  type ReviewSortType,
  type ReviewWriteReq,
} from "../types/jobSummary";
import { PostingHeader } from "../components/jobs/PostingHeader";
import { PostingDetail } from "../components/jobs/detail/PostingDetail";
import { DetailRatingPanel } from "../components/jobs/rating/DetailRatingPanel";
import { ReviewFormFields } from "../components/jobs/ReviewFormFields";
import { DynamicStarDisplay } from "../components/jobs/StarRating";
import { type StageRecords } from "../components/jobs/hiringStages";
import {
  LatestStageMemo,
  StageSelector,
} from "../components/jobs/StageSelector";

type TabType = "detail" | "review" | "prep";

const reviewDefaultForm: ReviewWriteReq = {
  hiringStage: "DOCUMENT",
  anonymous: true,
  difficultyRating: 5,
  satisfactionRating: 5,
  prosComment: "",
  consComment: "",
  tip: "",
};
const REVIEW_MIN_TEXT_LENGTH = 10;

const JobSummaryDetailPage = () => {
  const { id } = useParams<{ id: string }>();
  const navigate = useNavigate();
  const { isAuthenticated, user } = useAuthStore();
  const isAdmin = user?.role === "ADMIN";

  const [jd, setJd] = useState<JobSummaryDetailView | null>(null);
  // jd 를 바꾸면 준비 기록을 다시 읽어 쓰던 메모가 사라짐
  const [correctedPosition, setCorrectedPosition] = useState<{
    positionId: number;
    positionName: string;
  } | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadFailed, setLoadFailed] = useState(false);
  const [activeTab, setActiveTab] = useState<TabType>("detail");

  const [reviewPage, setReviewPage] =
    useState<PagedResult<JobSummaryReviewView> | null>(null);
  const [reviewLoading, setReviewLoading] = useState(false);
  const [reviewSubmitting, setReviewSubmitting] = useState(false);
  const [reviewSortBy, setReviewSortBy] = useState<ReviewSortType>("LATEST");
  const [reviewPageNumber, setReviewPageNumber] = useState(0);
  const [likedByMeMap, setLikedByMeMap] = useState<Record<number, boolean>>({});
  const [reviewLikePendingId, setReviewLikePendingId] = useState<number | null>(
    null,
  );
  const [showReviewComposer, setShowReviewComposer] = useState(false);
  const [alreadyReviewed, setAlreadyReviewed] = useState(false);
  const [reviewForm, setReviewForm] =
    useState<ReviewWriteReq>(reviewDefaultForm);
  const [editingReviewId, setEditingReviewId] = useState<number | null>(null);
  const [adminReviewForm, setAdminReviewForm] =
    useState<ReviewWriteReq>(reviewDefaultForm);
  const [adminReviewSubmitting, setAdminReviewSubmitting] = useState(false);
  const [adminReviewDeletingId, setAdminReviewDeletingId] = useState<
    number | null
  >(null);

  const [stages, setStages] = useState<StageRecords>({});
  const [activeStage, setActiveStage] = useState<HiringStage>("DOCUMENT");
  const [note, setNote] = useState("");
  const [stageResult, setStageResult] = useState<HiringStageResult | null>(
    null,
  );
  const [prepLoading, setPrepLoading] = useState(false);
  const [savingPrep, setSavingPrep] = useState(false);
  const [isEditingPrep, setIsEditingPrep] = useState(false);
  const [isPrepMemoCollapsed, setIsPrepMemoCollapsed] = useState(false);

  const [coverQuestion, setCoverQuestion] = useState("자기소개서 메모");
  const [coverContent, setCoverContent] = useState("");
  const [savingCover, setSavingCover] = useState(false);
  const [isEditingCover, setIsEditingCover] = useState(true);

  useOpenedEvent(Number(id));

  useEffect(() => {
    if (!id) return;
    setLoading(true);
    setLoadFailed(false);
    jdSummaryService
      .getDetail(Number(id))
      .then((detail) => {
        setJd(detail);
        setCorrectedPosition(null);
      })
      .catch((error) => {
        console.error(error);
        setLoadFailed(true);
        toast.error("상세 정보를 불러오지 못했습니다.");
      })
      .finally(() => setLoading(false));
  }, [id]);

  const loadReviews = async () => {
    if (!jd) return;
    setReviewLoading(true);
    try {
      const data = await jdSummaryService.getReviews(
        jd.id,
        reviewPageNumber,
        20,
        {
          includeDeleted: isAdmin,
          sortBy: reviewSortBy,
        },
      );
      setReviewPage(data);

      if (isAuthenticated && data?.items?.length) {
        const stats = await Promise.all(
          data.items.map(async (item) => {
            try {
              return await jdSummaryService.getReviewLikeStat(item.id);
            } catch (error) {
              console.error(error);
              return {
                reviewId: item.id,
                likeCount: item.likeCount,
                likedByMe: false,
              };
            }
          }),
        );
        const nextLikedByMeMap: Record<number, boolean> = {};
        stats.forEach((stat) => {
          nextLikedByMeMap[stat.reviewId] = stat.likedByMe;
        });
        setLikedByMeMap(nextLikedByMeMap);
      } else {
        setLikedByMeMap({});
      }

      if (user?.id) {
        const hasOwnVisibleReview = (data?.items || []).some(
          (item) => item.memberId === user.id,
        );
        if (hasOwnVisibleReview) {
          setAlreadyReviewed(true);
          setShowReviewComposer(false);
        }
      } else {
        setAlreadyReviewed(false);
      }
    } catch (error) {
      console.error(error);
      toast.error("리뷰를 불러오지 못했습니다.");
    } finally {
      setReviewLoading(false);
    }
  };

  useEffect(() => {
    if (!jd || activeTab !== "review") return;
    loadReviews();
  }, [jd, activeTab, reviewPageNumber, reviewSortBy, isAdmin, user?.id]);

  const loadPreparationData = async () => {
    if (!jd) return;
    setPrepLoading(true);
    try {
      const [stageItems, coverLetters] = await Promise.all([
        jdSummaryService.getStages(jd.id),
        jdSummaryService.getCoverLetters(jd.id),
      ]);

      const nextStages = stageItems.reduce(
        (acc, item) => {
          acc[item.stage] = item;
          return acc;
        },
        {} as Record<HiringStage, HiringStageView | undefined>,
      );

      setStages(nextStages);
      setNote(nextStages[activeStage]?.note || "");
      setStageResult(nextStages[activeStage]?.result ?? null);

      if (coverLetters.length > 0) {
        const first = [...coverLetters].sort(
          (a, b) => a.sortOrder - b.sortOrder,
        )[0];
        setCoverQuestion(first.question);
        setCoverContent(first.content);
        setIsEditingCover(false);
      } else {
        setIsEditingCover(true);
      }
    } catch (error) {
      console.error(error);
      toast.info("아직 저장된 준비 기록이 없습니다.");
    } finally {
      setPrepLoading(false);
    }
  };

  useEffect(() => {
    if (!jd || !isAuthenticated || activeTab !== "prep") return;
    loadPreparationData();
  }, [jd, isAuthenticated, activeTab]);

  useEffect(() => {
    setNote(stages[activeStage]?.note || "");
    setStageResult(stages[activeStage]?.result ?? null);
    setIsEditingPrep(!stages[activeStage]);
  }, [activeStage, stages]);

  const savePreparation = async () => {
    if (!jd) return;
    if (!note.trim()) {
      toast.warn("내용을 입력해 주세요.");
      return;
    }

    setSavingPrep(true);
    try {
      await jdSummaryService.saveStageNote(
        jd.id,
        activeStage,
        note.trim(),
        stageResult,
      );
      setJd((prev) => (prev ? { ...prev, memberSaveType: "APPLY" } : prev));
      toast.success(
        `${HIRING_STAGE_LABELS[activeStage]} 준비 기록을 저장했습니다.`,
      );
      await loadPreparationData();
      setIsEditingPrep(false);
    } catch (error) {
      console.error(error);
      toast.error("준비 기록 저장에 실패했습니다.");
    } finally {
      setSavingPrep(false);
    }
  };

  const saveCoverLetter = async () => {
    if (!jd) return;
    if (!coverQuestion.trim() || !coverContent.trim()) {
      toast.warn("제목과 내용을 모두 입력해 주세요.");
      return;
    }

    setSavingCover(true);
    try {
      await jdSummaryService.saveCoverLetter(jd.id, {
        question: coverQuestion.trim(),
        content: coverContent.trim(),
        sortOrder: 1,
      });
      toast.success("자소서 메모를 저장했습니다.");
      setIsEditingCover(false);
    } catch (error) {
      console.error(error);
      toast.error("자소서 메모 저장에 실패했습니다.");
    } finally {
      setSavingCover(false);
    }
  };

  const handleReviewSubmit = async () => {
    if (!jd) return;
    if (!reviewForm.prosComment.trim() || !reviewForm.consComment.trim()) {
      toast.warn("리뷰 내용을 입력해 주세요.");
      return;
    }
    if (
      reviewForm.prosComment.trim().length < REVIEW_MIN_TEXT_LENGTH ||
      reviewForm.consComment.trim().length < REVIEW_MIN_TEXT_LENGTH
    ) {
      toast.warn("장점/단점은 각각 10자 이상 입력해 주세요.");
      return;
    }

    setReviewSubmitting(true);
    try {
      await jdSummaryService.addReview(jd.id, {
        ...reviewForm,
        prosComment: reviewForm.prosComment.trim(),
        consComment: reviewForm.consComment.trim(),
        tip: reviewForm.tip?.trim() || undefined,
      });
      toast.success("리뷰가 등록되었습니다.");
      setAlreadyReviewed(true);
      setShowReviewComposer(false);
      setReviewForm(reviewDefaultForm);
      await loadReviews();
    } catch (error) {
      console.error(error);
      const message = isAxiosError(error) ? error.response?.data?.message : "";
      if (typeof message === "string" && message.includes("이미")) {
        setAlreadyReviewed(true);
        setShowReviewComposer(false);
        toast.info("이미 이 공고에 리뷰를 작성하셨습니다.");
      } else {
        toast.error("리뷰 등록에 실패했습니다.");
      }
    } finally {
      setReviewSubmitting(false);
    }
  };

  const startAdminEditReview = (review: JobSummaryReviewView) => {
    setEditingReviewId(review.id);
    setAdminReviewForm({
      hiringStage: review.hiringStage as HiringStage,
      anonymous: !!review.anonymous,
      difficultyRating: review.difficultyRating,
      satisfactionRating: review.satisfactionRating,
      prosComment: review.prosComment || "",
      consComment: review.consComment || "",
      tip: review.tip || "",
    });
  };

  const cancelAdminEditReview = () => {
    setEditingReviewId(null);
    setAdminReviewForm(reviewDefaultForm);
  };

  const submitAdminEditReview = async () => {
    if (!editingReviewId) return;
    if (
      !adminReviewForm.prosComment.trim() ||
      !adminReviewForm.consComment.trim()
    ) {
      toast.warn("리뷰 내용을 입력해 주세요.");
      return;
    }
    if (
      adminReviewForm.prosComment.trim().length < REVIEW_MIN_TEXT_LENGTH ||
      adminReviewForm.consComment.trim().length < REVIEW_MIN_TEXT_LENGTH
    ) {
      toast.warn("장점/단점은 각각 10자 이상 입력해 주세요.");
      return;
    }

    setAdminReviewSubmitting(true);
    try {
      await jdSummaryService.updateReview(editingReviewId, {
        ...adminReviewForm,
        prosComment: adminReviewForm.prosComment.trim(),
        consComment: adminReviewForm.consComment.trim(),
        tip: adminReviewForm.tip?.trim() || undefined,
      });
      toast.success("리뷰를 수정했습니다.");
      await loadReviews();
      cancelAdminEditReview();
    } catch (error) {
      console.error(error);
      toast.error("리뷰 수정에 실패했습니다.");
    } finally {
      setAdminReviewSubmitting(false);
    }
  };

  const handleToggleReviewLike = async (reviewId: number) => {
    if (!isAuthenticated) {
      toast.info("좋아요는 로그인 후 사용할 수 있습니다.");
      return;
    }
    if (reviewLikePendingId === reviewId) return;

    setReviewLikePendingId(reviewId);
    try {
      const likedByMe = !!likedByMeMap[reviewId];
      const stat = likedByMe
        ? await jdSummaryService.unlikeReview(reviewId)
        : await jdSummaryService.likeReview(reviewId);

      setLikedByMeMap((prev) => ({
        ...prev,
        [reviewId]: stat.likedByMe,
      }));
      setReviewPage((prev) => {
        if (!prev) return prev;
        return {
          ...prev,
          items: prev.items.map((item) =>
            item.id === reviewId
              ? { ...item, likeCount: stat.likeCount }
              : item,
          ),
        };
      });
    } catch (error) {
      console.error(error);
      toast.error("좋아요 처리에 실패했습니다.");
    } finally {
      setReviewLikePendingId(null);
    }
  };

  const handleReportReview = async (reviewId: number) => {
    if (!isAuthenticated) {
      toast.info("신고는 로그인 후 사용할 수 있습니다.");
      return;
    }

    const detail = window.prompt("신고 사유를 입력해 주세요. (선택)");
    if (detail === null) return;

    try {
      await reportService.createReport({
        targetType: "JOB_SUMMARY_REVIEW",
        targetId: reviewId,
        reason: "OTHER",
        detail: detail.trim() || undefined,
      });
      toast.success("리뷰를 신고했습니다.");
    } catch (error: unknown) {
      console.error(error);
      const message =
        (error as { response?: { data?: { message?: string } } })?.response
          ?.data?.message || "리뷰 신고에 실패했습니다.";
      toast.error(message);
    }
  };

  const deleteReviewAsAdmin = async (reviewId: number) => {
    const ok = window.confirm("리뷰를 삭제할까요?");
    if (!ok) return;

    setAdminReviewDeletingId(reviewId);
    try {
      await jdSummaryService.deleteReview(reviewId);
      toast.success("리뷰를 삭제했습니다.");
      await loadReviews();
      if (editingReviewId === reviewId) {
        cancelAdminEditReview();
      }
    } catch (error) {
      console.error(error);
      toast.error("리뷰 삭제에 실패했습니다.");
    } finally {
      setAdminReviewDeletingId(null);
    }
  };

  const restoreReviewAsAdmin = async (reviewId: number) => {
    setAdminReviewDeletingId(reviewId);
    try {
      await jdSummaryService.restoreReview(reviewId);
      toast.success("리뷰를 복구했습니다.");
      await loadReviews();
    } catch (error) {
      console.error(error);
      toast.error("리뷰 복구에 실패했습니다.");
    } finally {
      setAdminReviewDeletingId(null);
    }
  };

  if (loading) return <div className="min-h-screen bg-[#F8F9FA] pt-24" />;

  if (!jd || loadFailed) {
    return (
      <div className="min-h-screen bg-[#F8F9FA] px-6 pt-24">
        <div className="mx-auto max-w-3xl rounded-2xl border border-gray-200 bg-white p-8 text-center text-sm text-gray-600">
          공고 상세를 불러올 수 없습니다.
        </div>
      </div>
    );
  }

  return (
    <div className="min-h-screen bg-[#F8F9FA] pb-28 pt-24 lg:pb-20">
      <div className="mx-auto max-w-6xl px-4 sm:px-6">
        <button
          onClick={() => navigate(-1)}
          className="mb-6 flex items-center gap-2 text-gray-500 hover:text-gray-700"
        >
          <TbChevronLeft /> 목록으로
        </button>

        <PostingHeader
          jd={{ ...jd, ...correctedPosition }}
          canCorrectPosition={isAdmin}
          onPositionCorrected={({ id: positionId, name: positionName }) =>
            setCorrectedPosition({ positionId, positionName })
          }
        />

        <div className="grid items-start gap-6 lg:grid-cols-[minmax(0,1fr)_20rem]">
          <div className="min-w-0">
            <div className="mb-8 flex gap-6 border-b text-sm font-bold">
              <TabButton
                label="상세 정보"
                active={activeTab === "detail"}
                onClick={() => setActiveTab("detail")}
              />
              <TabButton
                label="리뷰"
                active={activeTab === "review"}
                onClick={() => setActiveTab("review")}
              />
              <TabButton
                label="준비 기록"
                active={activeTab === "prep"}
                onClick={() => setActiveTab("prep")}
                disabled={!isAuthenticated}
              />
            </div>

            {activeTab === "detail" && <PostingDetail jd={jd} />}

            {activeTab === "review" && (
              <ReviewSection
                reviewPage={reviewPage}
                loading={reviewLoading}
                form={reviewForm}
                submitting={reviewSubmitting}
                onChange={setReviewForm}
                onSubmit={handleReviewSubmit}
                showComposer={showReviewComposer}
                setShowComposer={setShowReviewComposer}
                alreadyReviewed={alreadyReviewed}
                isAuthenticated={isAuthenticated}
                isAdmin={isAdmin}
                sortBy={reviewSortBy}
                onSortChange={(value) => {
                  setReviewPageNumber(0);
                  setReviewSortBy(value);
                }}
                onPrevPage={() =>
                  setReviewPageNumber((prev) => Math.max(0, prev - 1))
                }
                onNextPage={() => {
                  if (reviewPage?.hasNext) {
                    setReviewPageNumber((prev) => prev + 1);
                  }
                }}
                likedByMeMap={likedByMeMap}
                reviewLikePendingId={reviewLikePendingId}
                onToggleReviewLike={handleToggleReviewLike}
                onReportReview={handleReportReview}
                editingReviewId={editingReviewId}
                adminReviewForm={adminReviewForm}
                adminReviewSubmitting={adminReviewSubmitting}
                adminReviewDeletingId={adminReviewDeletingId}
                onStartAdminEdit={startAdminEditReview}
                onCancelAdminEdit={cancelAdminEditReview}
                onAdminFormChange={setAdminReviewForm}
                onSubmitAdminEdit={submitAdminEditReview}
                onDeleteAsAdmin={deleteReviewAsAdmin}
                onRestoreAsAdmin={restoreReviewAsAdmin}
              />
            )}

            {activeTab === "prep" && isAuthenticated && (
              <div className="space-y-6">
                <div className="grid gap-6 lg:grid-cols-[220px_1fr]">
                  <StageSelector
                    stages={stages}
                    activeStage={activeStage}
                    onSelect={setActiveStage}
                  />

                  <div className="space-y-4 rounded-2xl border bg-white p-5">
                    <div className="flex items-center justify-between">
                      <h3 className="text-base font-bold text-gray-900">
                        {HIRING_STAGE_LABELS[activeStage]} 준비 메모
                      </h3>
                      <div className="flex items-center gap-2">
                        <button
                          onClick={loadPreparationData}
                          className="flex items-center gap-1 rounded-lg border border-gray-200 px-3 py-1.5 text-xs font-semibold text-gray-600 hover:bg-gray-50"
                        >
                          <TbReload size={14} /> 새로고침
                        </button>
                        <button
                          type="button"
                          onClick={() =>
                            setIsPrepMemoCollapsed((prev) => !prev)
                          }
                          className="flex items-center gap-1 rounded-lg border border-gray-200 px-3 py-1.5 text-xs font-semibold text-gray-600 hover:bg-gray-50"
                        >
                          {isPrepMemoCollapsed ? (
                            <>
                              펼치기 <TbChevronDown size={14} />
                            </>
                          ) : (
                            <>
                              접기 <TbChevronUp size={14} />
                            </>
                          )}
                        </button>
                      </div>
                    </div>

                    {isPrepMemoCollapsed ? (
                      <LatestStageMemo stages={stages} />
                    ) : prepLoading ? (
                      <div className="py-10 text-center text-sm text-gray-400">
                        불러오는 중...
                      </div>
                    ) : isEditingPrep ? (
                      <>
                        <div className="flex items-center gap-2">
                          <span className="text-xs font-semibold text-gray-500">
                            결과
                          </span>
                          {(
                            [
                              "PASSED",
                              "FAILED",
                              "PENDING",
                            ] as HiringStageResult[]
                          ).map((r) => (
                            <button
                              key={r}
                              type="button"
                              onClick={() =>
                                setStageResult(stageResult === r ? null : r)
                              }
                              className={`rounded-lg px-3 py-1 text-xs font-bold transition ${
                                stageResult === r
                                  ? "bg-[#3FB6B2] text-white"
                                  : "bg-gray-100 text-gray-500 hover:bg-gray-200"
                              }`}
                            >
                              {HIRING_STAGE_RESULT_LABELS[r]}
                            </button>
                          ))}
                        </div>
                        <textarea
                          className="min-h-[220px] w-full rounded-xl border border-gray-200 p-4 text-sm"
                          value={note}
                          onChange={(e) => setNote(e.target.value)}
                          placeholder="이 단계에서 받은 질문, 부족했던 점, 다음 액션을 기록해 주세요."
                        />
                        <button
                          onClick={savePreparation}
                          disabled={savingPrep}
                          className="flex items-center gap-2 rounded-xl bg-[#3FB6B2] px-5 py-2.5 text-sm font-semibold text-white disabled:opacity-60"
                        >
                          <TbDeviceFloppy size={16} />
                          {savingPrep ? "저장 중..." : "단계 메모 저장"}
                        </button>
                        {stages[activeStage] && (
                          <button
                            type="button"
                            onClick={() => setIsEditingPrep(false)}
                            className="rounded-xl border border-gray-200 px-5 py-2.5 text-sm font-semibold text-gray-600 hover:bg-gray-50"
                          >
                            취소
                          </button>
                        )}
                      </>
                    ) : (
                      <div className="space-y-4">
                        <div className="flex items-center gap-2">
                          <span className="text-xs font-semibold text-gray-500">
                            결과
                          </span>
                          {stageResult ? (
                            <span
                              className={`rounded-full px-2.5 py-1 text-xs font-bold ${
                                stageResult === "PENDING"
                                  ? "bg-gray-100 text-gray-600"
                                  : "bg-[#3FB6B2]/15 text-[#237b78]"
                              }`}
                            >
                              {HIRING_STAGE_RESULT_LABELS[stageResult]}
                            </span>
                          ) : (
                            <span className="rounded-full bg-gray-100 px-2.5 py-1 text-xs text-gray-500">
                              미설정
                            </span>
                          )}
                        </div>
                        <div className="rounded-xl border border-gray-200 bg-gray-50/60 p-4">
                          <p className="whitespace-pre-wrap text-sm leading-6 text-gray-700">
                            {stages[activeStage]?.note}
                          </p>
                        </div>
                        <button
                          type="button"
                          onClick={() => setIsEditingPrep(true)}
                          className="rounded-xl border border-[#3FB6B2] px-5 py-2.5 text-sm font-semibold text-[#2b8f8c] hover:bg-[#3FB6B2]/5"
                        >
                          수정하기
                        </button>
                      </div>
                    )}
                  </div>
                </div>

                <div className="space-y-3 rounded-2xl border bg-white p-5">
                  <div className="flex items-center justify-between gap-2">
                    <h3 className="text-base font-bold text-gray-900">
                      자소서 메모
                    </h3>
                    {!isEditingCover && (
                      <button
                        type="button"
                        onClick={() => setIsEditingCover(true)}
                        className="rounded-xl border border-[#3FB6B2] px-4 py-2 text-sm font-semibold text-[#2b8f8c] hover:bg-[#3FB6B2]/5"
                      >
                        수정하기
                      </button>
                    )}
                  </div>

                  {isEditingCover ? (
                    <>
                      <input
                        value={coverQuestion}
                        onChange={(e) => setCoverQuestion(e.target.value)}
                        className="w-full rounded-xl border border-gray-200 px-4 py-2 text-sm"
                        placeholder="메모 제목"
                      />
                      <textarea
                        value={coverContent}
                        onChange={(e) => setCoverContent(e.target.value)}
                        className="min-h-[260px] w-full resize-y rounded-xl border border-gray-200 p-4 text-sm"
                        placeholder="자소서 핵심 메시지, 사례, 숫자 근거 등을 정리해 주세요."
                      />
                      <div className="flex items-center gap-2">
                        <button
                          onClick={saveCoverLetter}
                          disabled={savingCover}
                          className="rounded-xl border border-[#3FB6B2] px-5 py-2.5 text-sm font-semibold text-[#3FB6B2] disabled:opacity-60"
                        >
                          {savingCover ? "저장 중..." : "자소서 메모 저장"}
                        </button>
                        {!!coverContent.trim() && (
                          <button
                            type="button"
                            onClick={() => {
                              setIsEditingCover(false);
                              void loadPreparationData();
                            }}
                            className="rounded-xl border border-gray-200 px-5 py-2.5 text-sm font-semibold text-gray-600 hover:bg-gray-50"
                          >
                            취소
                          </button>
                        )}
                      </div>
                    </>
                  ) : (
                    <div className="space-y-3">
                      <div className="rounded-xl border border-gray-200 bg-gray-50/60 p-4">
                        <p className="text-xs font-semibold text-gray-500">
                          메모 제목
                        </p>
                        <p className="mt-1 text-sm font-semibold text-gray-800">
                          {coverQuestion}
                        </p>
                      </div>
                      <div className="rounded-xl border border-gray-200 bg-gray-50/60 p-4">
                        <p className="whitespace-pre-wrap text-sm leading-6 text-gray-700">
                          {coverContent}
                        </p>
                      </div>
                    </div>
                  )}
                </div>
              </div>
            )}
          </div>
          <DetailRatingPanel key={jd.id} jd={jd} />
        </div>
      </div>
    </div>
  );
};

const ReviewComments = ({ review }: { review: JobSummaryReviewView }) => (
  <div className="space-y-3">
    <div className="rounded-xl border border-emerald-100 bg-emerald-50/50 p-3">
      <p className="mb-1 text-xs font-bold text-emerald-700">장점</p>
      <p className="whitespace-pre-line text-sm text-gray-700">
        {review.prosComment}
      </p>
    </div>
    <div className="rounded-xl border border-rose-100 bg-rose-50/50 p-3">
      <p className="mb-1 text-xs font-bold text-rose-700">단점</p>
      <p className="whitespace-pre-line text-sm text-gray-700">
        {review.consComment}
      </p>
    </div>
    {review.tip && (
      <div className="rounded-xl border border-sky-100 bg-sky-50/50 p-3">
        <p className="mb-1 text-xs font-bold text-sky-700">팁</p>
        <p className="whitespace-pre-line text-sm text-gray-700">
          {review.tip}
        </p>
      </div>
    )}
  </div>
);

/** 삭제된 리뷰 자리. onRestore 는 관리자에게만 줌 */
const DeletedReview = ({
  restoring,
  onRestore,
}: {
  restoring: boolean;
  onRestore?: () => void;
}) => (
  <div className="space-y-4">
    <div className="rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-700">
      삭제된 리뷰입니다.
    </div>
    {onRestore && (
      <button
        type="button"
        onClick={onRestore}
        disabled={restoring}
        className="rounded-lg border border-[#3FB6B2]/40 px-3 py-1.5 text-xs font-semibold text-[#2b8f8c] hover:bg-[#3FB6B2]/5 disabled:opacity-60"
      >
        {restoring ? "복구 중..." : "복구"}
      </button>
    )}
  </div>
);

const AdminReviewActions = ({
  deleting,
  onEdit,
  onDelete,
}: {
  deleting: boolean;
  onEdit: () => void;
  onDelete: () => void;
}) => (
  <div className="mt-4 flex items-center gap-2">
    <button
      type="button"
      onClick={onEdit}
      className="rounded-lg border border-gray-200 px-3 py-1.5 text-xs font-semibold text-gray-700 hover:bg-gray-50"
    >
      수정
    </button>
    <button
      type="button"
      onClick={onDelete}
      disabled={deleting}
      className="rounded-lg border border-red-200 px-3 py-1.5 text-xs font-semibold text-red-600 hover:bg-red-50 disabled:opacity-60"
    >
      {deleting ? "삭제 중..." : "삭제"}
    </button>
  </div>
);

const ReviewSection = ({
  reviewPage,
  loading,
  form,
  submitting,
  onChange,
  onSubmit,
  showComposer,
  setShowComposer,
  alreadyReviewed,
  isAuthenticated,
  isAdmin,
  sortBy,
  onSortChange,
  onPrevPage,
  onNextPage,
  likedByMeMap,
  reviewLikePendingId,
  onToggleReviewLike,
  onReportReview,
  editingReviewId,
  adminReviewForm,
  adminReviewSubmitting,
  adminReviewDeletingId,
  onStartAdminEdit,
  onCancelAdminEdit,
  onAdminFormChange,
  onSubmitAdminEdit,
  onDeleteAsAdmin,
  onRestoreAsAdmin,
}: {
  reviewPage: PagedResult<JobSummaryReviewView> | null;
  loading: boolean;
  form: ReviewWriteReq;
  submitting: boolean;
  onChange: (value: ReviewWriteReq) => void;
  onSubmit: () => void;
  showComposer: boolean;
  setShowComposer: (value: boolean) => void;
  alreadyReviewed: boolean;
  isAuthenticated: boolean;
  isAdmin: boolean;
  sortBy: ReviewSortType;
  onSortChange: (value: ReviewSortType) => void;
  onPrevPage: () => void;
  onNextPage: () => void;
  likedByMeMap: Record<number, boolean>;
  reviewLikePendingId: number | null;
  onToggleReviewLike: (reviewId: number) => void;
  onReportReview: (reviewId: number) => void;
  editingReviewId: number | null;
  adminReviewForm: ReviewWriteReq;
  adminReviewSubmitting: boolean;
  adminReviewDeletingId: number | null;
  onStartAdminEdit: (review: JobSummaryReviewView) => void;
  onCancelAdminEdit: () => void;
  onAdminFormChange: (value: ReviewWriteReq) => void;
  onSubmitAdminEdit: () => void;
  onDeleteAsAdmin: (reviewId: number) => void;
  onRestoreAsAdmin: (reviewId: number) => void;
}) => (
  <div className="space-y-5">
    {!isAuthenticated && (
      <div className="rounded-2xl border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-800">
        비로그인 상태에서는 리뷰를 조회만 할 수 있습니다.
      </div>
    )}

    <div className="flex items-center justify-between rounded-2xl border bg-white px-4 py-3">
      <select
        value={sortBy}
        onChange={(e) => onSortChange(e.target.value as ReviewSortType)}
        className="rounded-lg border border-gray-200 px-3 py-2 text-sm"
      >
        <option value="LATEST">최신순</option>
        <option value="LIKES">좋아요순</option>
        <option value="RATING">종합평점순</option>
        <option value="DIFFICULTY">난이도순</option>
        <option value="SATISFACTION">만족도순</option>
      </select>

      <div className="flex items-center gap-2">
        <button
          type="button"
          onClick={onPrevPage}
          disabled={!reviewPage || reviewPage.page <= 0}
          className="rounded-lg border border-gray-200 px-3 py-1.5 text-xs font-semibold text-gray-700 disabled:opacity-50"
        >
          이전
        </button>
        <span className="text-xs text-gray-500">
          {(reviewPage?.page ?? 0) + 1} /{" "}
          {Math.max(1, reviewPage?.totalPages ?? 1)}
        </span>
        <button
          type="button"
          onClick={onNextPage}
          disabled={!reviewPage?.hasNext}
          className="rounded-lg border border-gray-200 px-3 py-1.5 text-xs font-semibold text-gray-700 disabled:opacity-50"
        >
          다음
        </button>
      </div>
    </div>

    {isAuthenticated && !alreadyReviewed && !showComposer && (
      <div className="rounded-2xl border bg-white p-6">
        <div className="flex items-center justify-between">
          <div>
            <h3 className="text-base font-bold text-gray-900">리뷰 작성</h3>
            <p className="mt-1 text-xs text-gray-500">
              이 공고에 대한 실제 경험을 남겨주세요.
            </p>
          </div>
          <button
            type="button"
            onClick={() => setShowComposer(true)}
            className="rounded-xl bg-[#3FB6B2] px-4 py-2 text-sm font-semibold text-white"
          >
            리뷰 작성
          </button>
        </div>
      </div>
    )}

    {isAuthenticated && alreadyReviewed && (
      <div className="rounded-2xl border border-[#3FB6B2]/30 bg-[#3FB6B2]/5 px-4 py-3 text-sm text-[#2f8e8a]">
        이 공고에는 이미 리뷰를 작성하셨습니다. 리뷰 수정/삭제는 관리자
        권한에서만 가능합니다.
      </div>
    )}

    {isAuthenticated && showComposer && !alreadyReviewed && (
      <div className="rounded-2xl border bg-white p-6">
        <div className="mb-4 flex items-center justify-between">
          <h3 className="text-base font-bold text-gray-900">리뷰 작성</h3>
          <button
            type="button"
            onClick={() => setShowComposer(false)}
            className="rounded-lg border border-gray-200 px-3 py-1.5 text-xs font-semibold text-gray-600"
          >
            닫기
          </button>
        </div>

        <ReviewFormFields form={form} onChange={onChange} />

        <div className="mt-4 flex justify-end">
          <button
            onClick={onSubmit}
            disabled={submitting}
            className="rounded-xl bg-[#3FB6B2] px-5 py-2.5 text-sm font-semibold text-white disabled:opacity-60"
          >
            {submitting ? "등록 중..." : "리뷰 등록"}
          </button>
        </div>
      </div>
    )}

    {loading ? (
      <div className="py-10 text-center text-sm text-gray-400">
        리뷰를 불러오는 중...
      </div>
    ) : !reviewPage?.items?.length ? (
      <div className="rounded-2xl border bg-white p-8 text-center text-sm text-gray-400">
        등록된 리뷰가 없습니다.
      </div>
    ) : (
      <div className="space-y-4">
        {reviewPage.items.map((r: JobSummaryReviewView) => (
          <div
            key={r.id}
            className="rounded-2xl border border-[#3FB6B2]/20 bg-gradient-to-b from-[#f9fffe] to-white p-6 shadow-[0_10px_24px_rgba(16,24,40,0.06)]"
          >
            <div className="mb-4 flex items-center justify-between">
              <span className="inline-flex items-center rounded-full border border-[#3FB6B2]/20 bg-[#3FB6B2]/10 px-3 py-1 text-xs font-black text-[#1f6f6c] shadow-sm">
                {HIRING_STAGE_LABELS[r.hiringStage as HiringStage] ||
                  r.hiringStage}
              </span>
            </div>
            <div className="mb-5 flex flex-col md:flex-row md:items-center gap-4 rounded-2xl border border-gray-100 bg-gray-50/50 p-4">
              <DynamicStarDisplay label="난이도" value={r.difficultyRating} />
              <div className="hidden h-10 w-px bg-gray-200 md:block" />
              <DynamicStarDisplay label="만족도" value={r.satisfactionRating} />
            </div>

            {r.deleted ? (
              <DeletedReview
                restoring={adminReviewDeletingId === r.id}
                onRestore={isAdmin ? () => onRestoreAsAdmin(r.id) : undefined}
              />
            ) : isAdmin && editingReviewId === r.id ? (
              <div className="space-y-4">
                <ReviewFormFields
                  form={adminReviewForm}
                  onChange={onAdminFormChange}
                />

                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={onSubmitAdminEdit}
                    disabled={adminReviewSubmitting}
                    className="rounded-xl bg-[#3FB6B2] px-4 py-2 text-sm font-semibold text-white disabled:opacity-60"
                  >
                    {adminReviewSubmitting ? "수정 중..." : "수정 저장"}
                  </button>
                  <button
                    type="button"
                    onClick={onCancelAdminEdit}
                    className="rounded-xl border border-gray-200 px-4 py-2 text-sm font-semibold text-gray-600"
                  >
                    취소
                  </button>
                </div>
              </div>
            ) : (
              <>
                <ReviewComments review={r} />
                <div className="mt-4 flex items-center gap-2">
                  <button
                    type="button"
                    onClick={() => onToggleReviewLike(r.id)}
                    disabled={!isAuthenticated || reviewLikePendingId === r.id}
                    className={`rounded-lg border px-3 py-1.5 text-xs font-semibold ${
                      likedByMeMap[r.id]
                        ? "border-[#3FB6B2] bg-[#3FB6B2]/10 text-[#1f6f6c]"
                        : "border-gray-200 text-gray-700"
                    } disabled:cursor-not-allowed disabled:opacity-50`}
                  >
                    {likedByMeMap[r.id] ? "좋아요 취소" : "좋아요"} (
                    {r.likeCount})
                  </button>
                  <button
                    type="button"
                    onClick={() => onReportReview(r.id)}
                    disabled={!isAuthenticated}
                    className="inline-flex items-center gap-1 rounded-lg border border-rose-200 px-3 py-1.5 text-xs font-semibold text-rose-600 hover:bg-rose-50 disabled:cursor-not-allowed disabled:opacity-50"
                  >
                    <TbFlag3 size={14} />
                    신고
                  </button>
                </div>
                {isAdmin && !r.deleted && (
                  <AdminReviewActions
                    deleting={adminReviewDeletingId === r.id}
                    onEdit={() => onStartAdminEdit(r)}
                    onDelete={() => onDeleteAsAdmin(r.id)}
                  />
                )}
              </>
            )}
          </div>
        ))}
      </div>
    )}
  </div>
);

const TabButton = ({
  label,
  active,
  onClick,
  disabled,
}: {
  label: string;
  active: boolean;
  onClick: () => void;
  disabled?: boolean;
}) => (
  <button
    onClick={onClick}
    disabled={disabled}
    className={`pb-2 ${active ? "border-b-2 border-[#3FB6B2] text-[#3FB6B2]" : "text-gray-400"} ${disabled ? "cursor-not-allowed opacity-50" : ""}`}
  >
    {label}
  </button>
);

export default JobSummaryDetailPage;
