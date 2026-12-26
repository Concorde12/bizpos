# BizPOS - Business Management & POS System (Java)

> Full system documentation (architecture, technology stack, database, API, hosting checklist): see [SYSTEM_DOCUMENTATION.md](SYSTEM_DOCUMENTATION.md).

A complete, secure POS and business management system for a shop that sells
miscellaneous products and services.

- **Backend:** Java 17, Spring Boot 3.3, Maven, PostgreSQL (plain JDBC with `JdbcTemplate`)
- **Frontend:** fast, responsive HTML + CSS + vanilla JavaScript, served by the same Spring Boot app from `public/`
- **Architecture:** strict MVC layers - `controller/`, `service/`, `repository/` (models), `security/` (middleware), `dto/`, `public/` (views + components)

> The earlier Node.js/Express version was replaced. `schema.sql` and the `public/` frontend are unchanged, so the REST API and screens are the same.

---

## 1. Folder structure

```
job/
├── pom.xml                          # Maven build (Spring Boot 3.3.5, Java 17)
├── mvnw, mvnw.cmd, .mvn/            # Maven Wrapper (no Maven install needed)
├── .env.example                     # Environment variable template
├── schema.sql                       # PostgreSQL schema + one bootstrap Admin (starts empty, no sample data)
├── src/
│   ├── main/
│   │   ├── java/com/bizpos/
│   │   │   ├── BizPosApplication.java
│   │   │   ├── config/
│   │   │   │   ├── AppProperties.java      # typed app settings + startup validation
│   │   │   │   ├── DataSourceConfig.java   # HikariCP pool from env
│   │   │   │   └── WebConfig.java          # registers AuthInterceptor on /api/**
│   │   │   ├── controller/                 # thin HTTP layer
│   │   │   │   ├── AuthController.java
│   │   │   │   ├── UserController.java     # @AdminOnly
│   │   │   │   ├── ProductController.java
│   │   │   │   ├── TransactionController.java
│   │   │   │   ├── ReportController.java
│   │   │   │   ├── AuditController.java    # @AdminOnly, read-only
│   │   │   │   └── MetaController.java     # /api/config, /api/health
│   │   │   ├── service/                    # business logic
│   │   │   │   ├── AuthService.java
│   │   │   │   ├── UserService.java        # approvals / rejections
│   │   │   │   ├── ProductService.java     # inventory, prices, stock adjustments
│   │   │   │   ├── TransactionService.java # sale, purchase, expense, refund, void
│   │   │   │   ├── ReportService.java      # P&L, cash flow, CSV, shift summary
│   │   │   │   ├── AuditService.java       # immutable audit writes
│   │   │   │   └── Serializers.java        # role-aware output (strips cost data for Staff)
│   │   │   ├── repository/                 # SQL only, parameterized queries
│   │   │   │   ├── UserRepository.java
│   │   │   │   ├── ProductRepository.java
│   │   │   │   ├── TransactionRepository.java
│   │   │   │   ├── AuditRepository.java
│   │   │   │   └── ReportRepository.java
│   │   │   ├── model/                      # row records (UserRow, ProductRow, ...)
│   │   │   ├── dto/                        # validated request records (snake_case JSON)
│   │   │   ├── security/                   # "middleware"
│   │   │   │   ├── AuthInterceptor.java    # JWT cookie + ACTIVE check + @AdminOnly
│   │   │   │   ├── AdminOnly.java
│   │   │   │   ├── JwtService.java
│   │   │   │   ├── Cookies.java            # HttpOnly, SameSite=Strict cookies
│   │   │   │   ├── CsrfFilter.java         # double-submit cookie CSRF
│   │   │   │   ├── RateLimitFilter.java    # login / register / API limits
│   │   │   │   ├── HeadersFilter.java      # CSP, nosniff, no-referrer
│   │   │   │   └── FilterErrors.java
│   │   │   ├── exception/
│   │   │   │   └── GlobalExceptionHandler.java
│   │   │   └── util/                       # ApiException, Money, DateRange, CsvWriter, Maps, Web
│   │   └── resources/application.properties
│   └── test/java/com/bizpos/
│       └── PosFlowIntegrationTest.java     # full end-to-end test on an embedded PostgreSQL
└── public/                                 # views and components
    ├── index.html                # Login
    ├── register.html             # Register (status PENDING)
    ├── pending.html              # "Waiting for Admin Approval"
    ├── admin.html                # Admin dashboard
    ├── staff.html                # Staff quick-entry POS
    ├── css/styles.css
    └── js/
        ├── ui.js                 # shared UI helpers (escaping, modals, toasts, print, light/dark theme)
        ├── i18n.js               # English / Kinyarwanda / French translations + language switch
        ├── api.js                # fetch wrapper + CSRF token
        ├── pos.js                # Point-of-Sale component (Admin + Staff)
        ├── expense.js            # expense form component
        ├── auth.js               # login / register / pending screens
        ├── admin.js              # Admin shell + overview
        ├── admin-users.js        # approvals
        ├── admin-products.js     # inventory
        ├── admin-transactions.js # ledger, refund, void, purchases
        ├── admin-reports.js      # reports, CSV + PDF export, print
        ├── admin-categories.js   # product categories
        ├── admin-settings.js     # business settings
        ├── admin-audit.js        # audit log viewer
        └── staff.js              # Staff dashboard
```

---

## 2. Setup

### Requirements
- Java 17 or newer (JDK)
- PostgreSQL 13 or newer (local, or a free-tier cloud database such as Neon or Supabase)
- No Maven install needed - use the included Maven Wrapper (`mvnw`)

> **Windows users:** for the exact PostgreSQL install steps, `psql` commands, a `.env` example and common fixes, see [POSTGRES_WINDOWS_SETUP.md](POSTGRES_WINDOWS_SETUP.md).

### Steps

```bash
# 1. Create the database (example with local psql)
createdb bizpos

# 2. Configure environment
cp .env.example .env
#    Edit .env: set DATABASE_URL (or the PostgreSQL values) and JWT_SECRET
#    Create a secret:  openssl rand -hex 48   (or any 32+ random characters)

# 3. Create tables + seed the default Admin
#    Run schema.sql against your database, for example:
psql "$DATABASE_URL" -f schema.sql
#    (or paste schema.sql into your database provider's SQL editor)

# 4. Build
./mvnw clean package            # Windows: mvnw.cmd clean package

# 5. Start
java -jar target/bizpos-1.0.0.jar
#    or: ./mvnw spring-boot:run
```

Open **http://127.0.0.1:8080**

### Open the project in IntelliJ IDEA

> Before the first run, set up PostgreSQL on Windows with [POSTGRES_WINDOWS_SETUP.md](POSTGRES_WINDOWS_SETUP.md). It has a `.env` example and the exact `psql` commands.

1. Start IntelliJ IDEA and click **Open** (not New Project).
2. Select the project folder `job` (the folder that contains `pom.xml`). IDEA detects the Maven project. If it asks, click **Load Maven Project** / **Trust Project**.
3. Check the JDK: **File > Project Structure > Project > SDK** must be Java 17 (or newer), and **Language level** is 17. IDEA normally sets this from `pom.xml`.
4. Create the `.env` file in the project folder (copy `.env.example`) and set `DATABASE_URL`, `PGUSER`, `PGPASSWORD` and `JWT_SECRET`.
5. Run `schema.sql` once against your database (psql, pgAdmin, or your provider's SQL editor).
6. Press **Run** and choose the shared configuration **BizPOS Application** (it is in the `.run/` folder). It runs `com.bizpos.BizPosApplication` with working directory = project folder and `PORT=8080`.
   - If IDEA shows the module as unknown, open **Run > Edit Configurations > BizPOS Application** and pick the `bizpos` module.
   - You can also right-click `src/main/java/com/bizpos/BizPosApplication.java` and click **Run 'BizPosApplication.main()'**.
7. Open http://127.0.0.1:8080 in your browser.

**Working directory is important.** The app serves the frontend from `public/` and reads `.env` from the folder where it starts. Keep the working directory on the project folder (the run configuration already sets this).

To run the end-to-end test in IDEA, open `src/test/java/com/bizpos/PosFlowIntegrationTest.java` and click the green play button next to the class. It starts its own embedded PostgreSQL; you do not need a database for it. The first run downloads PostgreSQL test binaries from Maven Central.

Useful IntelliJ views for this project:
- **Maven** tool window (right side): run `clean`, `package`, `test`.
- **Database** tool window: connect to your PostgreSQL to browse the tables (optional).

### Default Admin account (from `schema.sql`)

| Email | Password |
|-------|----------|
| `admin@example.com` | `Admin@12345` |

`schema.sql` starts **empty**: there are no sample products, sales, staff accounts or categories (only the bootstrap Admin above and one default category `General`). The Admin enters the business name, contact details, products and categories in the app.

**Change this password right after the first sign in** (the **Password** button in the top bar).

> `schema.sql` DROPS and recreates the BizPOS tables. Do not run it on a database with real data.
> On cloud hosts that require SSL, set `DB_SSL=true`.

### First steps in the app
1. Sign in as the Admin.
2. Open **Products & Services** and add your products (stocked) and services/misc items.
3. Ask each worker to register at `/register.html`.
4. Open **Approvals** and approve each account as **Staff** or **Admin**.
5. Staff sign in and use the quick-sale POS.

---

## 3. Roles and permissions (2 roles only)

| Action | Admin | Staff |
|--------|:-----:|:-----:|
| Register (new account is `PENDING`, no role) | yes | yes |
| Approve / reject accounts and assign role | yes | no |
| Record sales (POS) | yes | yes |
| Override a unit price during a sale | yes | no |
| Log basic expenses | yes | yes |
| Record stock purchases (updates stock + unit cost) | yes | no |
| Add / edit / deactivate products, adjust stock | yes | no |
| Refund a sale, void a transaction | yes | no |
| Full financial reports (COGS, profit, margins), CSV, print | yes | no |
| Audit log | yes | no |
| Own daily shift summary | yes | yes |
| See `purchase_price`, supplier, `unit_cost_snapshot`, COGS, profit | yes | **never** |
| See all transactions | yes | own today only |

### Registration and approval flow
- `POST /api/auth/register` saves the user with `status = 'PENDING'` and `role = NULL`.
- A pending user cannot sign in: login returns `403 ACCOUNT_PENDING`. Any API call with a pending or rejected account returns `403 Forbidden` from `AuthInterceptor`.
- Only an `Admin` can call `PATCH /api/users/:id/approve { "role": "Admin" | "Staff", "job_title"?, "permissions"? }`, `PATCH /api/users/:id/reject`, or `PATCH /api/users/:id` (edit job title, role and RBAC permissions).
- **RBAC:** the `Admin` role always has every permission. Each `Staff` account has a stored list of permissions from `src/main/java/com/bizpos/security/Permissions.java` (`sales.create`, `products.view`, `expenses.create`, `shift.view`, ...). The API checks them with `@RequirePermission`.
- **Categories and settings:** `Admin` manages product categories (`/api/categories`) and business settings (`/api/settings`: name, address, phone, email, currency, timezone, receipt footer, low-stock default) from the Admin dashboard.
- An Admin cannot approve, reject, or change their own account (`403 SELF_ACTION_FORBIDDEN`).
- The database enforces: an `ACTIVE` account must have a role (`CHECK` constraint).

### Information-flow security
`Serializers.java` builds the API response per role:
- **Staff** product objects have no `purchase_price`, no `supplier`, no margin, no stock value.
- **Staff** transaction objects have no `unit_cost_snapshot`, no `total_cost`, no `profit`.
- Staff cannot send `unit_price` on a sale (server answers `403 PRICE_OVERRIDE_FORBIDDEN`).
- Staff `GET /api/transactions` always returns only their own rows for today.
- Staff `GET /api/reports/summary` and `/api/reports/export` -> `403 FORBIDDEN`.
- Staff shift summary (`GET /api/reports/my-shift`) contains only the staff member's own daily totals and no cost data.

---

## 4. Inventory and miscellaneous items

`products` fields: `sku_or_id`, `name`, `category`, `is_misc`, `purchase_price`, `selling_price`, `current_stock`, `min_stock_threshold`, `supplier`, `is_active`.

- **Stocked item** (`is_misc = false`): stock is tracked and low-stock alerts fire when `current_stock <= min_stock_threshold`.
- **Service / misc item** (`is_misc = true`): stock is not tracked (always available). Cost still counts in COGS when it is sold.
- **PURCHASE**: stock goes up. Unit cost becomes a weighted average: `(old_stock * old_cost + qty * unit_cost) / (old_stock + qty)`. For misc items, the latest cost becomes the unit cost.
- **SALE**: stock goes down; each sale row stores `unit_cost_snapshot`, so later cost changes never rewrite old profit.
- **REFUND**: stock goes back up for tracked items.
- **VOID** (Admin): SALE -> stock returns; REFUND/PURCHASE -> stock is reduced (blocked if that would make stock negative); EXPENSE -> ledger only. A sale with refunds must have its refunds resolved first.
- **Deactivate** is a soft delete: the item becomes inactive, all history stays.
- Stock can only change through purchases, sales, refunds, voids, or the Admin **Stock adjustment** action (which requires a reason and writes an audit row).

---

## 5. Unified transaction ledger

Every movement of money is one row in `transactions`:
`id, group_id, created_at, type (SALE|PURCHASE|EXPENSE|REFUND), category, item_or_service_name, quantity, unit_price, unit_cost_snapshot, total_amount, payment_method (Cash|Mobile Money|Bank/Card), reference_note, created_by, product_id, refund_of_id, is_voided, voided_by, voided_at, void_reason`.

- A multi-item sale writes one row per item, all sharing a `group_id` (the printed receipt number).
- Every sale/purchase/expense/refund runs in **one Spring `@Transactional` method**: stock update, ledger row, and audit row commit or roll back together on the same JDBC connection.
- Rows are **never hard-deleted**. **Void** (Admin only, reason required) sets `is_voided`, `voided_by`, `voided_at`, `void_reason`. A DB `CHECK` constraint makes it impossible to void without a reason.

---

## 6. Financial calculations

All report queries ignore voided rows and filter by date in `APP_TIMEZONE`.

| Metric | Formula |
|--------|---------|
| Total Revenue | Sales - Refunds |
| COGS | cost of sold items - cost of refunded items |
| Gross Profit | Total Revenue - COGS |
| Gross Margin % | Gross Profit / Total Revenue x 100 |
| Total Operating Expenses | sum of EXPENSE rows |
| Net Profit / Loss | Gross Profit - Operating Expenses |
| Net Cash Flow | Sales - (Purchases + Expenses + Refunds) |
| Money Out | Purchases + Expenses + Refunds |

Periods: **weekly** (Monday to Sunday), **monthly**, **yearly**, **custom date range**.
Breakdowns: by category, by payment method, daily totals (table + bar chart).
Exports: CSV (`transactions`, `summary`, `category`, `payment`, `daily`), **PDF report** (`GET /api/reports/pdf?period=...&lang=en|rw|fr`), and printable report / printable receipt.

---

## 6b. Languages, theme and overview cards

- **Three languages:** English, Kinyarwanda and French. Use the language selector in the top bar (or on the sign-in pages). The choice is saved in the browser and the page reloads in the new language. `public/js/i18n.js` holds the dictionary; English is the source text. The PDF report also accepts `lang=en|rw|fr`.
- **Light and dark mode:** use the theme button in the top bar (or on the sign-in pages). The choice is saved in the browser. Colours are CSS variables in `public/css/styles.css`.
- **Overview cards:** each card on the Admin Overview is a button. Click it (or press Enter/Space) to open a detail window: revenue shows sales/refunds and the payment/category split, gross profit shows COGS and margin by category, expenses lists the period's expense records, net profit shows its components, and net cash flow shows money in/out.
- **PDF report:** Admin **Reports** has a **Download PDF** button. The PDF uses the same numbers as the screen report and the CSV (business name, period, summary, by category, by payment method, daily totals).

Note: stock purchases are an asset (inventory), so they reduce **cash flow**, not profit. COGS reaches profit when the item is sold.

---

## 7. Security

- **Passwords:** BCrypt hashing (`BCRYPT_ROUNDS`, default 10). Password hashes never leave the database.
- **Sessions:** JWT (HS256) in an `HttpOnly`, `SameSite=Strict` cookie (`Secure` when `COOKIE_SECURE=true`). `AuthInterceptor` reloads the user from the database on every request, so role and status are always current.
- **CSRF:** double-submit cookie (`csrf_token`) + required `X-CSRF-Token` header on every POST/PUT/PATCH/DELETE. Fetch `GET /api/auth/csrf` first.
- **SQL injection:** every query uses `?` placeholders bound through `JdbcTemplate`. Dynamic column names come from a fixed whitelist, never from input.
- **XSS:** strict CSP (`script-src 'self'`, `style-src 'self'`, no inline scripts). All dynamic text in the frontend passes through `App.esc()`.
- **Input validation:** Jakarta Bean Validation on every request DTO (422 with field messages); service-level checks as well.
- **Rate limiting:** login 10 failed tries / 15 min / IP, register 5 / hour / IP, all API 600 / 15 min / IP (`RateLimitFilter`, in memory).
- **Headers:** `HeadersFilter` sets CSP, `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer`, `Permissions-Policy`. API responses use `Cache-Control: no-store`.
- **Errors:** `GlobalExceptionHandler` never leaks stack traces or database internals.
- **Audit log:** `audit_logs` records logins (success, failed, blocked), logout, registration, approval/rejection, password changes, product create/update/deactivate, price changes, stock adjustments, sales, purchases, expenses, refunds and voids. A PostgreSQL trigger blocks `UPDATE`, `DELETE` and `TRUNCATE`, so rows cannot be changed, even by a bug in the app.

> `audit_logs.created_at` is the `timestamp` field of the audit record (the same naming as `transactions.created_at`).

### Production checklist
- Set a strong 32+ character `JWT_SECRET`, `COOKIE_SECURE=true` (HTTPS), `FORWARD_HEADERS_STRATEGY=framework` behind a proxy, and `DB_SSL=true` when your database provider needs SSL.
- The default currency is `RWF` (shown as `FRW`) and the default timezone is `Africa/Kigali`. An Admin can change both on the **Settings** page. `APP_TIMEZONE` and `CURRENCY` are only the initial defaults.
- Change the seeded Admin password.

---

## 8. API overview

All routes are under `/api`. JSON in, JSON out (snake_case fields). Errors look like `{ "error": { "message", "code", "details?" } }`.

### Auth
| Method | Path | Who | Notes |
|--------|------|-----|-------|
| GET | `/auth/csrf` | public | sets `csrf_token` cookie, returns `{ csrfToken }` |
| POST | `/auth/register` | public | `{ full_name, email, password }` -> PENDING user |
| POST | `/auth/login` | public | `{ email, password }` -> sets auth cookie; 403 for PENDING/REJECTED |
| POST | `/auth/logout` | signed in | clears cookie |
| GET | `/auth/me` | signed in | current user |
| POST | `/auth/change-password` | signed in | `{ current_password, new_password }` |

### Users (Admin only)
| Method | Path | Notes |
|--------|------|-------|
| GET | `/users?status=PENDING` | list accounts (`PENDING`, `ACTIVE`, `REJECTED`, or all) |
| PATCH | `/users/:id/approve` | `{ role: "Admin" \| "Staff" }` |
| PATCH | `/users/:id/reject` | `{ reason? }` |

### Products
| Method | Path | Who | Notes |
|--------|------|-----|-------|
| GET | `/products?search=&category=&low_stock=true&include_inactive=true` | Admin, Staff | staff view has no cost/supplier |
| GET | `/products/:id` | Admin, Staff | |
| POST | `/products` | Admin | create item |
| PUT | `/products/:id` | Admin | edit fields; price changes are audited; stock is not changed here |
| PATCH | `/products/:id/stock` | Admin | `{ new_stock, reason }` |
| DELETE | `/products/:id` | Admin | soft delete (deactivate) |

### Transactions
| Method | Path | Who | Notes |
|--------|------|-----|-------|
| GET | `/transactions?type=&payment_method=&status=active\|voided&from=&to=&search=&page=&limit=` | Admin (all), Staff (own, today) | ledger |
| GET | `/transactions/:id` | Admin, own rows for Staff | |
| POST | `/transactions/sale` | Admin, Staff | `{ items: [{ product_id, quantity, unit_price? (Admin only) }], payment_method, reference_note? }` -> receipt + low-stock alerts |
| POST | `/transactions/expense` | Admin, Staff | `{ category, description, total_amount, payment_method, reference_note? }` |
| POST | `/transactions/purchase` | Admin | `{ product_id, quantity, unit_cost, payment_method, reference_note? }` |
| POST | `/transactions/refund` | Admin | `{ transaction_id, quantity, reason? }` |
| POST | `/transactions/:id/void` | Admin | `{ reason }` (required, 3 to 500 characters) |

### Reports
| Method | Path | Who | Notes |
|--------|------|-----|-------|
| GET | `/reports/summary?period=weekly\|monthly\|yearly\|custom&date=YYYY-MM-DD&from=&to=` | Admin | summary + by category + by payment method + daily |
| GET | `/reports/export?...&type=transactions\|summary\|category\|payment\|daily` | Admin | CSV download |
| GET | `/reports/pdf?period=...&date=&from=&to=&lang=en\|rw\|fr` | Admin | PDF download (OpenPDF) |
| GET | `/reports/my-shift` | Admin, Staff | own daily shift summary (staff view has no cost data) |

### Audit and meta
| Method | Path | Who | Notes |
|--------|------|-----|-------|
| GET | `/audit-logs?from=&to=&action=&user_id=&page=&limit=` | Admin | read-only |
| GET | `/config` | public | business name, contact details, currency, timezone, receipt footer |
| GET/PUT | `/settings` | Admin | all business settings |
| GET | `/categories` | signed in | product categories |
| POST/PUT/DELETE | `/categories[/:id]` | Admin | add, edit, deactivate/restore categories |
| GET | `/health` | public | app + database status |

---

## 9. Tests

```bash
./mvnw test
```

`PosFlowIntegrationTest` starts a real embedded PostgreSQL 16, applies `schema.sql`, boots the app on a random port, and runs the full business flow over HTTP: CSRF, registration, pending login 403, Admin approval and self-approval block, Staff data hiding (no cost, supplier, profit), weighted average cost on purchase, sale, staff price override block, insufficient stock block, expense, shift summary, report maths before and after refunds/voids, CSV export, price + stock audits, soft delete, rejection, audit actions, and the database-level audit immutability trigger (UPDATE/DELETE/TRUNCATE all fail).

Note: the test needs the `embedded-postgres-binaries-windows-amd64` dependency (already in `pom.xml`) on Windows. On Linux or macOS the default binaries are used automatically.

---

## 10. Hosting and deployment

The build now packages the frontend into the jar (`public/` is copied to
`classpath:/static/`), so `target/bizpos-1.0.0.jar` runs alone from any folder.

### Option A: Vercel (Docker container + Neon PostgreSQL)

`Dockerfile.vercel` is ready in the project root. Vercel runs it as a
container and sends traffic to port 80.

1. Install the CLI and sign in: `npx vercel login` (or use a token from
   https://vercel.com/account/tokens).
2. Link the folder: `npx vercel link`. Create a new project when asked.
3. Add a PostgreSQL database: Vercel dashboard > your project > **Storage**
   (or Marketplace) > **Neon** > create a database. Connect it to the
   project. Neon adds `DATABASE_URL` (and `PGUSER`, `PGPASSWORD`).
   The app reads `DATABASE_URL` in both forms, including the Neon
   `postgresql://user:pass@host/db?sslmode=require` form.
4. Set the other environment variables for Production (and Preview):
   `JWT_SECRET` (32+ random characters), `DB_SSL=true`,
   `COOKIE_SECURE=true`, `FORWARD_HEADERS_STRATEGY=framework`, `HOST=0.0.0.0`.
   `PORT` stays 80 (the value in `Dockerfile.vercel`).
5. Open the Neon SQL editor and run `schema.sql` once.
6. Deploy: `npx vercel deploy --prod`.
7. Open the deployment URL, sign in as `admin@example.com` / `Admin@12345`,
   and change the password at once.

Notes: the container runtime is in beta. Vercel scales instances to zero
when there is no traffic, and the first request after that starts the jar
again (about 7 seconds). The in-memory rate limit counts per instance. On
Vercel free (Hobby), use limits apply (see Vercel pricing).

### Option B: Render.com (one blueprint, web service + PostgreSQL)

`render.yaml` and `Dockerfile` are ready in the project root.

1. Put the project in a Git repository on GitHub or GitLab.
2. In the Render dashboard: **New > Blueprint**, pick the repository.
3. Render creates the `bizpos` web service (Docker) and the `bizpos-db`
   PostgreSQL database. It also sets `DATABASE_URL`, `PGUSER`, `PGPASSWORD`,
   `DB_SSL=true`, `COOKIE_SECURE=true`, `FORWARD_HEADERS_STRATEGY=framework`
   and a random `JWT_SECRET`.
4. When the database is ready, open its **PSQL** shell (or connect with
   `psql "<external database url>" -f schema.sql`) and run `schema.sql` once.
5. Open the service URL, sign in as `admin@example.com` / `Admin@12345`, and
   change the password right away.

Note: Render free services sleep after 15 minutes without traffic, and free
PostgreSQL databases expire after 30 days. Use a paid plan for a live shop.

### Option C: Docker on any server

```bash
docker build -t bizpos .
docker run -d -p 8080:8080 --env-file .env -e HOST=0.0.0.0 -e COOKIE_SECURE=true bizpos
```

Put a TLS proxy (Nginx, Caddy) in front and set
`FORWARD_HEADERS_STRATEGY=framework`. Run `schema.sql` on the database once.

### Option D: Plain server / PaaS (Railway, Fly.io, VPS)

- Build: `./mvnw clean package`
- Start: `java -jar target/bizpos-1.0.0.jar`
- Health check: `/api/health`
- Env vars from `.env.example`: `HOST=0.0.0.0`,
  `FORWARD_HEADERS_STRATEGY=framework`, `COOKIE_SECURE=true` (with HTTPS),
  `DB_SSL=true` for a hosted database.
- **Neon / Supabase (free PostgreSQL):** copy the connection string into
  `DATABASE_URL` (either `postgresql://...` or `jdbc:postgresql://...` form),
  set `PGUSER`, `PGPASSWORD`, and `DB_SSL=true`.
- Run `schema.sql` once against the database.

The app still reads `file:./public/` first when it exists, so local runs
with edited files work without a rebuild.
