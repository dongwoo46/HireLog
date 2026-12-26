package com.hirelog.api.job.application.summary.pipeline

/**
 * 공고 제목과 직무 분류 글자로 포지션 이름(position 테이블의 name)을 고르는 규칙
 */
object PositionClassifier {
    const val UNKNOWN = "UNKNOWN"

    private val FULLSTACK = rule("""풀\s*스[택텍]|full[\s-]?stack""")
    private val FRONTEND = rule("""프론트|front[\s-]?end|퍼블리셔""")
    private val BACKEND =
        rule(
            """백[엔앤]드|back[\s-]?end|서버|(?<![a-z])server(?![a-z])|스프링|spring|(?<![a-z])java(?![a-z])""",
        )

    // 위에서부터 먼저 맞는 규칙 적용. 좁은 직무가 넓은 직무(AI, 데이터)보다 앞
    private val RULES: List<Pair<Regex, String>> =
        listOf(
            rule("""(?<![a-z])ax(?![a-z])\s*컨설턴트|(ai|인공지능)\s*전환""") to "AX Consultant",
            rule("""(?<![a-z])fde(?![a-z])|forward[\s-]deployed|솔루션\s*엔지니어|solutions?\s*engineer""") to
                "Solutions Engineer",
            rule("""프로젝트\s*매니저|project\s*manager""") to "Project Manager",
            rule("""프로덕트\s*매니저|product\s*manager|(?<![a-z])pm(?![a-z])""") to "Product Manager",
            rule("""프로덕트\s*오너|product\s*owner|(?<![a-z])po(?![a-z])""") to "Product Owner",
            rule("""(서비스|제품|웹|앱|화면)\s*기획""") to "Service Planner",
            FULLSTACK to "Fullstack Engineer",
            BACKEND to "Backend Engineer",
            FRONTEND to "Frontend Engineer",
            rule("""안드로이드|android|(?<![a-z])ios(?![a-z])|모바일|flutter|react\s*native|앱\s*개발""") to
                "Mobile App Engineer",
            rule("""데브옵스|dev\s*ops""") to "DevOps Engineer",
            rule("""(?<![a-z])sre(?![a-z])|site\s*reliability""") to "Site Reliability Engineer",
            rule("""로봇|로보틱스|robot|자율\s*주행|autonomous\s*driving|내비게이션|네비게이션|navigation""") to "Robotics Engineer",
            rule("""데이터\s*엔지니어|data\s*engineer""") to "Data Engineer",
            rule("""데이터\s*분석|data\s*analyst""") to "Data Analyst",
            rule("""데이터\s*사이언|data\s*scien""") to "Data Scientist",
            rule("""머신\s*러닝|딥\s*러닝|machine\s*learning|(?<![a-z])ml(?![a-z])""") to "Machine Learning Engineer",
            rule("""(?<![a-z])(ai|llm)(?![a-z])|인공지능""") to "AI Engineer",
            rule("""클라우드|cloud""") to "Cloud Engineer",
            rule("""플랫폼\s*엔지니어|platform\s*engineer""") to "Platform Engineer",
            rule("""보안|security""") to "Security Engineer",
            rule("""시스템\s*엔지니어|systems?\s*engineer""") to "System Engineer",
        )

    /**
     * @param clues 믿을 만한 순서의 단서(공고 제목 → 직무 분류)
     * @return 포지션 이름. 모르면 UNKNOWN
     */
    fun classify(clues: List<String>): String = clues.firstNotNullOfOrNull(::classifyOne) ?: UNKNOWN

    private fun classifyOne(clue: String): String? {
        if (FRONTEND.containsMatchIn(clue) && BACKEND.containsMatchIn(clue)) return "Fullstack Engineer"
        return RULES.firstOrNull { (pattern, _) -> pattern.containsMatchIn(clue) }?.second
    }

    // \b 는 한글도 낱말 글자로 보아 «PO는» 을 놓침. 그래서 영문 경계만 직접 확인
    private fun rule(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)
}
