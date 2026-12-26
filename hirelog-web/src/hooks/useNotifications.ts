import { useCallback, useEffect, useState } from "react";
import {
  notificationService,
  type NotificationItem,
} from "../services/notificationService";

const REFRESH_EVENTS = [
  "JOB_SUMMARY_COMPLETED",
  "JOB_SUMMARY_FAILED",
  "JOB_SUMMARY_DUPLICATE",
];

/** 최근 알림 20건. 공고 등록 결과가 오면 다시 읽음 */
export function useNotifications(isAuthenticated: boolean) {
  const [notifications, setNotifications] = useState<NotificationItem[]>([]);
  const [unreadCount, setUnreadCount] = useState(0);

  const load = useCallback(async () => {
    if (!isAuthenticated) return;
    try {
      const pageResult = await notificationService.getNotifications(0, 20);
      setNotifications(pageResult.notifications.items || []);
      setUnreadCount(pageResult.unreadCount || 0);
    } catch (error) {
      console.error("Failed to load notifications", error);
    }
  }, [isAuthenticated]);

  useEffect(() => {
    if (!isAuthenticated) {
      setNotifications([]);
      setUnreadCount(0);
      return;
    }
    load();
  }, [isAuthenticated, load]);

  useEffect(() => {
    if (!isAuthenticated) return;
    const eventSource = new EventSource("/api/sse/subscribe", {
      withCredentials: true,
    });
    const refresh = () => {
      void load();
    };
    REFRESH_EVENTS.forEach((name) =>
      eventSource.addEventListener(name, refresh),
    );
    return () => {
      REFRESH_EVENTS.forEach((name) =>
        eventSource.removeEventListener(name, refresh),
      );
      eventSource.close();
    };
  }, [isAuthenticated, load]);

  const markRead = async (notification: NotificationItem) => {
    if (notification.isRead) return;
    try {
      await notificationService.markAsRead([notification.id]);
      setNotifications((prev) =>
        prev.map((item) =>
          item.id === notification.id ? { ...item, isRead: true } : item,
        ),
      );
      setUnreadCount((prev) => Math.max(0, prev - 1));
    } catch (error) {
      console.error("Failed to mark notification as read", error);
    }
  };

  return { notifications, unreadCount, load, markRead };
}
