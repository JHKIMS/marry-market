"use client";

import { useActionState } from "react";
import { signIn } from "./actions";

export function SignInForm({ next }: { next: string }) {
  const [error, action, pending] = useActionState(signIn.bind(null, next), "");

  return (
    <form action={action} className="mt-6 grid max-w-sm gap-4">
      <label className="grid gap-2">
        고객 토큰
        <input className="checkout-input" name="token" type="password" autoComplete="off" required />
      </label>
      {error && <p role="alert">{error}</p>}
      <button className="catalog-button justify-self-start" disabled={pending}>
        {pending ? "확인 중…" : "로그인"}
      </button>
    </form>
  );
}
