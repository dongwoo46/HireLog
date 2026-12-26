import type { IconType } from "react-icons";
import {
  TbBookmark,
  TbBuilding,
  TbList,
  TbMessageCircle,
  TbUserCircle,
} from "react-icons/tb";

interface NavLink {
  label: string;
  path: string;
  Icon: IconType;
  authOnly?: boolean;
}

const NAV_LINKS: NavLink[] = [
  { label: "JD 목록", path: "/jd", Icon: TbList },
  { label: "내 공고", path: "/my-jobs", Icon: TbBookmark, authOnly: true },
  { label: "회사", path: "/companies", Icon: TbBuilding, authOnly: true },
  { label: "게시판", path: "/boards", Icon: TbMessageCircle },
  { label: "문의사항", path: "/requests", Icon: TbUserCircle, authOnly: true },
];

export const visibleNavLinks = (isAuthenticated: boolean) =>
  NAV_LINKS.filter((link) => !link.authOnly || isAuthenticated);
