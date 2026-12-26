const EOK = 100_000_000;
const MAN = 10_000;

/** 만원 아래는 버림. 예: 28794424000 → 287억 9,442만원 */
export function formatWon(value: number): string {
    const sign = value < 0 ? '-' : '';
    const amount = Math.abs(value);
    const eok = Math.floor(amount / EOK);
    const man = Math.floor((amount % EOK) / MAN);
    if (!eok && !man) return `${value.toLocaleString()}원`;
    const parts = [eok && `${eok.toLocaleString()}억`, man && `${man.toLocaleString()}만`].filter(Boolean);
    return `${sign}${parts.join(' ')}원`;
}

/** 회사가 직접 적은 주소. http(s) 가 아닌 주소(javascript: 등)는 링크로 만들지 않음 */
export function companyHomepageUrl(homepage?: string | null): string | null {
    if (!homepage) return null;
    const candidate = /^[a-z][a-z0-9+.-]*:(?!\d)/i.test(homepage) ? homepage : `https://${homepage}`;
    if (!URL.canParse(candidate)) return null;
    return /^https?:$/.test(new URL(candidate).protocol) ? candidate : null;
}
