import type { Metadata } from "next";
import type { ReactNode } from "react";
import { StoreHeader } from "./components/store-header";
import Link from "next/link";
import "./globals.css";

export const metadata: Metadata = {
  title: "Marry Market",
  description: "웨딩 상품과 예약",
};

export default function RootLayout({ children }: Readonly<{ children: ReactNode }>) {
  return (
    <html lang="ko">
      <body>
        <StoreHeader />
        <div id="store-content" tabIndex={-1}>{children}</div>
        <footer className="store-footer">
          <div className="store-width">
            <Link href="/">Marry Market</Link>
            <span>웨딩 상품과 예약</span>
          </div>
        </footer>
      </body>
    </html>
  );
}
