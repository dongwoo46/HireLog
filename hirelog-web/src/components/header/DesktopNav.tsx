import { Link, useLocation, useNavigate } from "react-router-dom";
import { visibleNavLinks } from "./navLinks";

interface DesktopNavProps {
  isAuthenticated: boolean;
  isAdmin: boolean;
}

export function DesktopNav({ isAuthenticated, isAdmin }: DesktopNavProps) {
  const navigate = useNavigate();
  const { pathname } = useLocation();

  return (
    <nav className="hidden items-center gap-8 text-sm font-bold text-gray-500 md:flex">
      {visibleNavLinks(isAuthenticated).map((link) => (
        <Link
          key={link.path}
          to={link.path}
          className={`transition-colors hover:text-[#4CDFD5] ${
            pathname === link.path
              ? "border-b-2 border-[#4CDFD5] py-5 text-gray-900"
              : ""
          }`}
        >
          {link.label}
        </Link>
      ))}

      <button
        onClick={() => navigate("/service-intro")}
        className="transition-colors hover:text-[#4CDFD5]"
      >
        서비스 소개
      </button>

      {isAdmin && (
        <Link to="/admin" className="font-bold text-[#3FB6B2]">
          관리자
        </Link>
      )}
    </nav>
  );
}
