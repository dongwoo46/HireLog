import { Link, useLocation, useNavigate } from "react-router-dom";
import { TbSettings } from "react-icons/tb";
import { visibleNavLinks } from "./navLinks";

interface MobileMenuProps {
  isAuthenticated: boolean;
  isAdmin: boolean;
  onClose: () => void;
  onLogout: () => Promise<void>;
}

export function MobileMenu({
  isAuthenticated,
  isAdmin,
  onClose,
  onLogout,
}: MobileMenuProps) {
  const navigate = useNavigate();
  const { pathname } = useLocation();

  return (
    <div className="absolute right-6 top-[4.5rem] z-50 w-56 overflow-hidden rounded-2xl border border-gray-100 bg-white/95 shadow-2xl backdrop-blur md:hidden">
      <nav className="flex flex-col space-y-3 px-4 py-4">
        {visibleNavLinks(isAuthenticated).map(({ label, path, Icon }) => (
          <Link
            key={path}
            to={path}
            onClick={onClose}
            className={`flex items-center gap-2 text-sm font-bold transition-colors ${
              pathname === path
                ? "text-[#4CDFD5]"
                : "text-gray-600 hover:text-[#4CDFD5]"
            }`}
          >
            <span className="scale-[0.85]">
              <Icon size={20} />
            </span>
            {label}
          </Link>
        ))}

        <button
          onClick={() => {
            onClose();
            navigate("/service-intro");
          }}
          className="text-left text-sm font-bold text-gray-600 transition-colors hover:text-[#4CDFD5]"
        >
          서비스 소개
        </button>

        {isAdmin && (
          <div className="border-t border-gray-100/50 pt-2">
            <Link
              to="/admin"
              onClick={onClose}
              className="flex items-center gap-2 text-sm font-bold text-[#3FB6B2] transition-colors hover:text-[#35A09D]"
            >
              <TbSettings size={18} />
              관리자
            </Link>
          </div>
        )}

        <div className="border-t border-gray-100/50 pt-2">
          {isAuthenticated ? (
            <LogoutButton onClose={onClose} onLogout={onLogout} />
          ) : (
            <LoginLinks onClose={onClose} />
          )}
        </div>
      </nav>
    </div>
  );
}

function LoginLinks({ onClose }: Pick<MobileMenuProps, "onClose">) {
  return (
    <>
      <Link
        to="/login"
        onClick={onClose}
        className="mb-2 block rounded-lg border border-gray-200 px-3 py-2 text-center text-sm font-semibold text-gray-700"
      >
        로그인
      </Link>
      <Link
        to="/signup"
        onClick={onClose}
        className="block rounded-lg bg-gray-900 px-3 py-2 text-center text-sm font-semibold text-white"
      >
        회원가입
      </Link>
    </>
  );
}

function LogoutButton({
  onClose,
  onLogout,
}: Pick<MobileMenuProps, "onClose" | "onLogout">) {
  return (
    <button
      onClick={async () => {
        onClose();
        await onLogout();
      }}
      className="block w-full rounded-lg border border-rose-100 px-3 py-2 text-center text-sm font-semibold text-rose-600"
    >
      로그아웃
    </button>
  );
}
