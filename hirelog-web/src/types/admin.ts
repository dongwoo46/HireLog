export type VerificationStatus = 'VERIFIED' | 'UNVERIFIED' | 'REJECTED';
export type BrandSource = 'USER' | 'ADMIN' | 'OFFICIAL' | 'EXTERNAL_DATA' | 'INFERRED';
export type CompanySource = 'FAIR_TRADE_COMMISSION' | 'NATIONAL_TAX_SERVICE' | 'ADMIN' | 'LLM';
export type MemberRole = 'ADMIN' | 'USER';
export type MemberStatus = 'ACTIVE' | 'SUSPENDED' | 'DELETED';

export interface BrandListView {
    id: number;
    name: string;
    verificationStatus: VerificationStatus;
    source: BrandSource;
    isActive: boolean;
}

export interface CompanyView {
    id: number;
    name: string;
    source: CompanySource;
    isActive: boolean;
}

export interface MemberSummaryView {
    id: number;
    email: string;
    username: string;
    role: MemberRole;
    status: MemberStatus;
}

export type AdminCrawlRunState =
    | 'IDLE'
    | 'RUNNING'
    | 'SUCCEEDED'
    | 'BLOCKED'
    | 'CONFIG_ERROR'
    | 'FAILED';

export type AdminCrawlStartOutcome = 'STARTED' | 'ALREADY_RUNNING' | 'COOLDOWN';

export interface AdminCrawlStartResult {
    outcome: AdminCrawlStartOutcome;
    state: AdminCrawlRunState;
    retryAfterSeconds: number;
}

export interface AdminCrawlStatus {
    state: AdminCrawlRunState;
    exitCode: number | null;
    /** epoch 밀리초. 한 번도 실행하지 않았으면 null */
    startedAtMillis: number | null;
    finishedAtMillis: number | null;
    retryAfterSeconds: number;
}

export type IncidentStatus = 'OPEN' | 'RESOLVED';

export interface AdminIncident {
    id: number;
    source: string;
    type: string;
    message: string;
    detail: Record<string, unknown>;
    status: IncidentStatus;
    occurrenceCount: number;
    firstOccurredAt: string;
    lastOccurredAt: string;
    notifiedAt: string | null;
    resolvedAt: string | null;
    resolution: 'AUTO' | 'MANUAL' | null;
}

export type CrawlCandidateResult = 'SAVED' | 'FAILED' | 'EXCLUDED' | 'DUPLICATE' | 'WAITING';

export interface AdminCrawlCandidate {
    id: number;
    url: string;
    brandName: string;
    positionName: string;
    result: CrawlCandidateResult;
    attemptCount: number;
    lastError: string | null;
    filterReason: string | null;
    updatedAt: string;
}

export interface AdminCrawlRun {
    status: 'RUNNING' | 'SUCCEEDED' | 'FAILED' | 'BLOCKED';
    startedAt: string;
    finishedAt: string | null;
    metrics: { details?: { saved?: number; excluded?: number; failed?: number } };
}

export interface AdminIncidentOverview {
    openCount: number;
    /** 수집 기록이 한 번도 없으면 null */
    lastRun: {
        status: 'RUNNING' | 'SUCCEEDED' | 'FAILED' | 'BLOCKED';
        startedAt: string;
        finishedAt: string | null;
    } | null;
    lastSucceededAt: string | null;
}

export interface AdminPagedResult<T> {
    items: T[];
    totalElements: number;
    totalPages: number;
    size: number;
    number: number;
}

export interface AdminReviewView {
    id: number;
    jobSummaryId: number;
    brandName?: string | null;
    brandPositionName?: string | null;
    anonymous: boolean;
    memberId?: number;
    memberName?: string;
    hiringStage: string;
    difficultyRating: number;
    satisfactionRating: number;
    prosComment: string;
    consComment: string;
    tip?: string;
    likeCount: number;
    createdAt: string;
    deleted: boolean;
}

export interface AdminJobSummaryDirectCreateReq {
    brandName: string;
    positionName: string;
    jdText: string;
    sourceUrl?: string;
}

export interface AdminJobSummaryDirectUrlCreateReq {
    brandName: string;
    positionName: string;
    url: string;
}

export interface AdminJobSummaryDirectImagesCreateReq {
    brandName: string;
    positionName: string;
    images: string[];
    sourceUrl?: string;
}

export interface AdminJobSummaryView {
    summaryId: number;
    brandId: number;
    brandName: string;
    positionId: number;
    positionName: string;
    positionCategoryName: string;
    careerType: string;
    careerYears?: string | null;
    isActive: boolean;
    sourceUrl?: string | null;
    createdAt: string;
}

export type ReportStatus = 'PENDING' | 'REVIEWED' | 'RESOLVED' | 'REJECTED';
export type ReportTargetType = 'JOB_SUMMARY' | 'JOB_SUMMARY_REVIEW' | 'MEMBER' | 'BOARD' | 'COMMENT';
export type ReportProcessType = 'REVIEW' | 'RESOLVE' | 'RESOLVE_AND_DELETE_TARGET' | 'REJECT';

export interface AdminReportView {
    id: number;
    reporterId: number;
    reporterUsername: string;
    targetType: ReportTargetType;
    targetId: number;
    targetLabel?: string | null;
    reason: string;
    detail?: string | null;
    status: ReportStatus;
    reviewedAt?: string | null;
    createdAt: string;
}

export type AdminRagIntent =
  | 'DOCUMENT_SEARCH'
  | 'PATTERN_ANALYSIS'
  | 'EXPERIENCE_ANALYSIS'
  | 'STATISTICS'
  | 'KEYWORD_SEARCH'
  | 'SUMMARY';

export interface AdminRagLogView {
    id: number;
    memberId: number;
    question: string;
    intent: AdminRagIntent;
    parsedText?: string | null;
    parsedFiltersJson?: string | null;
    contextJson?: string | null;
    answer: string;
    reasoning?: string | null;
    evidencesJson?: string | null;
    sourcesJson?: string | null;
    createdAt: string;
}
