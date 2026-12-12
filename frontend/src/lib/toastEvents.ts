export type ToastVariant = "info" | "success" | "error";

export type ToastPayload = {
  id?: string;
  title: string;
  description?: string;
  variant?: ToastVariant;
  durationMs?: number;
};

type ToastListener = (toast: Required<Pick<ToastPayload, "id" | "title" | "variant">> & ToastPayload) => void;

const listeners = new Set<ToastListener>();
let seq = 0;

export function emitToast(payload: ToastPayload): void {
  if (typeof window === "undefined" && listeners.size === 0) {
    return;
  }
  seq += 1;
  const full = {
    id: payload.id ?? `toast-${seq}`,
    title: payload.title,
    description: payload.description,
    variant: payload.variant ?? ("info" as const),
    durationMs: payload.durationMs ?? 5000,
  };
  for (const listener of listeners) {
    listener(full);
  }
}

export function subscribeToasts(listener: ToastListener): () => void {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}
