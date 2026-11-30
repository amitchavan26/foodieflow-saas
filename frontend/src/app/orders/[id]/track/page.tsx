"use client";

import { useEffect, useState, useRef } from "react";
import { useParams, useRouter } from "next/navigation";
import {
  CheckCircle,
  Clock,
  Bike,
  ChefHat,
  Loader2,
  AlertCircle,
  RefreshCw,
} from "lucide-react";
import { fetchOrder } from "@/lib/api";
import { getToken } from "@/lib/auth";

const STATUS_STEPS = [
  { status: "PENDING_PAYMENT", label: "Waiting for payment", icon: Clock },
  { status: "PAID", label: "Payment confirmed", icon: CheckCircle },
  { status: "PREPARING", label: "Preparing your food", icon: ChefHat },
  { status: "READY", label: "Ready for pickup", icon: ChefHat },
  { status: "OUT_FOR_DELIVERY", label: "Out for delivery", icon: Bike },
  { status: "DELIVERED", label: "Delivered", icon: CheckCircle },
];

// Reconnection settings
const MAX_RECONNECT_ATTEMPTS = 5;
const BASE_RECONNECT_DELAY_MS = 1000;

export default function TrackOrderPage() {
  const params = useParams();
  const router = useRouter();
  const orderId = params.id as string;

  const [currentStatus, setCurrentStatus] = useState("PENDING_PAYMENT");
  const [statusMessage, setStatusMessage] = useState("Loading order...");
  const [error, setError] = useState("");
  const [reconnectAttempts, setReconnectAttempts] = useState(0);
  const [isReconnecting, setIsReconnecting] = useState(false);

  // Use refs to track connection state
  const cancelledRef = useRef(false);
  const readerRef = useRef<ReadableStreamDefaultReader<Uint8Array> | null>(
    null,
  );
  const reconnectTimeoutRef = useRef<NodeJS.Timeout | null>(null);

  useEffect(() => {
    const token = getToken();
    if (!token) {
      router.push("/login");
      return;
    }

    const connect = async () => {
      if (cancelledRef.current) return;
      try {
        const order = await fetchOrder(orderId);
        if (cancelledRef.current) return;
        setCurrentStatus(order.status);
        setStatusMessage("Waiting for live updates...");
        setError("");
        setReconnectAttempts(0);
        setIsReconnecting(false);
      } catch (err) {
        if (!cancelledRef.current) {
          setError(err instanceof Error ? err.message : "Failed to load order");
        }
        return;
      }

      // Use Next.js API proxy for SSE tracking
      const trackUrl = `/api/orders/${orderId}/track`;
      try {
        const response = await fetch(trackUrl, {
          credentials: "include",
        });

        if (!response.ok || !response.body) {
          throw new Error("Failed to establish SSE connection");
        }

        readerRef.current = response.body.getReader();
        const decoder = new TextDecoder();
        let buffer = "";

        while (!cancelledRef.current) {
          const { done, value } = await readerRef.current.read();
          if (done) break;

          buffer += decoder.decode(value, { stream: true });
          const lines = buffer.split("\n");
          buffer = lines.pop() || "";

          for (const line of lines) {
            if (line.startsWith("event:")) {
              // Handle heartbeat events
              if (line === "event: heartbeat") continue;
              continue;
            }
            if (line.startsWith("data:")) {
              try {
                const data = JSON.parse(line.slice(5).trim());
                if (data.status) setCurrentStatus(data.status);
                if (data.message) setStatusMessage(data.message);
                // Reset reconnect attempts on successful message
                setReconnectAttempts(0);
              } catch {
                // Ignore parse errors
              }
            }
          }
        }
      } catch (err) {
        if (!cancelledRef.current) {
          handleConnectionError();
        }
      }
    };
    connect();

    return () => {
      cancelledRef.current = true;
      if (readerRef.current) {
        readerRef.current.cancel();
      }
      if (reconnectTimeoutRef.current) {
        clearTimeout(reconnectTimeoutRef.current);
      }
    };
  }, [orderId, router]);

  const handleConnectionError = () => {
    if (cancelledRef.current) return;

    const newAttempts = reconnectAttempts + 1;
    setReconnectAttempts(newAttempts);

    if (newAttempts <= MAX_RECONNECT_ATTEMPTS) {
      setIsReconnecting(true);
      setStatusMessage(
        `Reconnecting... (${newAttempts}/${MAX_RECONNECT_ATTEMPTS})`,
      );

      // Exponential backoff
      const delay = BASE_RECONNECT_DELAY_MS * Math.pow(2, newAttempts - 1);
      reconnectTimeoutRef.current = setTimeout(() => {
        if (!cancelledRef.current) {
          // Reset reader and try again
          if (readerRef.current) {
            readerRef.current.cancel();
          }
          // Force re-render to trigger effect
          setCurrentStatus(currentStatus);
        }
      }, delay);
    } else {
      setStatusMessage("Live updates paused. Refresh to reconnect.");
      setError("Connection lost. Please refresh to reconnect.");
    }
  };

  const getStatusIndex = (status: string) => {
    if (status === "PENDING_ACCEPTANCE" || status === "ACCEPTED") {
      return STATUS_STEPS.findIndex((s) => s.status === "PAID");
    }
    return STATUS_STEPS.findIndex((s) => s.status === status);
  };
  const currentIndex = getStatusIndex(currentStatus);

  return (
    <main className="min-h-screen bg-gray-50 p-6">
      <div className="mx-auto max-w-2xl">
        <button
          onClick={() => router.push("/profile/orders")}
          className="mb-6 text-sm text-gray-600 hover:text-gray-900"
        >
          ← Back to orders
        </button>

        <div className="rounded-xl bg-white p-8 shadow-sm">
          <h1 className="mb-2 text-2xl font-bold text-gray-900">
            Order Tracking
          </h1>
          <p className="mb-8 text-sm text-gray-500">Order ID: {orderId}</p>

          {error && (
            <div className="mb-4 flex items-center rounded-md bg-red-50 p-4 text-red-700">
              <AlertCircle className="mr-2 h-5 w-5" />
              {error}
            </div>
          )}

          <div className="space-y-8">
            <div className="flex items-center gap-3 rounded-lg bg-orange-50 p-4 text-orange-800">
              <Loader2
                className={`h-5 w-5 ${currentIndex >= STATUS_STEPS.length - 1 ? "hidden" : "animate-spin"}`}
              />
              <span className="font-medium">{statusMessage}</span>
              {isReconnecting && <RefreshCw className="h-4 w-4 animate-spin" />}
            </div>

            <div className="relative">
              {STATUS_STEPS.map((step, index) => {
                const Icon = step.icon;
                const isActive = index <= currentIndex;
                const isCurrent = index === currentIndex;
                return (
                  <div
                    key={step.status}
                    className="relative flex items-start pb-8 last:pb-0"
                  >
                    {index < STATUS_STEPS.length - 1 && (
                      <div
                        className={`absolute left-[15px] top-8 h-full w-0.5 ${isActive ? "bg-orange-500" : "bg-gray-200"}`}
                      />
                    )}
                    <div
                      className={`relative z-10 flex h-8 w-8 items-center justify-center rounded-full border-2 ${
                        isActive
                          ? "border-orange-500 bg-orange-500 text-white"
                          : "border-gray-300 bg-white text-gray-400"
                      }`}
                    >
                      <Icon className="h-4 w-4" />
                    </div>

                    <div className="ml-4 flex-1 pt-1">
                      <p
                        className={`font-semibold ${isActive ? "text-gray-900" : "text-gray-400"}`}
                      >
                        {step.label}
                      </p>
                      {isCurrent && (
                        <p className="mt-1 text-sm text-orange-600">
                          {statusMessage}
                        </p>
                      )}
                    </div>
                  </div>
                );
              })}
            </div>
          </div>
        </div>
      </div>
    </main>
  );
}
