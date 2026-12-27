package com.hirelog.api.relation.domain.type

/** 항목에 그 별점을 준 이유. 이름이 DB 와 학습 자료에 저장되므로 바꾸지 않음 */
enum class RatingReason(
    val aspect: RatingAspect,
) {
    BUILD_NEW(RatingAspect.WORK),
    MOSTLY_OPERATION(RatingAspect.WORK),
    SIMILAR_TO_MINE(RatingAspect.WORK),
    VAGUE_WORK(RatingAspect.WORK),

    KNOWN_TECH(RatingAspect.TECH),
    WANT_TO_LEARN(RatingAspect.TECH),
    DISLIKED_TECH(RatingAspect.TECH),

    WANTED_ROLE(RatingAspect.DIRECTION),
    DIFFERENT_ROLE(RatingAspect.DIRECTION),

    LIKED_DOMAIN(RatingAspect.DOMAIN),
    DISLIKED_DOMAIN(RatingAspect.DOMAIN),

    WELL_KNOWN(RatingAspect.COMPANY),
    STABLE(RatingAspect.COMPANY),
    TOO_SMALL(RatingAspect.COMPANY),
    UNSTABLE(RatingAspect.COMPANY),

    FLEXIBLE_WORK(RatingAspect.CULTURE),
    GOOD_ENGINEERING(RatingAspect.CULTURE),
    LONG_HOURS(RatingAspect.CULTURE),

    PROUD_NAME(RatingAspect.FAME),
    UNKNOWN_NAME(RatingAspect.FAME),

    REMOTE_OK(RatingAspect.WORK_STYLE),
    FLEXIBLE_HOURS(RatingAspect.WORK_STYLE),
    OFFICE_ONLY(RatingAspect.WORK_STYLE),

    BIGGER_SERVICE(RatingAspect.CAREER_VALUE),
    STRONGER_RESUME(RatingAspect.CAREER_VALUE),
    NO_BETTER_THAN_NOW(RatingAspect.CAREER_VALUE),

    HIGHER_PAY(RatingAspect.PAY),
    GOOD_REWARD(RatingAspect.PAY),
    LOWER_PAY(RatingAspect.PAY),

    FAST_GROWING(RatingAspect.GROWTH),
    GOOD_COLLEAGUES(RatingAspect.GROWTH),
    LITTLE_GROWTH(RatingAspect.GROWTH),

    BIG_TRAFFIC(RatingAspect.SCALE),
    SMALL_SCALE(RatingAspect.SCALE),

    LEADS_WORK(RatingAspect.ROLE),
    HIGHER_POSITION(RatingAspect.ROLE),
    NARROW_ROLE(RatingAspect.ROLE),

    MEETS_REQUIREMENTS(RatingAspect.DOCUMENT),
    LACKS_YEARS(RatingAspect.DOCUMENT),
    LACKS_SKILLS(RatingAspect.DOCUMENT),

    STRONG_AT_ASSIGNMENT(RatingAspect.ASSIGNMENT),
    WEAK_AT_CODING_TEST(RatingAspect.ASSIGNMENT),

    HAS_STORY(RatingAspect.INTERVIEW),
    LACKS_STORY(RatingAspect.INTERVIEW),
}
