import Link from "next/link";
import { SignInForm } from "./sign-in-form";

export default async function CustomerPage({ searchParams }: {
  searchParams: Promise<{ next?: string | string[]; notice?: string }>;
}) {
  const { next, notice } = await searchParams;
  const returnTo = typeof next === "string" ? next : "";

  return (
    <main className="catalog-shell">
      <Link className="history-back" href="/products">상품 목록</Link>
      <section className="mx-auto mt-8 w-full max-w-md pb-8" aria-labelledby="customer-login-title">
        <h1 id="customer-login-title" className="catalog-title text-center">고객 로그인</h1>
        {notice === "password" && <p className="mt-4" role="status">비밀번호가 변경됐습니다. 새 비밀번호로 로그인해 주세요.</p>}
        {notice === "withdrawn" && <p className="mt-4" role="status">회원 탈퇴가 완료됐습니다.</p>}
        <SignInForm next={returnTo} />
      </section>
    </main>
  );
}
