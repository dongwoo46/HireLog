import { useEffect, useRef, useState } from "react";
import { useLocation, useNavigate } from "react-router-dom";
import { TbBell, TbReload } from "react-icons/tb";
import { useNotifications } from "../../hooks/useNotifications";
import type { NotificationItem } from "../../services/notificationService";

function targetPath({ referenceType, referenceId }: NotificationItem) {
  if (referenceType === "JOB_SUMMARY" && referenceId)
    return `/jd/${referenceId}`;
  if (referenceType === "USER_REQUEST" && referenceId)
    return `/requests/${referenceId}`;
  if (referenceType === "SYSTEM_INCIDENT" || referenceType === "PIPELINE_RUN")
    return "/admin?tab=incidents";
  if (referenceType === "RECOMMENDATION") return "/jd?sortBy=RECOMMENDED";
  return null;
}

function NotificationRow({
  notification,
  onClick,
}: {
  notification: NotificationItem;
  onClick: () => void;
}) {
  return (
    <button
      onClick={onClick}
      className={`w-full border-b border-gray-50 px-4 py-3 text-left text-sm transition last:border-none ${
        notification.isRead
          ? "bg-white text-gray-600 hover:bg-gray-50"
          : "bg-[#4CDFD5]/5 font-semibold text-gray-800 hover:bg-[#4CDFD5]/10"
      }`}
    >
      <p className="mb-1 line-clamp-1">{notification.title}</p>
      {notification.message && (
        <p className="line-clamp-2 text-xs font-normal text-gray-500">
          {notification.message}
        </p>
      )}
    </button>
  );
}

function NotificationList({
  notifications,
  onReload,
  onSelect,
}: {
  notifications: NotificationItem[];
  onReload: () => void;
  onSelect: (notification: NotificationItem) => void;
}) {
  return (
    <div className="absolute right-0 mt-3 max-h-[28rem] w-[min(24rem,calc(100vw-1rem))] overflow-y-auto rounded-2xl border border-gray-100 bg-white shadow-2xl">
      <div className="flex items-center justify-between border-b border-gray-100 px-4 py-3">
        <span className="text-xs font-semibold uppercase tracking-wider text-gray-500">
          알림
        </span>
        <button
          onClick={(e) => {
            e.stopPropagation();
            onReload();
          }}
          className="flex items-center gap-1 rounded-md px-2 py-1 text-xs font-semibold text-gray-400 transition hover:bg-gray-50 hover:text-gray-700"
          title="새로고침"
        >
          <TbReload size={14} /> 새로고침
        </button>
      </div>
      {notifications.length === 0 ? (
        <div className="p-6 text-center text-sm text-gray-400">
          새로운 알림이 없습니다.
        </div>
      ) : (
        notifications.map((notification) => (
          <NotificationRow
            key={notification.id}
            notification={notification}
            onClick={() => onSelect(notification)}
          />
        ))
      )}
    </div>
  );
}

/** 로그인한 사용자의 알림 버튼과 목록 */
export function NotificationMenu() {
  const navigate = useNavigate();
  const { pathname } = useLocation();
  const { notifications, unreadCount, load, markRead } = useNotifications();
  const [isOpen, setIsOpen] = useState(false);
  const menuRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const handleClickOutside = (event: MouseEvent) => {
      if (!menuRef.current?.contains(event.target as Node)) setIsOpen(false);
    };
    if (isOpen) document.addEventListener("mousedown", handleClickOutside);
    return () => document.removeEventListener("mousedown", handleClickOutside);
  }, [isOpen]);

  useEffect(() => setIsOpen(false), [pathname]);

  const toggle = () => {
    if (!isOpen) load();
    setIsOpen(!isOpen);
  };

  const select = async (notification: NotificationItem) => {
    await markRead(notification);
    const path = targetPath(notification);
    if (path) navigate(path);
  };

  return (
    <div className="relative" ref={menuRef}>
      <button
        onClick={toggle}
        className="relative rounded-xl p-2 text-gray-500 transition hover:bg-gray-50"
      >
        <TbBell size={22} />
        {unreadCount > 0 && (
          <span className="absolute right-1 top-1 flex h-4 min-w-[1rem] items-center justify-center rounded-full bg-rose-500 px-1.5 text-[10px] font-bold text-white">
            {unreadCount}
          </span>
        )}
      </button>
      {isOpen && (
        <NotificationList
          notifications={notifications}
          onReload={load}
          onSelect={select}
        />
      )}
    </div>
  );
}
