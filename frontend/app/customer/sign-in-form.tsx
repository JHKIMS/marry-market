"use client";

import Link from "next/link";
import { useActionState, useState } from "react";
import { signIn } from "./actions";

export function SignInForm({ next }: { next: string }) {
  const [error, action, pending] = useActionState(signIn.bind(null, next), "");
  const [showPassword, setShowPassword] = useState(false);
  const signUpHref = next ? `/customer/signup?next=${encodeURIComponent(next)}` : "/customer/signup";

  return (
    <form action={action} className="mt-8 grid gap-4">
      <label className="grid gap-2">
        아이디
        <input className="checkout-input" name="username" autoComplete="username" maxLength={32} required />
      </label>
      <div className="grid gap-2">
        <label htmlFor="customer-login-password">비밀번호</label>
        <div className="relative">
          <input
            id="customer-login-password"
            className="checkout-input w-full"
            style={{ paddingInlineEnd: "3rem" }}
            name="password"
            type={showPassword ? "text" : "password"}
            autoComplete="current-password"
            maxLength={72}
            required
          />
          <button
            type="button"
            className="absolute inset-y-0 end-0 grid w-11 place-items-center rounded text-slate-600 hover:text-[var(--store-accent)]"
            aria-label={showPassword ? "비밀번호 숨기기" : "비밀번호 표시"}
            aria-controls="customer-login-password"
            onClick={() => setShowPassword((visible) => !visible)}
          >
            <svg aria-hidden="true" width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.75" strokeLinecap="round" strokeLinejoin="round">
              {showPassword ? (
                <path d="M3 3l18 18M10.6 10.6a2 2 0 0 0 2.8 2.8M9.5 5.4A10 10 0 0 1 12 5c5.5 0 9 7 9 7a16 16 0 0 1-2.4 3.2M6.1 6.1C3.4 8.2 2 12 2 12s3.5 7 10 7c1.5 0 2.8-.4 4-1" />
              ) : (
                <>
                  <path d="M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12Z" />
                  <circle cx="12" cy="12" r="3" />
                </>
              )}
            </svg>
          </button>
        </div>
      </div>
      {error && <p role="alert">{error}</p>}
      <button className="catalog-button mt-2 w-full" type="submit" disabled={pending}>
        {pending ? "확인 중…" : "로그인"}
      </button>
      <div className="mt-2 text-center">
        <Link className="catalog-text-link text-sm" href={signUpHref}>회원가입</Link>
      </div>
    </form>
  );
}
