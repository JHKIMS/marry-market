"use client";

import { useActionState } from "react";
import { register } from "../actions";

export function RegistrationForm({ next }: { next: string }) {
  const [error, action, pending] = useActionState(register.bind(null, next), "");

  return (
    <form action={action} className="mt-8 grid gap-4">
      <label className="grid gap-2">
        아이디
        <input className="checkout-input" name="username" autoComplete="username" pattern="[A-Za-z0-9_]{4,32}" required />
        <span className="text-sm">영문, 숫자, 밑줄 4~32자</span>
      </label>
      <label className="grid gap-2">
        표시 이름
        <input className="checkout-input" name="displayName" autoComplete="nickname" maxLength={50} required />
      </label>
      <label className="grid gap-2">
        비밀번호
        <input className="checkout-input" name="password" type="password" autoComplete="new-password" minLength={8} maxLength={72} required />
      </label>
      <label className="grid gap-2">
        비밀번호 확인
        <input className="checkout-input" name="confirmPassword" type="password" autoComplete="new-password" minLength={8} maxLength={72} required />
      </label>
      {error && <p role="alert">{error}</p>}
      <button className="catalog-button mt-2 w-full" type="submit" disabled={pending}>
        {pending ? "가입 중…" : "가입하기"}
      </button>
    </form>
  );
}
