import http from "k6/http";
import { check } from "k6";
import { Counter } from "k6/metrics";

const cacheHits = new Counter("cache_hits");
const cacheReads = new Counter("cache_reads");

export const options = {
  vus: Number(__ENV.VUS || 10),
  duration: __ENV.DURATION || "60s",
  summaryTrendStats: ["avg", "p(95)", "p(99)"],
  thresholds: { http_req_failed: ["rate<0.01"], checks: ["rate==1"] },
};

export default function () {
  const id = Number(__ENV.FIRST_ID) + (__ITER % 20);
  const requests = [
    ["GET", `${__ENV.API_URL}/api/categories`, null, { tags: { name: "categories" } }],
    ["GET", `${__ENV.API_URL}/api/products/${id}`, null, { tags: { name: "product" } }],
    ["GET", `${__ENV.API_URL}/api/products/${id}/reviews?size=5`, null, { tags: { name: "reviews" } }],
  ];
  for (const response of http.batch(requests)) {
    check(response, { "returns HTTP 200": (res) => res.status === 200 });
    const result = response.headers["X-Marry-Cache"];
    if (result === "HIT" || result === "MISS") {
      cacheReads.add(1);
      if (result === "HIT") cacheHits.add(1);
    }
  }
}
