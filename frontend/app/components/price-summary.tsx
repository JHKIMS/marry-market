import { formatWon } from "../../lib/catalog";
import type { Quote } from "../../lib/checkout";

export function PriceSummary({ quote }: { quote: Quote }) {
  return (
    <dl className="checkout-price">
      <div><dt>수량</dt><dd>{`${quote.quantity}개`}</dd></div>
      {quote.options.map(({ id, name, unitPriceDelta }) => (
        <div key={id}><dt>{name} (개당 추가)</dt><dd>{formatWon(unitPriceDelta)}</dd></div>
      ))}
      <div><dt>상품 금액</dt><dd>{formatWon(quote.subtotal)}</dd></div>
      <div><dt>배송비</dt><dd>{formatWon(quote.shippingFee)}</dd></div>
      <div className="checkout-total"><dt>합계</dt><dd>{formatWon(quote.total)}</dd></div>
    </dl>
  );
}
