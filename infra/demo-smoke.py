"""Run against the isolated instance started by infra/demo.sh."""
import json
import sys
import time
import uuid
from datetime import datetime, timedelta
from pathlib import Path
from urllib.error import HTTPError
from urllib.request import Request, urlopen
from zoneinfo import ZoneInfo

state = Path(sys.argv[1])
api = (state / "api.url").read_text().strip()
web = (state / "frontend.url").read_text().strip()
customer = (state / "customer.token").read_text().strip()
admin = (state / "admin.token").read_text().strip()


def call(path, status=200, token=None, method="GET", data=None, key=None):
    headers = {"Accept": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    if data is not None:
        headers["Content-Type"] = "application/json"
    if key:
        headers["Idempotency-Key"] = key
    request = Request(api + path, json.dumps(data).encode() if data is not None else None, headers, method=method)
    try:
        response = urlopen(request, timeout=4)
    except HTTPError as error:
        response = error
    with response:
        assert response.status == status, (path, response.status, status)
        return json.load(response), response.headers


with urlopen(web, timeout=4) as response:
    assert response.status == 200
with urlopen(api + "/swagger-ui/index.html", timeout=4) as response:
    assert response.status == 200
products, _ = call("/api/products")
shipping = next(product["id"] for product in products["items"] if product["type"] == "SHIPPING")
reservation = next(product["id"] for product in products["items"] if product["type"] == "RESERVATION")
call("/actuator/metrics/http.server.requests", 401)
call("/actuator/metrics/http.server.requests", 403, customer)
detail = f"/api/products/{shipping}"
assert call(detail)[1]["X-Marry-Cache"] in ("HIT", "MISS")
assert call(detail)[1]["X-Marry-Cache"] == "HIT"


def confirm(product_id, path, slot_id=None):
    data = {"productId": product_id, "quantity": 1}
    quote, _ = call("/api/quotes", token=customer, method="POST", data=data)
    payload = data | {"confirmedTotal": quote["total"]}
    if slot_id is not None:
        payload["slotId"] = slot_id
    return call(path, 201, customer, "POST", payload, str(uuid.uuid4()))[0]


before = call(detail)[0]["shipping"]["remainingQuantity"]
order = confirm(shipping, "/api/orders")
updated, headers = call(detail)
assert headers["X-Marry-Cache"] == "MISS"
assert updated["shipping"]["remainingQuantity"] == before - 1
assert any(item["id"] == order["id"] for item in call("/api/orders", token=customer)[0]["items"])
assert any(item["id"] == order["id"] for item in call("/api/admin/orders", token=admin)[0]["items"])
review_path = detail + "/reviews"
mine = call(review_path + "/mine", token=customer)[0]
if mine["review"]:
    request = Request(api + "/api/reviews/" + mine["review"]["id"], headers={"Authorization": "Bearer " + customer}, method="DELETE")
    with urlopen(request, timeout=4) as response:
        assert response.status == 204
summary = call(review_path)[0]["summary"]
assert call(review_path)[1]["X-Marry-Cache"] == "HIT"
call(review_path, 201, customer, "POST", {"rating": 4, "content": "로컬 데모 스모크 리뷰"})
reviews, headers = call(review_path)
assert headers["X-Marry-Cache"] == "MISS"
assert reviews["summary"]["reviewCount"] == summary["reviewCount"] + 1

today = datetime.now(ZoneInfo("Asia/Seoul")).date()
start = today + timedelta(days=3)
end = start + timedelta(days=1)
slot_path = f"/api/products/{reservation}/slots?from={start}&to={end}"
slot = next(slot for slot in call(slot_path)[0] if slot["available"])
booking = confirm(reservation, "/api/reservations", slot["id"])
assert any(item["id"] == booking["id"] for item in call("/api/reservations", token=customer)[0]["items"])
cancelled, _ = call(f"/api/reservations/{booking['id']}/cancel", token=customer, method="POST")
assert cancelled["status"] == "CANCELLED"
assert next(item for item in call(slot_path)[0] if item["id"] == slot["id"])["remainingQuantity"] == slot["remainingQuantity"]

supplement_path = detail + "/supplement"
mode = state / "mock" / "mode"
assert call(supplement_path)[0]["status"] == "AVAILABLE"
try:
    mode.write_text("delay\n")
    started = time.monotonic()
    assert call(supplement_path)[0]["status"] == "UNAVAILABLE"
    assert time.monotonic() - started < 0.9
    mode.write_text("error\n")
    for _ in range(4):
        assert call(supplement_path)[0]["status"] == "UNAVAILABLE"
    assert call(detail)[0]["id"] == shipping
    assert call("/actuator/metrics/marry.supplement.transitions?tag=state:open", token=admin)[0]["measurements"][0]["value"] >= 1
    for result in ("timeout", "error", "open"):
        assert call(f"/actuator/metrics/marry.supplement.requests?tag=result:{result}", token=admin)[0]["measurements"][0]["value"] >= 1
finally:
    mode.write_text("ok\n")
time.sleep(5.2)
assert call(supplement_path)[0]["status"] == "AVAILABLE"
assert call("/actuator/metrics/marry.supplement.transitions?tag=state:closed", token=admin)[0]["measurements"][0]["value"] >= 1
assert call("/actuator/metrics/marry.cache.requests?tag=result:hit", token=admin)[0]["measurements"][0]["value"] >= 1
print("PASS: demo HTTP, shipping, reservation/cancel, review cache, optional timeout/error/open/recovery, admin metrics")
