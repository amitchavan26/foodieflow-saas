"use client";

import * as React from "react";
import { AlertCircle, CheckCircle2, Info, X } from "lucide-react";
import { subscribeToasts, emitToast, type ToastPayload, type ToastVariant } from "@/lib/toastEvents";
import { cn } from "@/lib/utils";

type ActiveToast = {
  id: string;
  title: string;
  description?: string;
  variant: ToastVariant;
};

const ToastContext = React.createContext<{
  showToast: (payload: ToastPayload) => void;
}>({
  showToast: emitToast,
});

const VARIANT_STYLES: Record<ToastVariant, string> = {
  info: "border-[var(--border)] bg-[var(--surface)] text-[var(--foreground)]",
  success: "border-transparent bg-[var(--success-soft)] text-[var(--success-soft-text)]",
  error: "border-transparent bg-[var(--danger-soft)] text-[var(--danger-soft-text)]",
};

export function ToastProvider({ children }: { children: React.ReactNode }) {
  const [toasts, setToasts] = React.useState<ActiveToast[]>([]);

  React.useEffect(() => {
    const timers = new Map<string, ReturnType<typeof setTimeout>>();

    const unsubscribe = subscribeToasts((toast) => {
      setToasts((prev) => {
        const next = prev.filter((item) => item.id !== toast.id);
        return [...next.slice(-3), toast];
      });
      const duration = toast.durationMs ?? 5000;
      if (duration > 0) {
        const timer = setTimeout(() => {
          setToasts((prev) => prev.filter((item) => item.id !== toast.id));
          timers.delete(toast.id);
        }, duration);
        timers.set(toast.id, timer);
      }
    });

    return () => {
      unsubscribe();
      for (const timer of timers.values()) {
        clearTimeout(timer);
      }
      timers.clear();
    };
  }, []);

  const dismiss = (id: string) => {
    setToasts((prev) => prev.filter((t) => t.id !== id));
  };

  return (
    <ToastContext.Provider value={{ showToast: emitToast }}>
      {children}
      <div
        aria-live="polite"
        aria-atomic="false"
        className="pointer-events-none fixed right-4 bottom-4 z-50 flex w-full max-w-sm flex-col gap-2 pl-4 sm:right-6 sm:bottom-6"
      >
        {toasts.map((toast) => {
          const Icon =
            toast.variant === "success"
              ? CheckCircle2
              : toast.variant === "error"
                ? AlertCircle
                : Info;
          return (
            <div
              key={toast.id}
              role={toast.variant === "error" ? "alert" : "status"}
              className={cn(
                "pointer-events-auto flex items-start gap-3 rounded-[var(--radius-lg)] border p-3.5 shadow-[var(--shadow-md)]",
                VARIANT_STYLES[toast.variant],
              )}
            >
              <Icon className="mt-0.5 h-5 w-5 shrink-0" aria-hidden="true" />
              <div className="min-w-0 flex-1 text-sm">
                <p className="font-semibold">{toast.title}</p>
                {toast.description && (
                  <p className="mt-0.5 text-xs opacity-90">{toast.description}</p>
                )}
              </div>
              <button
                type="button"
                onClick={() => dismiss(toast.id)}
                aria-label="Dismiss notification"
                className="inline-flex h-8 w-8 shrink-0 items-center justify-center rounded-[var(--radius-sm)] opacity-80 hover:opacity-100"
              >
                <X className="h-4 w-4" aria-hidden="true" />
              </button>
            </div>
          );
        })}
      </div>
    </ToastContext.Provider>
  );
}

export function useToast() {
  return React.useContext(ToastContext);
}
