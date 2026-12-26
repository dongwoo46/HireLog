import { useEffect, useState } from "react";
import { Link, useLocation, useNavigate } from "react-router-dom";
import { TbMenu2, TbX } from "react-icons/tb";
import { useAuthStore } from "../store/authStore";
import { DesktopNav } from "./header/DesktopNav";
import { MobileMenu } from "./header/MobileMenu";
import { NotificationMenu } from "./header/NotificationMenu";

function LoginLinks() {
  return (
    <div className="hidden items-center gap-2 md:flex">
      <Link
        to="/login"
        className="rounded-full border border-gray-200 px-4 py-2 text-sm font-semibold text-gray-700 hover:bg-gray-50"
      >
        로그인
      </Link>
      <Link
        to="/signup"
        className="rounded-full bg-gray-900 px-4 py-2 text-sm font-semibold text-white hover:bg-black"
      >
        회원가입
      </Link>
    </div>
  );
}

export function Header() {
  const { isAuthenticated, user, logout } = useAuthStore();
  const navigate = useNavigate();
  const { pathname } = useLocation();
  const [isMobileOpen, setIsMobileOpen] = useState(false);
  const isAdmin = user?.role === "ADMIN";

  useEffect(() => setIsMobileOpen(false), [pathname]);

  const handleLogout = async () => {
    await logout();
    navigate("/");
  };

  return (
    <header className="fixed z-50 w-full border-b border-gray-100 bg-white/95 backdrop-blur">
      <div className="mx-auto flex h-16 max-w-7xl items-center justify-between px-4 sm:px-6">
        <Link
          to={isAuthenticated ? "/" : "/jd"}
          className="flex items-center"
          aria-label="HireLog home"
        >
          <img
            src="/hirelog_no_bg.png"
            alt="HireLog"
            className="h-12 w-auto object-contain sm:h-14"
          />
        </Link>

        <DesktopNav isAuthenticated={isAuthenticated} isAdmin={isAdmin} />

        <div className="flex items-center gap-2 sm:gap-4">
          {isAuthenticated ? (
            <>
              <NotificationMenu />
              <button
                className="flex h-10 w-10 items-center justify-center rounded-full bg-gradient-to-tr from-[#276db8] to-[#4CDFD5] text-sm font-black uppercase text-white"
                onClick={() => navigate("/profile")}
              >
                {user?.username?.charAt(0) || "U"}
              </button>
              <button
                onClick={handleLogout}
                className="hidden text-sm font-bold text-gray-400 hover:text-rose-500 md:inline-block"
              >
                로그아웃
              </button>
            </>
          ) : (
            <LoginLinks />
          )}

          <button
            className="p-2 text-gray-600 md:hidden"
            onClick={() => setIsMobileOpen((prev) => !prev)}
          >
            {isMobileOpen ? <TbX size={26} /> : <TbMenu2 size={26} />}
          </button>
        </div>
      </div>

      {isMobileOpen && (
        <MobileMenu
          isAuthenticated={isAuthenticated}
          isAdmin={isAdmin}
          onClose={() => setIsMobileOpen(false)}
          onLogout={handleLogout}
        />
      )}
    </header>
  );
}
