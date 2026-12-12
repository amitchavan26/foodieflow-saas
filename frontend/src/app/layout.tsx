import type { Metadata } from "next";
import { Suspense } from "react";
import "./globals.css";
import { CartProvider } from "@/context/CartContext";
import { ToastProvider } from "@/components/ui/toast";
import Navbar from "@/components/Navbar";

export const metadata: Metadata = {
  title: {
    default: "FoodieFlow | Food delivery, done right",
    template: "%s | FoodieFlow",
  },
  description:
    "Discover nearby restaurants, order your favorite meals, pay securely with Razorpay, and track every step live.",
};

export default function RootLayout({
  children,
}: Readonly<{ children: React.ReactNode }>) {
  return (
    <html lang="en">
      <body className="min-h-screen bg-[var(--background)] text-[var(--foreground)] antialiased">
        <ToastProvider>
          <CartProvider>
            <Suspense
              fallback={
                <header className="sticky top-0 z-40 h-16 border-b border-[var(--border-subtle)] bg-[var(--surface)]/95" />
              }
            >
              <Navbar />
            </Suspense>
            {children}
          </CartProvider>
        </ToastProvider>
      </body>
    </html>
  );
}
