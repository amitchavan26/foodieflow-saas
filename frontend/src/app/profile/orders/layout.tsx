import type { Metadata } from "next";

export const metadata: Metadata = {
  title: "My Orders",
};

export default function ProfileOrdersLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return children;
}
