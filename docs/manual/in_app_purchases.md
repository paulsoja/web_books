# One-time book purchases

Only non-consumable, permanent book access is supported. Product IDs in API responses identify books bundled with the app. Store IDs can differ across iOS and Android.

## Current integration status

Apple Sandbox mode uses the App Store Server Library to verify signed StoreKit transactions. It checks the account token before granting book access. The development fixture mode is available for API tests. Production Apple verification and refund handling are pending.

Android uses Google Play verification when configured. Set `GOOGLE_PLAY_ALLOW_TEST_PURCHASES=true`
to accept Google-verified license tester purchases even in production. The default is false.
At startup and hourly the backend checks the last 30 days via the Voided Purchases API.
Only voided Android production payments lose access. Other valid purchases for the same
book, including tester and iOS purchases, keep access. Android refreshes its per-account
offline cache from the server even when Google Play cannot return prices.

Apple mock mode uses no external store requests. Google Play uses a server-only service account JSON key and short-lived OAuth tokens.

## Endpoints

All purchase endpoints use the existing JWT bearer authentication; the JWT subject determines the user.

Android: `GET /purchases/android/account` and `POST /purchases/android` are documented in [Android setup](android_purchases.md).

`GET /purchases/ios/account` returns `appAccountToken` (UUID) and `billingEnabled`.

`POST /purchases/ios`

```json
{"signedTransaction":"dev-book-1-transaction-1"}
```

Success (200):

```json
{"productId":1,"granted":true}
```

The request accepts only the proof. Separate client user, product, transaction, status or price fields are rejected by the existing strict JSON configuration.

`GET /me/entitlements`

```json
{"products":[1]}
```

An account without access receives `{"products":[]}`. The result is the same regardless of the client's platform.

The former `POST /books/{id}/purchase` is removed (404). Historical `user_purchases` records remain, but are not copied to entitlements or used to authorize access, per the requested migration policy.

Existing lesson/homework endpoints retain their existing authorization behavior; this change adds purchase state and does not introduce content paywall checks on those endpoints.

## Development setup

Use a separate development database: mock grants are persisted, just like purchases.

1. Start the backend normally so Flyway applies the purchase migrations.
2. Add an explicit server-owned product mapping for a book bundled with the app (adjust 1 to your product ID):

```sql
INSERT INTO store_product_mappings (platform, store_product_id, product_id)
VALUES ('IOS', 'dev.book.1.ios', 1);
-- Android mapping to the same book (use the actual Play Console product ID):
INSERT INTO store_product_mappings (platform, store_product_id, product_id)
VALUES ('ANDROID', 'dev.book.1.android', 1);
```

3. Set environment variables and restart:

```powershell
$env:APP_ENV = 'development'
$env:PURCHASE_VERIFICATION_MODE = 'mock'
$env:APPLE_BUNDLE_ID = 'dev.books.app'
$env:APPLE_MOCK_FIXTURES_FILE = 'C:\work\backend\web_books\docs\examples\apple-purchase-fixtures.json'
.\gradlew.bat run
```

4. Authenticate as a test user and submit the opaque fixture key shown above. It can only be claimed by one backend account. Repeating it as that account succeeds. Use another server fixture with a distinct transaction ID for another test purchase.

Fixture content is server-owned; clients cannot fabricate transactions by encoding JSON as JWS. Do not expose a fixture editing endpoint. The sample token is intentionally public for local testing.

Defaults: `PURCHASE_VERIFICATION_MODE=disabled` returns 503 for iOS submissions while entitlement retrieval continues working. Android is controlled independently by `GOOGLE_PLAY_ENABLED`. Mock mode requires `APP_ENV=development` or `test`, the bundle ID and a nonempty fixture file. Only Sandbox fixtures are accepted in configured mock mode. A production environment with mock mode fails startup. No default catalog entries or automatic book grants are installed.

## Apple Sandbox on an iPhone

Set these variables on the pre-release backend. Sandbox purchases grant persistent
access in the configured database, including after a change of verification mode.

```dotenv
APP_ENV=test
PURCHASE_VERIFICATION_MODE=sandbox
APPLE_BUNDLE_ID=com.books.spasinnya
APPLE_ROOT_CERTIFICATE_FILE=/app/AppleRootCA-G3.cer
```

The Docker image includes Apple Root CA G3 from [Apple PKI](https://www.apple.com/certificateauthority/).
Flyway V12 and V13 map three App Store non-consumables to the same access IDs as Android.

| Product ID | Access ID |
| --- | --- |
| `mentorship_1_uk` | 20 |
| `mentorship_1_en` | 10 |
| `mentorship_0_uk` | 21 |

Create all three products and a Sandbox tester in App Store Connect. Leave
`BOOKS_SANDBOX_API_HOST` unset for the default backend. For another host set
`BOOKS_SANDBOX_API_HOST` to the test backend hostname in the Run scheme environment
and set StoreKit Configuration to None. Sign in to the app with a test backend
account and to StoreKit with the Sandbox Apple Account. Buy each book separately
and check that only the selected book gains access. Reinstall or use Restore Purchases in Settings to check
recovery. Choose `Books.storekit` in the Run scheme to exercise the StoreKit
product and payment sheet locally against the same test setup. Local transactions
are signed by Xcode and the Sandbox backend rejects them, so unlocking the book
requires a separate run with StoreKit Configuration set to None.

## Persistence and errors

- `store_product_mappings`: allow-list of store IDs to shared book IDs.
- `purchases`: verified transaction records, unique by `(platform, store_transaction_id)`.
- `entitlements`: authoritative access, unique by `(user_id, product_id)`.
- Purchase and entitlement inserts share one Exposed database transaction. Uniqueness constraints handle concurrency; failures roll back both writes.
- Same transaction/same account: idempotent 200. Different account: 409, without a new grant.
- Repeat transactions retain their original domain mapping even if the catalog changes.
- User deletion is restricted when purchase records exist, preserving transaction ownership against reassignment.
- Store environment is recorded. Test and production databases must stay separate.
- Revoked, non-purchased ownership, subscription and consumable proofs are rejected. Refund notifications/revocation synchronization are outside this implementation.

Expected errors retain the project's `ErrorResponse` envelope (`reason`, `statusCode`):

| HTTP | reason |
| --- | --- |
| 400 | INVALID_PROOF, WRONG_APPLICATION, UNSUPPORTED_STORE, UNSUPPORTED_ENVIRONMENT |
| 401 | Existing authentication errors |
| 409 | TRANSACTION_ALREADY_CLAIMED |
| 422 | UNKNOWN_PRODUCT |
| 503 | VERIFICATION_UNAVAILABLE |

Malformed JSON uses the existing bad-request envelope. Unexpected database/infrastructure exceptions follow existing 500 handling.

## Validation

Run `.\gradlew.bat test`. Tests use H2 in PostgreSQL mode and exercise purchases after the V11 catalog removal. They cover JWT isolation, duplicate and concurrent transactions, rollback, product mappings, Google HTTP contracts and acknowledgement retries. They do not validate real Apple signatures or contact live stores. PostgreSQL deployment/Flyway execution still needs verification in the target environment. `PURCHASE_VERIFICATION_MODE` controls iOS only; `GOOGLE_PLAY_ENABLED` independently controls Android.
