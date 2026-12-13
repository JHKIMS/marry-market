"use client";

import Link from "next/link";
import { useState, useSyncExternalStore, useTransition } from "react";
import { bookingTime, type Order, type OrderAttempt, type Quote, type Reservation, type Selection, type Slot } from "../../../lib/checkout";
import { formatWon } from "../../../lib/catalog";
import { PriceSummary } from "../../components/price-summary";
import { placeOrder, requestQuote } from "../../orders/actions";
import { findSlots, placeReservation } from "../../reservations/actions";

type CheckoutAttempt = OrderAttempt & { slot?: Slot };

const errorMessages: Record<string, string> = {
  UNAUTHENTICATED: "다시 로그인해 주세요.",
  FORBIDDEN: "고객 계정으로 다시 로그인해 주세요.",
  OUT_OF_STOCK: "재고가 부족합니다. 수량을 줄이거나 나중에 다시 시도해 주세요.",
  IDEMPOTENCY_CONFLICT: "이 주문 요청을 확인할 수 없습니다. 내 주문에서 기존 결과를 확인해 주세요.",
  INVALID_REQUEST: "옵션, 수량 또는 금액을 확인해 주세요.",
  NOT_FOUND: "상품을 찾을 수 없습니다.",
};

const subscribe = () => () => {};
const emptySnapshot = () => null;

function readAttempt(key: string) {
  try {
    return sessionStorage.getItem(key);
  } catch {
    return null;
  }
}

function writeAttempt(key: string, attempt: CheckoutAttempt | null) {
  try {
    if (attempt) sessionStorage.setItem(key, JSON.stringify(attempt));
    else sessionStorage.removeItem(key);
  } catch {
    // The current page can still retry from component state.
  }
}

function parseAttempt(saved: string | null): CheckoutAttempt | null {
  try {
    return saved ? JSON.parse(saved) as CheckoutAttempt : null;
  } catch {
    return null;
  }
}

export function ProductCheckout({ productId, options, scope, initialDay }: {
  productId: number;
  options: { id: number; name: string; priceDelta: number }[];
  scope?: string;
  initialDay?: string;
}) {
  const isReservation = initialDay !== undefined;
  const purchase = isReservation ? "예약" : "주문";
  const historyHref = isReservation ? "/reservations" : "/orders";
  const storageKey = `marry-${isReservation ? "reservation" : "order"}:${scope}:${productId}`;
  const saved = useSyncExternalStore(subscribe, () => readAttempt(storageKey), emptySnapshot);
  const [attemptOverride, setAttemptOverride] = useState<CheckoutAttempt | null>();
  const attempt = attemptOverride === undefined ? parseAttempt(saved) : attemptOverride;
  const [optionIds, setOptionIds] = useState<number[]>([]);
  const [quantity, setQuantity] = useState("1");
  const [quote, setQuote] = useState<Quote | null>(null);
  const [order, setOrder] = useState<Order | Reservation | null>(null);
  const [notice, setNotice] = useState("");
  const [needsLogin, setNeedsLogin] = useState(false);
  const [pending, startTransition] = useTransition();
  const [day, setDay] = useState(initialDay ?? "");
  const [slots, setSlots] = useState<Slot[] | null>(null);
  const [slot, setSlot] = useState<Slot>();
  const shownQuote = attempt?.quote ?? quote;
  const selection: Selection = { productId, optionIds, quantity: Number(quantity) };
  const signInHref = `/customer?next=/products/${productId}`;

  function remember(next: CheckoutAttempt | null) {
    writeAttempt(storageKey, next);
    setAttemptOverride(next);
  }

  function showError(code: string, fallback: string) {
    setNeedsLogin(code === "UNAUTHENTICATED" || code === "FORBIDDEN");
    if (isReservation && code === "OUT_OF_STOCK") {
      setNotice("선택한 일정의 잔여 수량이 부족하거나 시작 시간이 지났습니다. 일정을 다시 조회해 주세요.");
    } else if (isReservation && code === "IDEMPOTENCY_CONFLICT") {
      setNotice("내 예약에서 기존 결과를 확인해 주세요.");
    } else {
      setNotice(errorMessages[code] ?? fallback);
    }
  }

  function clearQuote() {
    setQuote(null);
    setNotice("");
  }

  function loadSlots() {
    setSlots(null);
    setSlot(undefined);
    clearQuote();
    startTransition(async () => {
      try {
        const result = await findSlots(productId, day);
        if (result) {
          setSlots(result);
          return;
        }
      } catch {
        // The same date can be queried again.
      }
      setNotice("일정을 불러오지 못했습니다. 날짜를 확인하고 다시 조회해 주세요.");
    });
  }

  function fetchQuote() {
    if (!scope) return;
    startTransition(async () => {
      setQuote(null);
      setNotice("");
      try {
        const result = await requestQuote(selection, scope);
        if (result.ok) setQuote(result.data);
        else showError(result.code, "견적을 불러올 수 없습니다. 다시 시도해 주세요.");
      } catch {
        setNotice("견적을 불러올 수 없습니다. 다시 시도해 주세요.");
      }
    });
  }

  function confirm() {
    if (!scope || !shownQuote || (isReservation && !(attempt?.slot ?? slot))) return;
    const next = attempt ?? { key: crypto.randomUUID(), selection, quote: shownQuote, slot };
    const retryMessage = `${purchase} 결과를 받지 못했습니다. 같은 요청으로 ${purchase} 결과를 다시 확인해 주세요.`;
    remember(next);

    startTransition(async () => {
      setNotice("");
      try {
        const result = next.slot
          ? await placeReservation(next.selection, next.slot.id, next.quote.total, next.key, scope)
          : await placeOrder(next.selection, next.quote.total, next.key, scope);
        if (!result.ok && ["UNAVAILABLE", "UNAUTHENTICATED", "FORBIDDEN"].includes(result.code)) {
          showError(result.code, retryMessage);
          return;
        }

        remember(null);
        setQuantity(String(next.selection.quantity));
        setOptionIds(next.selection.optionIds);
        setSlot(next.slot);
        if (result.ok) {
          setOrder(result.data);
        } else if (result.code === "PRICE_CHANGED" && result.latestQuote) {
          setQuote(result.latestQuote);
          setNotice(`가격이 바뀌었습니다. 아래 최신 금액을 확인한 뒤 ${purchase}을 확정해 주세요.`);
        } else {
          setQuote(null);
          if (isReservation && result.code === "OUT_OF_STOCK") {
            setSlot(undefined);
            setSlots(null);
          }
          showError(result.code, `${purchase}을 완료할 수 없습니다. 견적을 다시 확인해 주세요.`);
        }
      } catch {
        setNotice(retryMessage);
      }
    });
  }

  if (order) {
    return (
      <section className="checkout-panel mt-8" aria-labelledby="order-complete">
        <h2 className="text-xl font-semibold" id="order-complete" role="status">{purchase}이 완료됐습니다</h2>
        <p className="mt-2">{order.priceSnapshot.productName}</p>
        <p className="break-all text-sm">{purchase} 번호 {order.id}</p>
        {"startsAt" in order && <p className="mt-2">{bookingTime(order)} (한국 시간)</p>}
        <PriceSummary quote={order.priceSnapshot} />
        <Link className="catalog-button mt-4" href={historyHref}>내 {purchase} 보기</Link>
      </section>
    );
  }

  const chosenSlot = attempt?.slot ?? (!slots ? slot : undefined);
  const chosenOptions = attempt?.selection.optionIds ?? optionIds;
  return (
    <section className="checkout-panel mt-8" aria-labelledby="checkout-title">
      <h2 className="text-xl font-semibold" id="checkout-title">{isReservation ? "일정 예약" : "배송 주문"}</h2>
      {isReservation && (
        <form className="mt-4" onSubmit={(event) => { event.preventDefault(); loadSlots(); }}>
          <fieldset disabled={pending || !!attempt} className="flex flex-wrap items-end gap-3">
            <label className="grid gap-2">
              예약 날짜 (한국 시간)
              <input
                className="checkout-input" type="date" required min={initialDay} max="9999-12-30" value={day}
                onChange={(event) => {
                  setDay(event.target.value);
                  setSlots(null);
                  setSlot(undefined);
                  clearQuote();
                }}
              />
            </label>
            <button className="catalog-button" type="submit">일정 조회</button>
          </fieldset>
        </form>
      )}
      {chosenSlot && <p className="mt-4">선택한 시간 {bookingTime(chosenSlot)} (한국 시간)</p>}
      {!attempt && slots && (
        <fieldset disabled={pending} className="mt-4 grid gap-2">
          <legend className="font-semibold">시간 선택</legend>
          {!slots.some((item) => item.available) && <p role="status">예약 가능한 시간이 없습니다. 다른 날짜를 조회해 주세요.</p>}
          {slots.map((item) => (
            <label key={item.id} className="flex items-center gap-2">
              <input
                type="radio" name="slot" disabled={!item.available} checked={slot?.id === item.id}
                onChange={() => { setSlot(item); clearQuote(); }}
              />
              <span>{bookingTime(item)} · {item.available ? `잔여 ${item.remainingQuantity}개` : "예약 불가"}</span>
            </label>
          ))}
        </fieldset>
      )}
      <form className="mt-4" onSubmit={(event) => { event.preventDefault(); fetchQuote(); }}>
        <fieldset disabled={pending || !!attempt || needsLogin || !scope} className="grid gap-4">
          {!!options.length && (
            <fieldset className="grid gap-2">
              <legend className="mb-2 font-semibold">추가 옵션</legend>
              {options.map(({ id, name, priceDelta }) => (
                <label key={id} className="flex items-center gap-2">
                  <input
                    type="checkbox"
                    checked={chosenOptions.includes(id)}
                    onChange={(event) => {
                      setOptionIds(event.target.checked ? [...optionIds, id] : optionIds.filter((value) => value !== id));
                      clearQuote();
                    }}
                  />
                  {name} <span className="catalog-muted">+{formatWon(priceDelta)}</span>
                </label>
              ))}
            </fieldset>
          )}
          <label className="grid max-w-28 gap-2">
            수량
            <input
              className="checkout-input"
              type="number" min={1} max={100} required
              value={attempt?.selection.quantity ?? quantity}
              onChange={(event) => { setQuantity(event.target.value); clearQuote(); }}
            />
          </label>
          <button type="submit" className="catalog-button justify-self-start" disabled={isReservation && !slot}>견적 확인</button>
        </fieldset>
      </form>
      {pending && <p className="mt-4" role="status">처리 중…</p>}
      {notice && <p className="mt-4" role="alert">{notice}</p>}
      {(!scope || needsLogin) && <Link className="catalog-text-link mt-2 inline-block" href={signInHref}>{needsLogin ? "고객 로그인" : "예약 로그인"}</Link>}
      {shownQuote && (
        <div className="mt-5">
          <h3 className="font-semibold">{purchase} 견적</h3>
          <PriceSummary quote={shownQuote} />
          <button className="catalog-button mt-4" type="button" disabled={pending || needsLogin} onClick={confirm}>
            {attempt ? `같은 ${purchase} 다시 확인` : `${purchase} 확정`}
          </button>
        </div>
      )}
    </section>
  );
}
