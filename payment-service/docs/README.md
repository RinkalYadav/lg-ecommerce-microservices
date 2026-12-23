# Sprint 8 implementation handoff — LG-151–LG-158

Status: **implementation candidate; local build, automated runtime and sandbox acceptance pending**. Baseline recovered Sprint 7 commit 9da440c; user confirmed merge PR #26 (bea7f9c). PR #25 was closed, not merged. No Sprint 8 merge or provider transaction has occurred.

| Jira | Scope delivered |
|---|---|
| LG-151 | Standalone Boot/Cloud module, config, port 8086, Eureka, Gateway, health |
| LG-152 | Payment, refund, operation, event, history tables; monetary constraints and locks |
| LG-153 | Authoritative payability check, create intent, active-order guard, scoped idempotency |
| LG-154 | Razorpay Test Mode adapter, local checkout fixture, disabled-by-default real provider |
| LG-155 | Stored-order HMAC check, API-based capture validation, scoped history/detail |
| LG-156 | Capture and settlement separated; trusted Order confirmation, late refund intent, cart cleanup |
| LG-157 | Raw webhook HMAC, durable event ACK, dedup and recovery |
| LG-158 | Admin/automatic refund intent, committed balance, authoritative provider reconciliation |

Verified in authoring environment: Java syntax parse, patch checks against recovered baseline, XML parse, ZIP integrity. Maven unavailable; wrapper could not fetch distribution. No claims of compiled classes, passing Maven tests, MySQL tests, provider payment/refund, or production readiness. Local test scope and remaining limitations documented separately.

Important conservative decisions: no automatic re-POST following uncertain provider mutation, no reuse of unresolved order guard, no automatic inventory reversal on refund. Unresolved receipts without matching provider records and conflicting/external provider events require operator review. Partial stock confirmation uses existing Order recovery and cannot be marked complete until every reservation is confirmed. No new stock compensation policy for partially confirmed orders.
