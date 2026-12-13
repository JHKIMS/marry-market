import Link from "next/link";
import { SignInForm } from "./sign-in-form";

export default async function CustomerPage({ searchParams }: {
  searchParams: Promise<{ next?: string | string[] }>;
}) {
  const { next } = await searchParams;

  return (
    <main className="catalog-shell">
      <Link className="catalog-text-link" href="/products">상품 목록</Link>
      <h1 className="catalog-title">고객 로그인</h1>
      <p className="mt-4">개발·데모에서 발급받은 고객 토큰을 입력해 주세요.</p>
      <SignInForm next={typeof next === "string" ? next : "/orders"} />
    </main>
  );
}
