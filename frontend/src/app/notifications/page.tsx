"use client";

import { useCallback, useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { Bell, CheckCheck, ChevronLeft, ChevronRight } from "lucide-react";
import {
  fetchNotifications,
  markAllNotificationsRead,
  markNotificationRead,
  type NotificationItem,
  type PaginatedResult,
} from "@/lib/api";
import { getToken } from "@/lib/auth";
import { formatLocalDateTime, useIsMounted } from "@/lib/format";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { EmptyState } from "@/components/ui/empty-state";
import { ErrorState } from "@/components/ui/error-state";
import { Skeleton } from "@/components/ui/skeleton";

export default function NotificationsPage() {
  const router = useRouter();
  const mounted = useIsMounted();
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
    <main className="mx-auto max-w-3xl space-y-5 px-4 py-6 sm:px-6 sm:py-8">
      <Card>
        <CardContent className="flex flex-wrap items-center justify-between gap-4">
          <div className="flex items-center gap-3">
            <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-[var(--radius-lg)] bg-[var(--accent-soft)] text-[var(--accent-soft-text)]">
              <Bell className="h-5 w-5" aria-hidden="true" />
            </div>
            <div>
              <h1 className="text-2xl font-bold text-[var(--foreground)]">Notifications</h1>
              <p className="text-sm text-[var(--muted)]">
                Updates about your orders, applications, and deliveries.
              </p>
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <Button
              variant={!unreadOnly ? "primary" : "outline"}
              size="sm"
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
              size="sm"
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
              size="sm"
              isLoading={markingAll}
              onClick={() => void handleMarkAll()}
            >
              <CheckCheck className="h-4 w-4" aria-hidden="true" />
              Mark all read
            </Button>
          </div>
        </CardContent>
      </Card>

      {error && (
        <ErrorState
          title="Could not update notifications"
          message={error}
          onRetry={() => {
            setLoading(true);
            void loadList();
          }}
        />
      )}

      {loading ? (
        <div className="space-y-3">
          <Skeleton className="h-24 w-full rounded-[var(--radius-xl)]" />
          <Skeleton className="h-24 w-full rounded-[var(--radius-xl)]" />
        </div>
      ) : !data || data.content.length === 0 ? (
        <EmptyState
          icon={<Bell className="h-6 w-6" aria-hidden="true" />}
          title={unreadOnly ? "No unread notifications" : "No notifications yet"}
          description={
            unreadOnly
              ? "You are caught up on all unread updates."
              : "Order status updates and account notices will appear here."
          }
        />
      ) : (
        <div className="space-y-3">
          {data.content.map((n) => (
            <Card
              key={n.id}
              className={
                n.read
                  ? undefined
                  : "border-[var(--accent)]/40 bg-[var(--accent-soft)]/30"
              }
            >
              <CardContent className="flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
                <div className="space-y-1">
                  <div className="flex flex-wrap items-center gap-2">
                    <h2 className="font-semibold text-[var(--foreground)]">{n.title}</h2>
                    <Badge variant="neutral">{n.type}</Badge>
                    {!n.read && <Badge variant="accent">Unread</Badge>}
                  </div>
                  <p className="text-sm text-[var(--foreground)]">{n.body}</p>
                  <p className="text-xs text-[var(--muted)]">
                    {formatLocalDateTime(n.createdAt, mounted)}
                  </p>
                </div>

                {!n.read && (
                  <Button
                    variant="outline"
                    size="sm"
                    className="shrink-0"
                    isLoading={busyId === n.id}
                    onClick={() => void handleMarkRead(n.id)}
                  >
                    Mark read
                  </Button>
                )}
              </CardContent>
            </Card>
          ))}

          {data.totalPages > 1 && (
            <div className="flex items-center justify-between pt-2 text-sm text-[var(--muted)]">
              <span>
                Page {data.page + 1} of {data.totalPages}
              </span>
              <div className="flex gap-2">
                <Button
                  variant="outline"
                  size="sm"
                  disabled={page === 0}
                  onClick={() => {
                    setLoading(true);
                    setPage((p) => Math.max(0, p - 1));
                  }}
                >
                  <ChevronLeft className="h-4 w-4" aria-hidden="true" />
                  Previous
                </Button>
                <Button
                  variant="outline"
                  size="sm"
                  disabled={data.last}
                  onClick={() => {
                    setLoading(true);
                    setPage((p) => p + 1);
                  }}
                >
                  Next
                  <ChevronRight className="h-4 w-4" aria-hidden="true" />
                </Button>
              </div>
            </div>
          )}
        </div>
      )}
    </main>
  );
}
