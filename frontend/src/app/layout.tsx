import type { Metadata } from "next";
import { Suspense } from "react";
import "./globals.css";
import { CartProvider } from "@/context/CartContext";
import Navbar from "@/components/Navbar";

export const metadata: Metadata = {
  title: "FoodieFlow | Food delivery, done right",
  description:
    "Discover nearby restaurants, order your favorite meals, and pay securely with Razorpay.",
};

export default function RootLayout({
  children,
}: Readonly<{ children: React.ReactNode }>) {
  return (
    <html lang="en">
      <body className="bg-gray-50 text-gray-900 antialiased">
        <CartProvider>
          <Suspense
            fallback={
              <header className="sticky top-0 z-40 h-[61px] border-b border-gray-200 bg-white/95" />
            }
          >
            <Navbar />
          </Suspense>
          {children}
        </CartProvider>
      </body>
    </html>
  );
}