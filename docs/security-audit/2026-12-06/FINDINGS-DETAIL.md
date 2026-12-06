# FINDINGS-DETAIL — mamaShop security audit run-1（commit f11c053）

只收 confirmed 且嚴重度 medium 以上的紀錄。原文保留英文以免轉述失真。

## [MEDIUM] Any self-registered customer can hold all inventory indefinitely with unpaid cash-on-delivery orders

`fingerprint: order-service-createOrder-unbounded-cod-stock-reservation`

POST /api/orders deducts stock when the order is created. Cash-on-delivery (COD) is the default payment method when paymentMethod is omitted. COD orders start in PENDING_CONFIRM. They have no payment step, no expiry job, and no per-customer limit on open orders or reserved quantity. Anyone can register (POST /api/auth/register is permitAll and there is no email verification). One account can fetch a fresh checkout token and submit an order of up to 99 units for each of up to 50 products, then repeat. This continues until the conditional stock UPDATE fails for every ON_SALE product. Other customers then get INSUFFICIENT_STOCK or see the products as sold out. The stock stays held until the family cancels each fake order by hand, and the attacker can repeat with new accounts. Only ONLINE orders publish OrderAwaitingPaymentEvent, which schedules the 30-minute auto-cancel. Nothing in the source cancels PENDING_CONFIRM orders on a timer. A peer hunter also noted that each order sends an 'order created' email to the unverified registered address. That side effect was not validated here and is not part of this record's claimed impact.

**Root cause**：OrderService.createOrder makes the stock deduction final for COD orders (PENDING_CONFIRM). It does not limit outstanding unconfirmed reservations per user and does not schedule their release. Only ONLINE orders publish OrderAwaitingPaymentEvent. The only quantity limits are per request: 50 lines, and 99 units per merged product.

**Intended behavior**：Stock held by unconfirmed or unpaid orders should be limited per customer (for example, a maximum number of open PENDING_* orders or units per user) or released automatically after a set time, or both. One low-trust account should not be able to deny inventory to every other customer.

**Trace（由入口到影響點）**

1. `entrypoint` — `backend/src/main/java/com/mamashop/security/SecurityConfig.java:44` (SecurityConfig URL rules)：POST /api/auth/register is permitAll, so anyone can obtain a Role.USER account. All other customer APIs only require authentication.
2. `propagation` — `backend/src/main/java/com/mamashop/order/controller/OrderController.java:71` (OrderController.create)：An authenticated customer submits a CreateOrderRequest. The checkout-token endpoint at line 59 issues a new token on every call.
3. `propagation` — `backend/src/main/java/com/mamashop/order/service/OrderSubmissionService.java:56` (OrderSubmissionService.submit)：The idempotency token only deduplicates a single checkout. A new token is claimed and createOrder runs every time.
4. `propagation` — `backend/src/main/java/com/mamashop/order/dto/CreateOrderRequest.java:71` (CreateOrderRequest compact constructor)：A null paymentMethod defaults to COD.
5. `propagation` — `backend/src/main/java/com/mamashop/order/service/OrderService.java:133` (OrderService.createOrder)：orderStockService.deduct runs the conditional stock decrement. Before it, there is no count of the user's open orders or reserved units.
6. `sink` — `backend/src/main/java/com/mamashop/order/service/OrderService.java:184` (OrderService.createOrder)：COD orders are created as PENDING_CONFIRM. The expiry event at line 194 is published only when online is true, so COD reservations never release automatically.

**Evidence**

- `backend/src/main/java/com/mamashop/product/repository/ProductRepository.java:78` — decreaseStock is a conditional UPDATE: stock = stock - :quantity WHERE status = ON_SALE AND stock >= :quantity. A reservation succeeds while any stock remains, regardless of who holds the existing reservations.
- `backend/src/main/java/com/mamashop/order/service/OrderService.java:192` — if (online) publishEvent(OrderAwaitingPaymentEvent). No equivalent release exists for COD orders, and grep finds no scheduler or listener that acts on PENDING_CONFIRM.
- `backend/src/main/java/com/mamashop/order/service/OrderService.java:69` — MAX_QUANTITY_PER_PRODUCT = 99 applies per order only. There is no limit per user or on open orders.
- `backend/src/main/java/com/mamashop/order/dto/CreateOrderRequest.java:29` — @Size(max = 50) on items: a per-request limit only.
- `docs/NOTES.md:1666` — The owner records that registration and other APIs have no rate limit. A rate limit would not stop this anyway, because a few requests are enough.

**Conditions**

- `authentication_level`：The attacker needs a customer account, which anyone can get through open self-registration with no email verification.
- `data_state`：Products are ON_SALE with finite stock, and at least one shipping method is enabled. COD is always available because it is the default payment method.

**Reproduction**（attacker: A registered dummy customer with a valid JWT.）

```
POST /api/orders/checkout-token -> token T
POST /api/orders  Idempotency-Key: T  {"items":[{"productId":1,"quantity":99}],"shippingMethod":"HOME_DELIVERY","recipientName":"Dummy","recipientPhone":"0912345678","shippingAddress":"dummy"}
```

1. Fetch a new checkout token, then submit a COD order for 99 units of each ON_SALE product (up to 50 lines per order). Repeat with a new token until the stock decrement fails.
2. Every product now has stock 0 for all other customers. The orders stay PENDING_CONFIRM until someone cancels them by hand.
3. Bounded local reproduction: OrderService and the real OrderStockService, with decreaseStock's SQL predicate modelled in Mockito. Command: sbx.sh scratch backend -- mvn -o -q test -Dtest=CodStockHoardingTest.

**Observed result**：v04 re-ran the test in the sandbox. One customer id (42) created three COD orders of 99 units each. Stock went 297 -> 198 -> 99 -> 0, and every order had status PENDING_CONFIRM. OrderAwaitingPaymentEvent, the only automatic release mechanism, was never published.

**Severity**：likelihood medium（The attack needs only a free self-registered account and a few ordinary API calls. There is no race condition or timing requirement.）；impact medium（Sales stop shop-wide (every product shows sold out) until staff cancel each fake order by hand, and the attacker can repeat with new accounts. No money is lost and no data is disclosed. Staff can see PENDING_CONFIRM orders on the dashboard, which helps recovery.）

**Confidence**：high — The source path is complete and short. decreaseStock's JPQL predicate is explicit. Grep finds no code path that releases PENDING_CONFIRM. The Mockito reproduction was re-run independently. The decrement itself was modelled rather than executed against PostgreSQL, but its WHERE clause is plain in the source.

**Remediation**：In createOrder, limit open reservations per customer: count the user's PENDING_PAYMENT and PENDING_CONFIRM orders (or the units they reserve) and reject the request above a small limit. Optionally, auto-cancel unconfirmed COD orders after a configurable period, using the existing delayed-message timeout infrastructure. Add a regression test showing that one user's (N+1)th open order is rejected.

`backend/src/main/java/com/mamashop/order/service/OrderService.java`

```java
// in createOrder, before orderStockService.deduct(quantities)
long open = orderRepository.countByUserIdAndStatusIn(userId,
        EnumSet.of(OrderStatus.PENDING_PAYMENT, OrderStatus.PENDING_CONFIRM));
if (open >= MAX_OPEN_ORDERS_PER_USER) { // e.g. 3
    throw new BusinessException(ErrorCode.TOO_MANY_OPEN_ORDERS);
}
```

`backend/src/main/java/com/mamashop/order/repository/OrderRepository.java`

```java
long countByUserIdAndStatusIn(Long userId, Collection<OrderStatus> statuses);
```

