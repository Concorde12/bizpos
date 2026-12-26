# BizPOS - Full System Documentation

Business Management and Point of Sale system for small shops in Rwanda.
It tracks products and services, stock, sales, purchases, expenses, refunds,
profit, cash flow, users and an audit log. It runs in a web browser on a
computer or a smartphone.

- Version: 1.0.0
- Default currency: RWF (shown as `FRW`), can be changed in Settings
- Default timezone: Africa/Kigali
- Languages: English, Kinyarwanda, French
- Themes: light and dark

---

## 1. Technology stack

### Backend

| Area | Technology | Version | Use |
|------|-----------|---------|-----|
| Language | Java | 17 | Application code |
| Framework | Spring Boot | 3.3.5 | Web app, REST API, dependency injection |
| Web | Spring Web (Spring MVC) | 6.1 (from Spring Boot) | REST controllers, static files |
| Database access | Spring JDBC (`JdbcTemplate`) | from Spring Boot | SQL queries with `?` placeholders |
| Connection pool | HikariCP | from Spring Boot | Database connection pool |
| Database | PostgreSQL | 13 or newer (16 tested) | All data |
| Password hashing | Spring Security Crypto (BCrypt) | from Spring Boot | Password hashes |
| Login tokens | JJWT (HS256 JWT) | 0.11.5 | Session cookie |
| Validation | Jakarta Bean Validation | from Spring Boot | Input checks on requests |
| PDF reports | OpenPDF (`com.github.librepdf:openpdf`) | 2.0.3 | PDF download in 3 languages |
| Build tool | Apache Maven (with Maven Wrapper `mvnw`) | wrapper included | Build, package, tests |

### Frontend

| Area | Technology | Notes |
|------|-----------|-------|
| Markup | HTML5 | Static pages in `public/` |
| Style | Plain CSS | `public/css/styles.css`, CSS variables for light/dark themes |
| Logic | Plain JavaScript (ES5-style) | No framework, no build step, no external libraries |
| Pages | `index.html` (sign in), `register.html`, `pending.html`, `admin.html`, `staff.html` | Served by Spring Boot |
| Translations | `public/js/i18n.js` | English source text, Kinyarwanda and French dictionaries |
| UI helpers | `public/js/ui.js` | Toasts, modals, theme toggle, API wrappers |
| HTTP helpers | `public/js/api.js` | CSRF token, fetch, error translation |

### Tests

| Area | Technology |
|------|-----------|
| Test framework | JUnit 5 + Spring Boot Test |
| Test database | Embedded PostgreSQL 16 (`io.zonky.test:embedded-postgres` 2.0.7) |
| Test type | End-to-end HTTP test against the full Spring Boot app and real PostgreSQL |

There is no JavaScript framework, no Node.js runtime and no CSS framework.
The browser only loads files from the same server. This is why the app works
with a strict Content Security Policy (`script-src 'self'`, `style-src 'self'`).

---

## 2. System architecture

```
+----------------------------+          +-----------------------------+
|  Browser (phone / PC)      |  HTTPS   |  Spring Boot app            |
|  HTML + CSS + JS from      | -------> |  - REST controllers /api/*  |
|  public/                   |  JSON    |  - Security filters         |
|  - pages                   | <------- |  - Services (business rules)|
|  - i18n.js (rw / fr / en)  |          |  - Repositories (JDBC)      |
|  - theme in localStorage   |          |  - PDF service (OpenPDF)    |
+----------------------------+          +--------------+--------------+
                                                       |
                                                       | JDBC (HikariCP)
                                                       v
                                        +-----------------------------+
                                        |  PostgreSQL database        |
                                        |  users, products,           |
                                        |  transactions, audit_logs,  |
                                        |  categories, app_settings   |
                                        +-----------------------------+
```

Request flow:

1. The browser loads a static page from `public/` (for example `admin.html`).
2. JavaScript calls the REST API under `/api`.
3. `CsrfFilter`, `RateLimitFilter`, `HeadersFilter` and `AuthInterceptor`
   check the request.
4. A controller calls a service. The service applies business rules and calls
   a repository.
5. The repository runs SQL through `JdbcTemplate`.
6. `Serializers` builds the JSON answer for the user's role. Staff never
   receives cost, margin or profit data.

---

## 3. Folder structure

```
job/
├── pom.xml                      Maven build file (dependencies, Spring Boot 3.3.5)
├── mvnw, mvnw.cmd               Maven Wrapper (no Maven install needed)
├── schema.sql                   Database tables + bootstrap Admin + 'General' category
├── .env.example                 Example environment variables
├── README.md                    Quick setup guide
├── POSTGRES_WINDOWS_SETUP.md    Windows PostgreSQL install guide
├── SYSTEM_DOCUMENTATION.md      This document
├── public/                      Frontend files served by the app
│   ├── index.html               Sign in page
│   ├── register.html            Registration page
│   ├── pending.html             "Waiting for approval" page
│   ├── admin.html               Admin dashboard (all sections)
│   ├── staff.html               Staff screens
│   ├── css/styles.css           All styles: responsive, light and dark themes
│   └── js/
│       ├── ui.js                Theme, modals, toasts, helpers
│       ├── i18n.js              English / Kinyarwanda / French dictionary
│       ├── api.js               API client, CSRF, error translation, config
│       ├── auth.js              Sign in, register, pending
│       ├── pos.js               Point of Sale (product tiles + cart)
│       ├── expense.js           Expense form
│       ├── admin.js             Admin navigation, overview KPI cards
│       ├── admin-users.js       Approve users, roles, permissions
│       ├── admin-products.js    Products and stock
│       ├── admin-categories.js  Categories
│       ├── admin-transactions.js Ledger, refund, void
│       ├── admin-settings.js    Business settings
│       ├── admin-reports.js     Reports, CSV, PDF, print
│       ├── admin-audit.js       Audit log viewer
│       └── staff.js             Staff navigation and screens
└── src/
    ├── main/java/com/bizpos/
    │   ├── BizPosApplication.java   Start class
    │   ├── config/                  AppProperties, DataSourceConfig, WebConfig
    │   ├── controller/              REST controllers
    │   ├── service/                 Business rules, PDF report
    │   ├── repository/              SQL for each table
    │   ├── model/                   Row records
    │   ├── dto/                     Request objects with validation
    │   ├── security/                JWT, CSRF, permissions, rate limit, headers
    │   └── exception/               GlobalExceptionHandler
    ├── main/resources/application.properties
    └── test/java/com/bizpos/
        ├── PosFlowIntegrationTest.java   Full end-to-end test
        └── DevDatabase.java              Helper to start a local demo database
```

---

## 4. Features

### 4.1 Point of Sale (POS)
- Product tiles with name, price, category and stock.
- Search and category filter.
- Cart with quantity buttons and (Admin only) price change.
- One sale can hold many items. Each item is stored as one transaction row,
  and the rows share a `group_id`.
- Payment methods: Cash, Mobile Money, Bank/Card.
- After a sale the app shows a receipt, low-stock alerts, and updates stock
  and reports together.
- Stocked items go down in stock. Services / misc items are always available.
- A sale that would make stock negative is blocked (unless
  `ALLOW_NEGATIVE_STOCK=true`).
- Staff cannot change a unit price. The server rejects it.

### 4.2 Products and services
- Fields: SKU/ID, name, category, stocked or service/misc, purchase cost,
  selling price, current stock, minimum stock level, supplier, active flag.
- Admin can add, edit, deactivate (soft delete), reactivate, and adjust stock
  (with a required reason).
- SKU is unique regardless of letter case.
- Low-stock alerts when `current_stock <= min_stock_threshold`.
- Staff sees price and stock only. Cost, supplier and margin are removed from
  the API answer for Staff.

### 4.3 Categories
- Admin adds, edits, deactivates and restores categories.
- A new database starts with one category: `General`.
- A category in use keeps its products and history when it is deactivated.

### 4.4 Purchases (stock in)
- Admin records a purchase: item, quantity, unit cost, payment method,
  supplier, reference note.
- Stock goes up.
- Unit cost becomes a weighted average:
  `(old_stock * old_cost + qty * new_cost) / (old_stock + qty)`.
- For services / misc items, the latest cost becomes the unit cost.

### 4.5 Expenses
- Any permitted user logs an operating expense: category, amount,
  description, payment method, reference note.
- Expense categories: Transport, Utilities, Rent, Supplies, Maintenance,
  Marketing, Other.
- Expenses go to the ledger and the audit log. They do not change stock.

### 4.6 Transactions ledger
- One table holds all money in and money out: SALE, PURCHASE, EXPENSE, REFUND.
- Filters: type, payment method, status, date range, text search.
- Pages of 50 rows. Admin sees all rows. Staff sees only their own rows for
  today.
- Admin can refund part or all of a sale (stock returns for stocked items)
  and void a row with a required reason.
- Voided rows stay in the ledger but are left out of reports.
- A sale that has refunds cannot be voided until the refunds are handled.

### 4.7 Reports
- Periods: weekly (Monday to Sunday), monthly, yearly, custom date range.
- KPI cards: Total Revenue, Gross Profit, Operating Expenses, Net Profit/Loss,
  Net Cash Flow.
- Tables: profit by category, totals by payment method, daily totals with a
  simple bar chart.
- Each card opens a detail window with the breakdown.
- Export: CSV (transactions, summary, by category, by payment, daily),
  PDF download, and browser print view.
- Print / PDF output is in the selected language (English, Kinyarwanda,
  French).

### 4.8 Users, titles and RBAC
- Two roles only: `Admin` and `Staff`.
- A new account is `PENDING` and has no role.
- Only an Admin can approve, reject, set the job title, role and Staff
  permissions. An Admin cannot change their own account.
- Each user has a job title (for example "Cashier") that is shown in the app.
- Admin always has all permissions. Staff permissions are chosen per account.

### 4.9 Audit log
- Records logins (success, failed, blocked), logout, registration, approval,
  rejection, password change, product changes, price changes, stock
  adjustments, category changes, settings changes, sales, purchases,
  expenses, refunds and voids.
- Append-only: a database trigger blocks UPDATE, DELETE and TRUNCATE.
- Admin can filter by action, date range, and page through the rows.

### 4.10 Settings (Admin)
- Business name, phone, email, address, receipt footer message.
- Currency code, symbol, decimal places.
- Timezone, default low-stock level.
- Public `/api/config` gives the business name, contact details, currency,
  timezone and receipt footer to all pages.

### 4.11 Overview KPI cards
Each card is a button with a "View details" hint. Clicking it (or pressing
Enter/Space) opens a read-only detail window for the current month:
- Revenue: sales, refunds, total, by payment method, by category.
- Gross profit: revenue, COGS, margin, profit by category.
- Operating expenses: total, count, list of expense rows (loaded on demand).
- Net profit/loss: parts and net profit by category.
- Net cash flow: money in, money out, by payment method.

### 4.12 Languages and theme
- Selector in the top bar and on sign-in pages: English, Kinyarwanda, French.
- The choice is saved in the browser (`localStorage` key `bizpos_lang`).
- The language is applied to pages, buttons, labels, messages and the staff
  permission names. The report period name from the server stays in English.
- Language also controls the PDF report language (`lang=en|rw|fr`).
- Theme button switches light and dark mode. Saved in `localStorage`
  (`bizpos_theme`). No flash and no inline script; the theme is set by
  `ui.js`.

### 4.13 Smartphone use
The layout is responsive for phones (tested near 375-390 px wide):
- Viewport meta tag on every page.
- Side bar becomes a slide-in drawer with a dark backdrop. The page behind it
  does not scroll while the drawer is open.
- Top bar shows a menu button, short title and wrapped tool buttons. The long
  user name chip is hidden on small screens.
- KPI cards stack in one or two columns.
- Tables stay inside their card and scroll sideways; the page itself never
  scrolls sideways.
- Filters become full-width fields.
- Forms use 16 px text on phones so Safari does not zoom the page on focus.
- Buttons, tabs, check boxes, quantity buttons and close buttons have larger
  tap areas (about 40-44 px).
- Detail windows open as a bottom sheet on phones.
- Content, top bar and toasts keep clear of phone safe areas (notch, home bar).
- Side bar links, POS tiles, modals, reports and settings work on touch.

---

## 5. Roles and permissions

| Action | Admin | Staff |
|--------|:-----:|:-----:|
| Register (new account is `PENDING`) | yes | yes |
| Approve / reject accounts, set role, job title and permissions | yes | no |
| Record sales (POS) | yes | yes (with `sales.create`) |
| Change a unit price during a sale | yes | no |
| Log expenses | yes | yes (with `expenses.create`) |
| View prices and stock | yes | yes (with `products.view`) |
| Record stock purchases | yes | no |
| Add / edit / deactivate products, adjust stock | yes | no |
| Manage categories | yes | no |
| Refund a sale, void a transaction | yes | no |
| Financial reports, CSV, PDF, print | yes | no |
| View audit log | yes | no |
| Change business settings | yes | no |
| Own daily shift summary | yes | yes (with `shift.view`) |
| See cost, supplier, margin, COGS, profit | yes | never |

Permission keys (`src/main/java/com/bizpos/security/Permissions.java`):

| Key | Meaning |
|-----|---------|
| `sales.create` | Record sales (Point of Sale) |
| `products.view` | View product prices and stock |
| `expenses.create` | Log operating expenses |
| `shift.view` | View own daily shift summary |
| `products.manage` | Add and edit products and stock |
| `purchases.create` | Record stock purchases |
| `transactions.void` | Refund and void transactions |
| `reports.view` | View financial reports, export CSV and PDF |
| `users.manage` | Manage users, titles and permissions |
| `categories.manage` | Manage product categories |
| `settings.manage` | Change business settings |
| `audit.view` | View the audit log |

Default Staff permissions: `sales.create`, `products.view`,
`expenses.create`, `shift.view`.

### Registration flow
1. User registers at `/register.html` with name, email and password.
2. Account is saved as `PENDING` with no role. Sign in is blocked (403).
3. Admin opens **Users & Roles**, picks the account, sets role (`Staff` or
   `Admin`), job title and permissions, and approves it.
4. User signs in. Staff goes to `staff.html`; Admin goes to `admin.html`.
5. Admin can reject an account with a reason. A rejected user cannot sign in.

---

## 6. Business rules and formulas

- **Total Revenue** = Sales - Refunds.
- **Cost of Goods Sold (COGS)** = sum of `unit_cost_snapshot * quantity` for
  active sales, minus the same for refunds. Each sale row stores the cost at
  the time of sale, so later cost changes never rewrite old profit.
- **Gross Profit** = Total Revenue - COGS.
- **Operating Expenses** = sum of active EXPENSE rows in the period.
- **Net Profit** = Gross Profit - Operating Expenses.
- **Net Cash Flow** = Sales - (Purchases + Expenses + Refunds).
- **Margin** = Gross Profit / Total Revenue (0% when revenue is 0).
- Voided rows are excluded from all reports.
- Weighted average cost on purchase:
  `new_cost = (old_stock * old_cost + qty * unit_cost) / (old_stock + qty)`.
- Stock changes only through purchases, sales, refunds, voids and Admin stock
  adjustments. Each stock adjustment needs a reason and writes an audit row.
- Void rules: SALE -> stock returns; REFUND or PURCHASE -> stock decreases
  (blocked if stock would go below zero); EXPENSE -> ledger only.

Default payment methods: `Cash`, `Mobile Money`, `Bank/Card`.

---

## 7. Database design

`schema.sql` creates six tables. It drops old tables first, so do **not** run
it on a database that holds real data.

### `users`
| Column | Type | Notes |
|--------|------|-------|
| id | SERIAL PK | |
| full_name | VARCHAR(120) | |
| email | VARCHAR(255) | unique, case-insensitive index |
| password_hash | TEXT | BCrypt |
| role | VARCHAR(10) | `Admin` or `Staff`; NULL while pending |
| job_title | VARCHAR(80) | shown in the app |
| permissions | VARCHAR(500) | comma-separated permission keys |
| status | VARCHAR(10) | `PENDING`, `ACTIVE`, `REJECTED` |
| approved_by / approved_at | INTEGER / TIMESTAMPTZ | |
| rejected_by / rejected_at / rejection_reason | | |
| last_login_at | TIMESTAMPTZ | |
| created_at / updated_at | TIMESTAMPTZ | trigger updates `updated_at` |

Constraint: an `ACTIVE` user must have a role.

### `products`
| Column | Type | Notes |
|--------|------|-------|
| id | SERIAL PK | |
| sku_or_id | VARCHAR(64) | unique, case-insensitive |
| name | VARCHAR(160) | |
| category | VARCHAR(80) | default `General` |
| is_misc | BOOLEAN | true = service / stock not tracked |
| purchase_price | NUMERIC(14,2) | unit cost |
| selling_price | NUMERIC(14,2) | |
| current_stock | INTEGER | |
| min_stock_threshold | INTEGER | low-stock alert level |
| supplier | VARCHAR(160) | |
| is_active | BOOLEAN | false = deactivated (soft delete) |
| created_by / created_at / updated_at | | |

### `transactions`
| Column | Type | Notes |
|--------|------|-------|
| id | BIGSERIAL PK | |
| group_id | UUID | rows of one multi-item sale share it |
| created_at | TIMESTAMPTZ | |
| type | VARCHAR(10) | `SALE`, `PURCHASE`, `EXPENSE`, `REFUND` |
| category | VARCHAR(80) | |
| item_or_service_name | VARCHAR(160) | |
| quantity | INTEGER | > 0 |
| unit_price | NUMERIC(14,2) | |
| unit_cost_snapshot | NUMERIC(14,2) | cost at sale time |
| total_amount | NUMERIC(14,2) | |
| payment_method | VARCHAR(20) | Cash / Mobile Money / Bank/Card |
| reference_note | VARCHAR(500) | |
| created_by | INTEGER FK users | |
| product_id | INTEGER FK products | |
| refund_of_id | BIGINT FK transactions | required for REFUND |
| is_voided / voided_by / voided_at / void_reason | | a void always needs a reason |

Rows are never deleted. A void is a soft delete with a reason.

### `audit_logs`
`id`, `user_id`, `action`, `target_table`, `target_id`, `old_value` (JSONB),
`new_value` (JSONB), `ip_address`, `created_at`. Triggers block UPDATE, DELETE
and TRUNCATE.

### `categories`
`id`, `name` (unique, case-insensitive), `description`, `is_active`,
`created_by`, `created_at`, `updated_at`. One row `General` is seeded.

### `app_settings`
Key/value table: `key`, `value`, `updated_by`, `updated_at`.
Seeded keys: `business_name` (`''`), `business_address` (`''`),
`business_phone` (`''`), `business_email` (`''`), `currency_code` (`RWF`),
`currency_symbol` (`FRW`), `currency_decimals` (`0`), `timezone`
(`Africa/Kigali`), `receipt_footer` (`''`), `low_stock_default` (`5`).

### Seed data
Only two rows are created: the bootstrap Admin and the `General` category.
No sample products, sales, purchases, expenses or staff accounts.

Bootstrap Admin: `admin@example.com` / `Admin@12345`. Change the password
right after the first sign in.

---

## 8. REST API reference

All routes are under `/api`. JSON in, JSON out, snake_case fields. Errors:
`{ "error": { "message", "code", "details?" } }`.

CSRF: every POST, PUT, PATCH and DELETE needs the `X-CSRF-Token` header.
Get the token with `GET /api/auth/csrf` first (it also sets a `csrf_token`
cookie).

### Auth
| Method | Path | Who | Notes |
|--------|------|-----|-------|
| GET | `/api/auth/csrf` | public | returns `{ csrfToken }` |
| POST | `/api/auth/register` | public | `{ full_name, email, password }` -> PENDING user |
| POST | `/api/auth/login` | public | `{ email, password }` -> sets auth cookie; 403 for PENDING / REJECTED |
| POST | `/api/auth/logout` | signed in | clears cookie |
| GET | `/api/auth/me` | signed in | current user |
| POST | `/api/auth/change-password` | signed in | `{ current_password, new_password }` |

### Users (Admin only)
| Method | Path | Notes |
|--------|------|-------|
| GET | `/api/users?status=PENDING` | list accounts (`PENDING`, `ACTIVE`, `REJECTED`, or all) |
| PATCH | `/api/users/:id/approve` | `{ role: "Admin" \| "Staff", job_title?, permissions? }` |
| PATCH | `/api/users/:id/reject` | `{ reason? }` |
| PATCH | `/api/users/:id` | edit job title, role and permissions |

### Products
| Method | Path | Who | Notes |
|--------|------|-----|-------|
| GET | `/api/products?search=&category=&low_stock=true&include_inactive=true` | Admin, Staff | Staff view has no cost or supplier |
| GET | `/api/products/:id` | Admin, Staff | |
| POST | `/api/products` | Admin | create item |
| PUT | `/api/products/:id` | Admin | edit fields; price change is audited; stock is not changed here |
| PATCH | `/api/products/:id/stock` | Admin | `{ new_stock, reason }` |
| PATCH | `/api/products/:id/activate` | Admin | reactivate (or set active flag) |
| DELETE | `/api/products/:id` | Admin | soft delete (deactivate) |

### Categories
| Method | Path | Who | Notes |
|--------|------|-----|-------|
| GET | `/api/categories` | signed in | list categories |
| POST | `/api/categories` | Admin | add category |
| PUT | `/api/categories/:id` | Admin | edit category |
| PATCH | `/api/categories/:id/restore` | Admin | restore a deactivated category |
| DELETE | `/api/categories/:id` | Admin | deactivate (soft delete) |

### Transactions
| Method | Path | Who | Notes |
|--------|------|-----|-------|
| GET | `/api/transactions?type=&payment_method=&status=active\|voided&from=&to=&search=&page=&limit=` | Admin (all), Staff (own, today) | ledger |
| GET | `/api/transactions/:id` | Admin, own rows for Staff | |
| POST | `/api/transactions/sale` | Admin, Staff | `{ items: [{ product_id, quantity, unit_price? }], payment_method, reference_note? }`; `unit_price` is Admin only |
| POST | `/api/transactions/expense` | Admin, Staff | `{ category, description, total_amount, payment_method, reference_note? }` |
| POST | `/api/transactions/purchase` | Admin | `{ product_id, quantity, unit_cost, payment_method, reference_note?, supplier? }` |
| POST | `/api/transactions/refund` | Admin | `{ transaction_id, quantity, reason? }` |
| POST | `/api/transactions/:id/void` | Admin | `{ reason }` (3 to 500 characters) |

### Reports
| Method | Path | Who | Notes |
|--------|------|-----|-------|
| GET | `/api/reports/summary?period=weekly\|monthly\|yearly\|custom&date=YYYY-MM-DD&from=&to=` | Admin | summary, by category, by payment method, daily |
| GET | `/api/reports/export?...&type=transactions\|summary\|category\|payment\|daily` | Admin | CSV download |
| GET | `/api/reports/pdf?period=...&date=&from=&to=&lang=en\|rw\|fr` | Admin | PDF download (OpenPDF) |
| GET | `/api/reports/my-shift?date=` | Admin, Staff | own daily shift summary, no cost data |

### Audit, settings and meta
| Method | Path | Who | Notes |
|--------|------|-----|-------|
| GET | `/api/audit-logs?from=&to=&action=&user_id=&page=&limit=` | Admin | read-only |
| GET | `/api/settings` | Admin | all business settings |
| PUT | `/api/settings` | Admin | update settings |
| GET | `/api/config` | public | business name, contact, currency, timezone, receipt footer |
| GET | `/api/health` | public | app and database status (503 when the database is down) |

---

## 9. Configuration

Settings come from environment variables or a `.env` file in the project
root (copy `.env.example` to `.env`). Real environment variables override the
file.

| Variable | Default | Meaning |
|----------|---------|---------|
| `PORT` | `8080` | HTTP port |
| `HOST` | `127.0.0.1` | Listen address. Use `0.0.0.0` on a server or container |
| `FORWARD_HEADERS_STRATEGY` | `none` | Set to `framework` behind a reverse proxy |
| `DATABASE_URL` | `jdbc:postgresql://localhost:5432/bizpos` | `jdbc:postgresql://...` or `postgresql://...` |
| `PGUSER` | `postgres` | Database user |
| `PGPASSWORD` | `postgres` | Database password |
| `DB_SSL` | `false` | `true` when the database needs SSL |
| `DB_POOL_MAX` | `10` | Max database connections |
| `JWT_SECRET` | dev value | Signing key for login tokens. Must be 32+ random characters |
| `SESSION_HOURS` | `8` | Login lifetime in hours |
| `COOKIE_SECURE` | `false` | `true` in production (HTTPS only cookies) |
| `BCRYPT_ROUNDS` | `10` | Password hash rounds |
| `APP_TIMEZONE` | `Africa/Kigali` | Initial timezone (Admin can change in Settings) |
| `CURRENCY` | `RWF` | Initial currency (Admin can change in Settings) |
| `BUSINESS_NAME` | `BizPOS Store` | Fallback name when the setting is empty |
| `ALLOW_NEGATIVE_STOCK` | `false` | `true` allows sales that make stock negative |

Generate a secret: `openssl rand -hex 48`.

---

## 10. Install and run

Requirements:
- Java 17 or newer
- PostgreSQL 13 or newer (local or cloud: Neon, Supabase, Render, ...)
- No Maven install needed (the wrapper `mvnw` / `mvnw.cmd` is included)

Steps:
```bash
# 1. Create the database
createdb bizpos

# 2. Configure environment
cp .env.example .env
#    Edit .env: set DATABASE_URL, PGUSER, PGPASSWORD and JWT_SECRET

# 3. Create tables, the bootstrap Admin and the 'General' category
psql "$DATABASE_URL" -f schema.sql

# 4. Build
./mvnw clean package            # Windows: mvnw.cmd clean package

# 5. Start (run from the project folder)
java -jar target/bizpos-1.0.0.jar
```

Open http://127.0.0.1:8080, sign in with `admin@example.com` /
`Admin@12345`, change the password, enter the business details in Settings,
then add categories and products.

Windows PostgreSQL install steps are in `POSTGRES_WINDOWS_SETUP.md`.
IntelliJ IDEA run steps are in `README.md`.

### First use checklist
1. Sign in as Admin and change the password.
2. Settings: business name, phone, email, address, currency, timezone.
3. Categories: add your own (deactivate or rename `General` if not needed).
4. Products & Services: add stocked items and services.
5. Ask staff to register at `/register.html`.
6. Users & Roles: approve each account and set role, job title, permissions.
7. Record purchases to bring in opening stock.
8. Test one sale and check the Reports and PDF.

---

## 11. Hosting checklist

Before you make the app public:

- Set a strong `JWT_SECRET` (32+ random characters).
- Set `COOKIE_SECURE=true` and serve the app over HTTPS.
- Set `FORWARD_HEADERS_STRATEGY=framework` behind a proxy (Render, Railway,
  Nginx and others).
- Set `HOST=0.0.0.0` so the platform can route traffic to the app.
- Set `DB_SSL=true` when the database provider needs SSL.
- Run `schema.sql` on the production database once.
- Change the default Admin password.
- Use `/api/health` as the health check path.
- The build copies `public/` into the jar (`classpath:/static/`), so the jar
  runs from any folder. Local runs still read `file:./public/` first.
- Keep the database backed up (see below).
- Smartphone use is ready: the layout was checked near 390 px wide with no
  sideways page scroll, a slide-in menu, stacked cards, scrolling tables and
  a bottom-sheet detail window.

Build and start commands for hosts:
```bash
./mvnw clean package
java -jar target/bizpos-1.0.0.jar
```

### Ready-made deploy files

- `Dockerfile`: multi-stage build (Maven build image to Java 17 JRE). Sets
  `HOST=0.0.0.0`, `FORWARD_HEADERS_STRATEGY=framework`, `COOKIE_SECURE=true`.
- `Dockerfile.vercel`: Vercel Container preset image. Listens on port 80
  (`PORT=80`), sets `HOST=0.0.0.0`, `FORWARD_HEADERS_STRATEGY=framework`,
  `COOKIE_SECURE=true`, `DB_SSL=true`, Java heap cap `-Xmx512m`.
  Deploy: `npx vercel link`, then `npx vercel deploy --prod`. Database: Neon
  from the Vercel Marketplace (adds `DATABASE_URL`). Run `schema.sql` in the
  Neon SQL editor once. Vercel scales to zero when idle; the next request
  starts the jar again (about 7 seconds). Rate limits count per instance.
- `render.yaml`: Render.com blueprint with the Docker web service `bizpos`
  and the free PostgreSQL database `bizpos-db`. It wires `DATABASE_URL`,
  `PGUSER`, `PGPASSWORD`, `DB_SSL=true` and a generated `JWT_SECRET`.
- `docker build -t bizpos .` then
  `docker run -p 8080:8080 --env-file .env -e HOST=0.0.0.0 bizpos`.
- `DATABASE_URL` takes a JDBC URL or a libpq URL
  (`postgresql://user:pass@host:5432/db?sslmode=require`). The app moves the
  URL user and password into the connection pool and drops unknown query
  parameters such as `channel_binding`.
- After the database exists, run `schema.sql` once (Render PSQL shell or
  `psql "$DATABASE_URL" -f schema.sql`).
- On Render free: the web service sleeps after 15 minutes without traffic,
  and the free database expires after 30 days. Use a paid plan for a live shop.

---

## 12. Security

- Passwords: BCrypt hash. Hashes never leave the database.
- Sessions: JWT (HS256) in an `HttpOnly`, `SameSite=Strict` cookie
  (`Secure` when `COOKIE_SECURE=true`). The user is reloaded from the
  database on each request, so role and status are always current.
- CSRF: double-submit cookie plus `X-CSRF-Token` header on all write calls.
- SQL injection: all queries use `?` placeholders through `JdbcTemplate`.
- XSS: strict CSP (`script-src 'self'`, `style-src 'self'`, no inline
  scripts or styles) and all dynamic text passes through `App.esc()`.
- Input checks: Bean Validation on request objects (422 with field messages)
  and service-level checks.
- Rate limiting (in memory): login 10 failed tries / 15 min / IP; register
  5 / hour / IP; all API 600 / 15 min / IP.
- Headers: CSP, `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`,
  `Referrer-Policy: no-referrer`, `Permissions-Policy`. API answers use
  `Cache-Control: no-store`.
- Errors: no stack traces or database details are sent to the browser.
- Audit log: append-only through database triggers.
- Information flow: Staff responses never include cost, supplier, margin,
  COGS or profit. Staff cannot send a price for a sale. Staff see only their
  own transactions for today.

---

## 13. Testing

```bash
./mvnw test
```

`PosFlowIntegrationTest` starts an embedded PostgreSQL 16, applies
`schema.sql`, starts the app on a random port and runs the full flow over
HTTP: CSRF, registration, pending login 403, approval and self-approval
block, Staff data hiding, weighted average cost, sale, Staff price override
block, insufficient stock block, expense, shift summary, report math before
and after refunds and voids, CSV export, PDF export in English / Kinyarwanda
/ French, price and stock audits, soft delete, rejection, audit actions and
the audit immutability trigger.

The test does not need an installed database. On Windows it uses
`embedded-postgres-binaries-windows-amd64` (already in `pom.xml`).

---

## 14. Operations and maintenance

### Backup
Use `pg_dump` on a schedule:
```bash
pg_dump "$DATABASE_URL" -F c -f bizpos_backup_$(date +%F).dump
```
Restore:
```bash
pg_restore -d "$DATABASE_URL" --clean --if-exists bizpos_backup_YYYY-MM-DD.dump
```

### Logs
Spring Boot writes logs to standard output. A hosted platform collects them.
Look for `Database access error` when the database is down.

### Troubleshooting
| Symptom | Cause | Fix |
|---------|-------|-----|
| "A database error occurred." or `/api/health` returns 503 | Database is down or wrong `DATABASE_URL` / `PGUSER` / `PGPASSWORD` | Start PostgreSQL, check `.env`, set `DB_SSL=true` for cloud databases |
| Sign in fails right after registration | Account status is `PENDING` | Admin approves the account in Users & Roles |
| "Invalid or missing security token" | Missing or old CSRF token | Reload the page and try again |
| Sign in works on the server but not behind HTTPS proxy | Cookie flags or proxy headers | Set `COOKIE_SECURE=true` and `FORWARD_HEADERS_STRATEGY=framework` |
| App starts but shows no styles or scripts | Wrong working folder | Start the app from the project folder, or copy `public/` to `src/main/resources/static/` |
| `schema.sql` removed all data | It drops and recreates tables | Restore from backup. Do not run it on a live database |

---

## 15. Known limits

- The report period label (for example "December 2026") comes from the
  server in English. The rest of the report screen and the PDF are
  translated.
- Rate limits are kept in memory. They reset on restart and are not shared
  between several app instances.
- Staff can only refund or void through an Admin. There is no separate
  approval workflow for refunds.
- The default Admin account is seeded by `schema.sql`. Change its password
  before hosting.
- Categories and settings are managed by Admin only.
- The app uses a single currency for the whole business.
