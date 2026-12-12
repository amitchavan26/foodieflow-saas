import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import RazorpayCheckout, {
  type PaymentDetails,
  type RazorpaySuccessResponse,
} from "@/components/RazorpayCheckout";
import * as api from "@/lib/api";

const DETAILS: PaymentDetails = {
  orderId: "ord-123",
  razorpayOrderId: "order_rzp_123",
  amount: 25000,
  currency: "INR",
  keyId: "rzp_test_key",
  name: "Pizza Paradise",
  description: "Order #ord-123",
};

describe("RazorpayCheckout", () => {
  const originalRazorpay = (window as Window & { Razorpay?: unknown }).Razorpay;

  beforeEach(() => {
    vi.restoreAllMocks();
  });

  afterEach(() => {
    (window as Window & { Razorpay?: unknown }).Razorpay = originalRazorpay;
  });

  it("calls verify-payment with signature on Razorpay success and shows confirming state", async () => {
    const user = userEvent.setup();
    const logSpy = vi.spyOn(console, "log").mockImplementation(() => {});
    const onSuccess = vi.fn();

    let capturedHandler: ((res: RazorpaySuccessResponse) => Promise<void> | void) | null = null;
    class MockRazorpay {
      constructor(opts: { handler: (res: RazorpaySuccessResponse) => Promise<void> | void }) {
        capturedHandler = opts.handler;
      }
      open() {}
      on() {}
    }
    (window as Window & { Razorpay?: unknown }).Razorpay = MockRazorpay;

    let resolveVerify!: (value: api.OrderHistory) => void;
    const verifySpy = vi.spyOn(api, "verifyOrderPayment").mockImplementation(
      () =>
        new Promise((resolve) => {
          resolveVerify = resolve;
        }),
    );

    render(<RazorpayCheckout paymentDetails={DETAILS} onSuccess={onSuccess} />);

    await user.click(screen.getByRole("button", { name: /Pay/ }));
    expect(capturedHandler).not.toBeNull();

    const handlerPromise = capturedHandler!({
      razorpay_payment_id: "pay_999",
      razorpay_order_id: "order_rzp_123",
      razorpay_signature: "sig_secret_value",
    });

    expect(await screen.findByText("Confirming payment...")).toBeInTheDocument();
    expect(verifySpy).toHaveBeenCalledWith("ord-123", {
      razorpayPaymentId: "pay_999",
      razorpaySignature: "sig_secret_value",
    });

    resolveVerify({
      id: "ord-123",
      status: "PAID",
      totalInCents: 25000,
      deliveryAddress: "123 Pune Rd",
      createdAt: "2026-12-12T05:00:00Z",
      items: [],
    });
    await handlerPromise;

    await waitFor(() => expect(onSuccess).toHaveBeenCalledTimes(1));
    expect(logSpy).not.toHaveBeenCalled();
  });

  it("handles modal dismiss with Payment not completed and allows cancel & reorder", async () => {
    const user = userEvent.setup();
    const onOrderCancelled = vi.fn();
    let capturedDismiss: (() => void) | null = null;

    class MockRazorpay {
      constructor(opts: { modal: { ondismiss: () => void } }) {
        capturedDismiss = opts.modal.ondismiss;
      }
      open() {
        capturedDismiss?.();
      }
      on() {}
    }
    (window as Window & { Razorpay?: unknown }).Razorpay = MockRazorpay;

    const cancelSpy = vi.spyOn(api, "cancelMyOrder").mockResolvedValue({
      id: "ord-123",
      status: "CANCELLED",
      totalInCents: 25000,
      deliveryAddress: "123 Pune Rd",
      createdAt: "2026-12-12T05:00:00Z",
      items: [],
    });

    render(
      <RazorpayCheckout
        paymentDetails={DETAILS}
        onSuccess={vi.fn()}
        onOrderCancelled={onOrderCancelled}
      />,
    );

    await user.click(screen.getByRole("button", { name: /Pay/ }));
    expect(await screen.findByText("Payment not completed")).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: /Cancel & reorder/i }));
    await waitFor(() =>
      expect(cancelSpy).toHaveBeenCalledWith(
        "ord-123",
        "Customer cancelled incomplete payment",
      ),
    );
    expect(onOrderCancelled).toHaveBeenCalledTimes(1);
  });
});
