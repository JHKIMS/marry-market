"use client";

import { useActionState } from "react";
import { updatePassword, updateProfile, withdraw } from "../actions";

export function AccountForms({ username, displayName }: { username: string; displayName: string }) {
  const [profile, profileAction, saving] = useActionState(updateProfile, {});
  const [password, passwordAction, changing] = useActionState(updatePassword, {});
  const [withdrawal, withdrawalAction, withdrawing] = useActionState(withdraw, {});

  return (
    <div className="mt-6 grid max-w-md gap-8">
      <form action={profileAction} className="grid gap-3" aria-labelledby="profile-heading">
        <h2 id="profile-heading" className="text-lg font-semibold">회원정보</h2>
        <p>아이디 <strong>{username}</strong></p>
        <label className="grid gap-2">
          표시 이름
          <input key={displayName} className="checkout-input" name="displayName" autoComplete="nickname" defaultValue={displayName} maxLength={50} required />
        </label>
        {profile.error && <p role="alert">{profile.error}</p>}
        {profile.message && <p role="status">{profile.message}</p>}
        <button className="catalog-button justify-self-start" disabled={saving}>{saving ? "저장 중…" : "저장"}</button>
      </form>
      <form action={passwordAction} className="grid gap-3" aria-labelledby="password-heading">
        <h2 id="password-heading" className="text-lg font-semibold">비밀번호 변경</h2>
        <label className="grid gap-2">
          현재 비밀번호
          <input className="checkout-input" name="currentPassword" type="password" autoComplete="current-password" maxLength={72} required />
        </label>
        <label className="grid gap-2">
          새 비밀번호
          <input className="checkout-input" name="newPassword" type="password" autoComplete="new-password" minLength={8} maxLength={72} required />
        </label>
        <label className="grid gap-2">
          새 비밀번호 확인
          <input className="checkout-input" name="confirmPassword" type="password" autoComplete="new-password" minLength={8} maxLength={72} required />
        </label>
        {password.error && <p role="alert">{password.error}</p>}
        <button className="catalog-button justify-self-start" disabled={changing}>{changing ? "변경 중…" : "비밀번호 변경"}</button>
      </form>
      <details>
        <summary className="cursor-pointer font-semibold">회원 탈퇴</summary>
        <form action={withdrawalAction} className="mt-4 grid gap-3">
          <p>회원정보가 삭제되고 모든 기기에서 로그아웃됩니다. 주문·예약은 자동 취소되지 않으며 기존 주문·예약 기록과 공개 리뷰는 보존됩니다.</p>
          <label className="grid gap-2">
            현재 비밀번호
            <input className="checkout-input" name="password" type="password" autoComplete="current-password" maxLength={72} required />
          </label>
          <label className="flex items-start gap-2">
            <input className="mt-1" type="checkbox" name="confirmWithdrawal" required />
            탈퇴 내용을 확인했습니다.
          </label>
          {withdrawal.error && <p role="alert">{withdrawal.error}</p>}
          <button className="catalog-button justify-self-start" disabled={withdrawing}>{withdrawing ? "처리 중…" : "탈퇴하기"}</button>
        </form>
      </details>
    </div>
  );
}
