"use client";

import { useCallback, useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { AlertCircle, Bell, CheckCheck, Loader2 } from "lucide-react";
import { Button } from "@/components/ui/button";
import {
  fetchNotifications,
  markAllNotificationsRead,
  markNotificationRead,
  type NotificationItem,
  type PaginatedResult,
} from "@/lib/api";
import { getToken } from "@/lib/auth";

export default function NotificationsPage() {
  const router = useRouter();
  const [unreadOnly, setUnreadOnly] = useState(false);
  const [page, setPage] = useState(0);
  const [data, setData] = useState<PaginatedResult<NotificationItem> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [busyId, setBusyId] = useState<string | null>(null);
  const [markingAll, setMarkingAll] = useState(false);

  const loadList = useCallback(async () => {
    setError(null);
    try {
      const res = await fetchNotifications(unreadOnly, page, 20);
      setData(res);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to load notifications");
    } finally {
      setLoading(false);
    }
  }, [unreadOnly, page]);

  useEffect(() => {
    if (!getToken()) {
      router.push("/login");
      return;
    }
    let cancelled = false;
    void fetchNotifications(unreadOnly, page, 20)
      .then((res) => {
        if (!cancelled) setData(res);
      })
      .catch((err) => {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : "Failed to load notifications");
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [router, unreadOnly, page]);

  const handleMarkRead = async (id: string) => {
    setBusyId(id);
    setError(null);
    try {
      await markNotificationRead(id);
      await loadList();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to mark notification read");
    } finally {
      setBusyId(null);
    }
  };

  const handleMarkAll = async () => {
    setMarkingAll(true);
    setError(null);
    try {
      await markAllNotificationsRead();
      await loadList();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to mark all notifications read");
    } finally {
      setMarkingAll(false);
    }
  };

  return (
    <main className="min-h-screen bg-gray-50 px-4 py-8 sm:px-6">
      <div className="mx-auto max-w-3xl space-y-5">
        <header className="flex flex-wrap items-center justify-between gap-3 rounded-xl border bg-white p-5 shadow-sm">
          <div className="flex items-center gap-3">
            <Bell className="h-6 w-6 text-orange-600" />
            <div>
              <h1 className="text-2xl font-bold text-gray-900">Notifications</h1>
              <p className="text-sm text-gray-600">
                Updates about your orders, onboarding applications, and deliveries.
              </p>
            </div>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <Button
              variant={!unreadOnly ? "primary" : "outline"}
              className="h-9 px-3 text-xs"
              onClick={() => {
                setLoading(true);
                setPage(0);
                setUnreadOnly(false);
              }}
            >
              All
            </Button>
            <Button
              variant={unreadOnly ? "primary" : "outline"}
              className="h-9 px-3 text-xs"
              onClick={() => {
                setLoading(true);
                setPage(0);
                setUnreadOnly(true);
              }}
            >
              Unread
            </Button>
            <Button
              variant="outline"
              className="h-9 px-3 text-xs"
              isLoading={markingAll}
              onClick={() => void handleMarkAll()}
            >
              <CheckCheck className="mr-1.5 h-4 w-4" />
              Mark all read
            </Button>
          </div>
        </header>

        {error && (
          <div className="flex items-center gap-2 rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">
            <AlertCircle className="h-4 w-4 shrink-0" />
            <span>{error}</span>
          </div>
        )}

        <section className="rounded-xl border bg-white p-5 shadow-sm">
          {loading ? (
            <div className="flex justify-center py-12">
              <Loader2 className="h-7 w-7 animate-spin text-orange-600" />
            </div>
          ) : !data || data.content.length === 0 ? (
            <div className="py-12 text-center">
              <Bell className="mx-auto mb-3 h-8 w-8 text-gray-300" />
              <p className="text-sm text-gray-500">
                {unreadOnly ? "No unread notifications." : "You have no notifications yet."}
              </p>
            </div>
          ) : (
            <div className="space-y-3">
              {data.content.map((n) => (
                <article
                  key={n.id}
                  className={`flex flex-col justify-between gap-3 rounded-lg border p-4 sm:flex-row sm:items-center ${
                    n.read ? "bg-white" : "border-orange-200 bg-orange-50/40"
                  }`}
                >
                  <div>
                    <div className="flex flex-wrap items-center gap-2">
                      <h2 className="font-semibold text-gray-900">{n.title}</h2>
                      <span className="rounded-full bg-gray-100 px-2 py-0.5 text-[11px] font-medium text-gray-700">
                        {n.type}
                      </span>
                      {!n.read && (
                        <span className="rounded-full bg-orange-100 px-2 py-0.5 text-[11px] font-semibold text-orange-800">
                          UNREAD
                        </span>
                      )}
                    </div>
                    <p className="mt-1 text-sm text-gray-700">{n.body}</p>
                    <p className="mt-1 text-xs text-gray-500">
                      {new Date(n.createdAt).toLocaleString()}
                    </p>
                  </div>

                  {!n.read && (
                    <Button
                      variant="outline"
                      className="h-8 shrink-0 px-3 text-xs"
                      isLoading={busyId === n.id}
                      onClick={() => void handleMarkRead(n.id)}
                    >
                      Mark read
                    </Button>
                  )}
                </article>
              ))}

              {data.totalPages > 1 && (
                <div className="flex items-center justify-between pt-2 text-xs text-gray-600">
                  <span>
                    Page {data.page + 1} of {data.totalPages}
                  </span>
                  <div className="flex gap-2">
                    <Button
                      variant="outline"
                      className="h-8 px-3 text-xs"
                      disabled={data.first}
                      onClick={() => setPage((p) => Math.max(0, p - 1))}
                    >
                      Previous
                    </Button>
                    <Button
                      variant="outline"
                      className="h-8 px-3 text-xs"
                      disabled={data.last}
                      onClick={() => setPage((p) => p + 1)}
                    >
                      Next
                    </Button>
                  </div>
                </div>
              )}
            </div>
          )}
        </section>
      </div>
    </main>
  );
}
