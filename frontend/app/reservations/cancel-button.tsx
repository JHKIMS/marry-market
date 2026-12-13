"use client";

import Link from "next/link";
import { useState, useTransition } from "react";
import { cancelReservation } from "./actions";

export function CancelButton({ id, scope }: { id: string; scope: string }) {
  const [confirming, setConfirming] = useState(false);
  const [error, setError] = useState("");
  const [needsLogin, setNeedsLogin] = useState(false);
  const [pending, startTransition] = useTransition();

  function cancel() {
    startTransition(async () => {
      setError("");
      try {
        const result = await cancelReservation(id, scope);
        if (result.ok) {
          setConfirming(false);
        } else if (result.code === "CANCEL_WINDOW_CLOSED") {
          setConfirming(false);
          setError("예약 시작까지 24시간 이하로 남아 취소할 수 없습니다.");
        } else if (["UNAUTHENTICATED", "FORBIDDEN"].includes(result.code)) {
          setNeedsLogin(true);
          setError("예약한 고객 계정으로 다시 로그인해 주세요.");
        } else {
          setError("취소 결과를 확인하지 못했습니다. 다시 시도해 주세요.");
        }
      } catch {
        setError("취소 결과를 확인하지 못했습니다. 다시 시도해 주세요.");
      }
    });
  }

  return (
    <div className="mt-4">
      {confirming ? (
        <>
          <p>이 예약을 취소할까요?</p>
          <div className="mt-2 flex flex-wrap gap-3">
            <button className="catalog-button" type="button" disabled={pending || needsLogin} onClick={cancel}>
              {pending ? "취소 처리 중…" : "취소 확정"}
            </button>
            <button className="catalog-text-link" type="button" disabled={pending} onClick={() => setConfirming(false)}>
              예약 유지
            </button>
          </div>
        </>
      ) : (
        <button className="catalog-text-link" type="button" onClick={() => setConfirming(true)}>예약 취소</button>
      )}
      {error && <p className="mt-2" role="alert">{error}</p>}
      {needsLogin && <Link className="catalog-text-link" href="/customer?next=/reservations">고객 로그인</Link>}
    </div>
  );
}
