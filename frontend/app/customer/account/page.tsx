import Link from "next/link";
import { redirect } from "next/navigation";
import { customerRequest } from "../../../lib/customer-api";
import { signOut } from "../actions";
import { AccountForms } from "./account-forms";

type Profile = { username: string; displayName: string };

export default async function AccountPage() {
  const result = await customerRequest<Profile>("/api/customers/me");
  if (!result.ok && result.code === "UNAUTHENTICATED") redirect("/customer?next=/customer/account");

  return (
    <main className="catalog-shell">
      <h1 className="catalog-title">내 계정</h1>
      {!result.ok ? (
        <p className="mt-4" role="status">
          {result.code === "CUSTOMER_ACCOUNT_NOT_FOUND"
            ? "테스트 계정으로 로그인했습니다. 회원정보 수정과 탈퇴는 직접 가입한 계정에서 사용할 수 있습니다."
            : "회원정보를 불러오지 못했습니다. 잠시 후 다시 시도해 주세요."}
        </p>
      ) : (
        <AccountForms username={result.data.username} displayName={result.data.displayName} />
      )}
      <nav className="mt-8 flex flex-wrap items-center gap-4" aria-label="계정 메뉴">
        <Link className="catalog-text-link" href="/orders">내 주문</Link>
        <Link className="catalog-text-link" href="/reservations">내 예약</Link>
        <form action={signOut}><button className="catalog-text-link">로그아웃</button></form>
      </nav>
    </main>
  );
}
