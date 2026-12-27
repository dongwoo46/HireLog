import { TbX } from "react-icons/tb";
import { useSearchPicker } from "../../hooks/useSearchPickers";
import {
  jdSummaryService,
  type SearchOptionItem,
} from "../../services/jdSummaryService";
import { jobCardService } from "../../services/jobCardService";
import { ToggleChip } from "../common/ToggleChip";

const MAX_OPTIONS = 15;

interface Props {
  skills: string[];
  onChange: (skills: string[]) => void;
}

/** 검색어가 없으면 내가 저장하거나 지원한 공고의 기술이 앞. 없으면 자주 나오는 기술 */
const searchSkills = async (query?: string): Promise<SearchOptionItem[]> => {
  const [mine, all] = await Promise.all([
    query ? [] : jobCardService.getSkillCandidates(),
    jdSummaryService.searchTechStacks(query),
  ]);
  const names = new Set([...mine, ...all.map(({ name }) => name)]);
  return [...names].map((name, id) => ({ id, name }));
};

/** 공고에 쓰인 기술 이름에서 고름. 이름이 같아야 겹친 기술로 셈 */
export const SkillField = ({ skills, onChange }: Props) => {
  const { query, setQuery, options } = useSearchPicker(searchSkills, "기술");
  const mine = new Set(skills.map((skill) => skill.toLowerCase()));
  const candidates = options
    .filter(({ name }) => !mine.has(name.toLowerCase()))
    .slice(0, MAX_OPTIONS);
  return (
    <div className="space-y-2.5">
      {skills.length > 0 && (
        <ul className="flex flex-wrap gap-1.5">
          {skills.map((skill) => (
            <li key={skill}>
              <button
                type="button"
                aria-label={`${skill} 빼기`}
                onClick={() =>
                  onChange(skills.filter((item) => item !== skill))
                }
                className="inline-flex min-h-8 items-center gap-1 rounded-lg bg-[#3FB6B2]/15 px-2.5 text-xs font-semibold text-[#1f7f7b]"
              >
                {skill}
                <TbX size={13} />
              </button>
            </li>
          ))}
        </ul>
      )}
      <input
        type="search"
        aria-label="기술 검색"
        placeholder="기술 검색"
        value={query}
        onChange={(e) => setQuery(e.target.value)}
        className="h-10 w-full max-w-sm rounded-lg border border-gray-200 px-3 text-sm outline-none focus:border-[#3FB6B2]"
      />
      <div className="flex flex-wrap gap-1.5">
        {candidates.map(({ name }) => (
          <ToggleChip
            key={name}
            selected={false}
            onClick={() => onChange([...skills, name])}
          >
            {name}
          </ToggleChip>
        ))}
      </div>
    </div>
  );
};
