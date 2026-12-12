"use client";

import { useEffect, useRef, useState } from "react";
import { AlertCircle, RefreshCw, XCircle } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Spinner } from "@/components/ui/spinner";
import { ApiError, cancelMyOrder, verifyOrderPayment } from "@/lib/api";
import { formatINR } from "@/lib/format";

export type RazorpaySuccessResponse = {
  razorpay_payment_id: string;
  razorpay_order_id?: string;
  razorpay_signature: string;
};

type RazorpayInstance = {
  open: () => void;
  on?: (event: string, handler: () => void) => void;
};

type RazorpayOptions = {
  key: string;
  amount: number;
  currency: string;
  name: string;
  description: string;
  order_id: string;
  handler: (response: RazorpaySuccessResponse) => void | Promise<void>;
  prefill?: { name?: string; email?: string };
  theme: { color: string };
  modal: { ondismiss: () => void };
};

type WindowWithRazorpay = Window & {
  Razorpay?: new (options: RazorpayOptions) => RazorpayInstance;
};

export type PaymentDetails = {
  razorpayOrderId: string;
  amount: number;
  currency: string;
  keyId: string;
  name: string;
  description: string;
  orderId: string;
};

export default function RazorpayCheckout({
  paymentDetails,
  prefill,
  onSuccess,
  onOrderCancelled,
}: {
  paymentDetails: PaymentDetails;
  prefill?: { name?: string; email?: string };
  onSuccess: () => void;
  onOrderCancelled?: () => void;
}) {
  const [phase, setPhase] = useState<
    "ready" | "opening" | "confirming" | "incomplete" | "cancelled"
  >("ready");
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [cancelling, setCancelling] = useState(false);
  const [isScriptLoaded, setIsScriptLoaded] = useState<boolean>(() =>
    typeof window !== "undefined" && Boolean((window as WindowWithRazorpay).Razorpay),
  );
  const handledPaymentRef = useRef(false);

  useEffect(() => {
    if (typeof window === "undefined") return;
    if ((window as WindowWithRazorpay).Razorpay) {
      return;
    }

    const existing = document.querySelector<HTMLScriptElement>(
      'script[src="https://checkout.razorpay.com/v1/checkout.js"]',
    );
    if (existing) {
      const onLoad = () => setIsScriptLoaded(true);
      existing.addEventListener("load", onLoad);
      return () => existing.removeEventListener("load", onLoad);
    }

    const script = document.createElement("script");
    script.src = "https://checkout.razorpay.com/v1/checkout.js";
    script.async = true;
    script.onload = () => setIsScriptLoaded(true);
    script.onerror = () =>
      setErrorMessage("Could not load payment gateway. Please try again.");
    document.body.appendChild(script);
  }, []);

  const handlePayment = () => {
    const RazorpayCtor = (window as WindowWithRazorpay).Razorpay;
    if (!RazorpayCtor) {
      setErrorMessage("Payment gateway is still loading. Please try again.");
      return;
    }

    handledPaymentRef.current = false;
    setPhase("opening");
    setErrorMessage(null);

    const options: RazorpayOptions = {
      key: paymentDetails.keyId,
      amount: paymentDetails.amount,
      currency: paymentDetails.currency,
      name: paymentDetails.name,
      description: paymentDetails.description,
      order_id: paymentDetails.razorpayOrderId,
      handler: async (response: RazorpaySuccessResponse) => {
        handledPaymentRef.current = true;
        setPhase("confirming");
        setErrorMessage(null);
        try {
          await verifyOrderPayment(paymentDetails.orderId, {
            razorpayPaymentId: response.razorpay_payment_id,
            razorpaySignature: response.razorpay_signature,
          });
          onSuccess();
        } catch (err) {
          setPhase("incomplete");
          const message =
            err instanceof ApiError && err.status === 400
              ? err.message
              : "We could not confirm your payment right away. You can retry payment or cancel this pending order.";
          setErrorMessage(message);
        }
      },
      prefill: {
        name: prefill?.name || undefined,
        email: prefill?.email || undefined,
      },
      theme: {
        color: "#c2410c",
      },
      modal: {
        ondismiss: () => {
          if (handledPaymentRef.current) return;
          setPhase("incomplete");
          setErrorMessage(
            "Checkout was closed before payment finished. Your order is saved as pending payment.",
          );
        },
      },
    };

    const instance = new RazorpayCtor(options);
    instance.on?.("payment.failed", () => {
      if (handledPaymentRef.current) return;
      handledPaymentRef.current = true;
      setPhase("incomplete");
      setErrorMessage(
        "The payment attempt did not succeed. You can try paying again or cancel the pending order.",
      );
    });
    instance.open();
  };

  const handleCancelAndReorder = async () => {
    setCancelling(true);
    setErrorMessage(null);
    try {
      await cancelMyOrder(paymentDetails.orderId, "Customer cancelled incomplete payment");
      setPhase("cancelled");
      onOrderCancelled?.();
    } catch (err) {
      setErrorMessage(
        err instanceof Error ? err.message : "Could not cancel pending order.",
      );
    } finally {
      setCancelling(false);
    }
  };

  if (phase === "confirming") {
    return (
      <div
        role="status"
        aria-live="polite"
        className="flex flex-col items-center gap-3 rounded-[var(--radius-lg)] border border-[var(--border-subtle)] bg-[var(--surface-muted)] p-5 text-center"
      >
        <Spinner label="Confirming payment" />
        <p className="text-sm font-semibold text-[var(--foreground)]">
          Confirming payment...
        </p>
        <p className="text-xs text-[var(--muted)]">
          Please wait while we verify your transaction with our server.
        </p>
      </div>
    );
  }

  return (
    <div className="space-y-4">
      <div className="rounded-[var(--radius-md)] border border-[var(--border-subtle)] bg-[var(--accent-soft)] p-3.5 text-xs text-[var(--accent-soft-text)]">
        <p className="font-semibold">Razorpay Test Mode</p>
        <p className="mt-1">
          Order total: <span className="font-semibold">{formatINR(paymentDetails.amount)}</span>
        </p>
      </div>

      {phase === "incomplete" && (
        <div
          role="alert"
          className="space-y-3 rounded-[var(--radius-md)] border border-[var(--danger)]/30 bg-[var(--danger-soft)] p-3.5 text-sm text-[var(--danger-soft-text)]"
        >
          <div className="flex items-start gap-2">
            <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
            <div>
              <p className="font-semibold">Payment not completed</p>
              <p className="mt-0.5 text-xs">
                {errorMessage ?? "Your payment was not completed."}
              </p>
            </div>
          </div>
          <div className="flex flex-col gap-2 sm:flex-row">
            <Button
              variant="primary"
              size="sm"
              className="flex-1"
              onClick={handlePayment}
              disabled={!isScriptLoaded}
            >
              <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" />
              Try again
            </Button>
            <Button
              variant="outline"
              size="sm"
              className="flex-1"
              isLoading={cancelling}
              onClick={() => void handleCancelAndReorder()}
            >
              <XCircle className="h-3.5 w-3.5" aria-hidden="true" />
              Cancel &amp; reorder
            </Button>
          </div>
        </div>
      )}

      {errorMessage && phase !== "incomplete" && (
        <div
          role="alert"
          className="flex items-start gap-2 rounded-[var(--radius-md)] bg-[var(--danger-soft)] p-3 text-xs font-medium text-[var(--danger-soft-text)]"
        >
          <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
          <span>{errorMessage}</span>
        </div>
      )}

      {phase !== "incomplete" && (
        <Button
          onClick={handlePayment}
          variant="primary"
          isLoading={phase === "opening" || !isScriptLoaded}
          className="w-full"
          disabled={!isScriptLoaded || phase === "opening"}
        >
          {phase === "opening"
            ? "Opening Razorpay..."
            : !isScriptLoaded
              ? "Loading payment gateway..."
              : `Pay ${formatINR(paymentDetails.amount)} with Razorpay`}
        </Button>
      )}
    </div>
  );
}
