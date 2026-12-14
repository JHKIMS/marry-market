import Link from "next/link";
import { RegistrationForm } from "./registration-form";

export default async function SignUpPage({ searchParams }: {
  searchParams: Promise<{ next?: string | string[] }>;
}) {
  const { next } = await searchParams;
  const returnTo = typeof next === "string" ? next : "";

  return (
    <main className="catalog-shell">
      <Link className="history-back" href={returnTo ? `/customer?next=${encodeURIComponent(returnTo)}` : "/customer"}>
        고객 로그인
      </Link>
      <section className="mx-auto mt-8 w-full max-w-md pb-8" aria-labelledby="customer-signup-title">
        <h1 id="customer-signup-title" className="catalog-title text-center">회원가입</h1>
        <RegistrationForm next={returnTo} />
      </section>
    </main>
  );
}
