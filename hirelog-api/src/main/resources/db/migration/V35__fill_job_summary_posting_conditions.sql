-- V34 가 만든 칸을 수집 원본으로 채움. 규칙은 WantedPostingMapper 와 같음
WITH source AS (
    SELECT url,
           detail #> '{payload,career}' AS career,
           detail #> '{payload,address}' AS address,
           detail #> '{payload,is_remote_work}' AS remote
      FROM crawl_candidate
     WHERE detail IS NOT NULL
), parsed AS (
    SELECT url, address, remote,
           COALESCE(career -> 'is_newbie' = 'true', FALSE) AS newbie,
           COALESCE(career -> 'is_expert' = 'true', FALSE) AS expert,
           CASE WHEN jsonb_typeof(career -> 'annual_from') = 'number' THEN (career ->> 'annual_from')::numeric END AS years_from,
           CASE WHEN jsonb_typeof(career -> 'annual_to') = 'number' THEN (career ->> 'annual_to')::numeric END AS years_to
      FROM source
), conditions AS (
    SELECT url,
           CASE WHEN newbie AND NOT expert THEN 0
                WHEN expert AND years_from BETWEEN 0 AND 99 THEN years_from END AS min_years,
           CASE WHEN newbie AND NOT expert THEN 0
                WHEN expert AND years_from BETWEEN 0 AND 99 AND years_to BETWEEN years_from AND 99 THEN years_to END AS max_years,
           NULLIF(left(concat_ws(' ', NULLIF(btrim(address ->> 'location'), ''), NULLIF(btrim(address ->> 'district'), '')), 100), '')
               AS location,
           CASE WHEN jsonb_typeof(remote) = 'boolean' THEN remote = 'true' END AS is_remote
      FROM parsed
)
UPDATE job_summary summary
   SET min_years = conditions.min_years,
       max_years = conditions.max_years,
       location  = conditions.location,
       is_remote = conditions.is_remote
  FROM conditions
 WHERE conditions.url = summary.source_url;
