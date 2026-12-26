package com.bizpos;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end test against a real (embedded) PostgreSQL database.
 * Covers: registration, approval, role guards, information hiding for Staff,
 * atomic sale/purchase/refund/void, report maths, CSV export, audit log and
 * the append-only audit trigger.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PosFlowIntegrationTest {

    private static final EmbeddedPostgres PG;

    static {
        try {
            PG = EmbeddedPostgres.builder().start();
            try (Connection con = DriverManager.getConnection(PG.getJdbcUrl("postgres", "postgres"), "postgres", "postgres");
                 Statement st = con.createStatement()) {
                st.execute(Files.readString(Path.of("schema.sql")));
            }
        } catch (Exception ex) {
            throw new IllegalStateException("Could not start embedded PostgreSQL", ex);
        }
    }

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("DATABASE_URL", () -> PG.getJdbcUrl("postgres", "postgres"));
    }

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper json = new ObjectMapper();

    /* ---------------- tiny HTTP session helper ---------------- */

    static class Session {
        String csrf;
        String auth;
    }

    record Resp(int status, JsonNode body, String raw, Map<String, List<String>> headers) {
    }

    private Resp call(Session s, String method, String path, Object body) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Accept", "application/json");
        List<String> cookies = new ArrayList<>();
        if (s.csrf != null) cookies.add("csrf_token=" + s.csrf);
        if (s.auth != null) cookies.add("bizpos_token=" + s.auth);
        if (!cookies.isEmpty()) b.header("Cookie", String.join("; ", cookies));
        if (!"GET".equals(method) && s.csrf != null) b.header("X-CSRF-Token", s.csrf);
        if (body != null) {
            b.header("Content-Type", "application/json");
            b.method(method, HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        } else {
            b.method(method, HttpRequest.BodyPublishers.noBody());
        }
        HttpResponse<String> res = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
        for (String setCookie : res.headers().allValues("set-cookie")) {
            String pair = setCookie.split(";", 2)[0];
            String[] kv = pair.split("=", 2);
            if (kv[0].equals("csrf_token") && kv.length == 2 && !kv[1].isEmpty()) s.csrf = kv[1];
            if (kv[0].equals("bizpos_token") && kv.length == 2 && !kv[1].isEmpty()) s.auth = kv[1];
        }
        JsonNode node = null;
        String raw = res.body() == null ? "" : res.body();
        if (raw.startsWith("{")) node = json.readTree(raw);
        return new Resp(res.statusCode(), node, raw, res.headers().map());
    }

    private Session newSession() throws Exception {
        Session s = new Session();
        Resp r = call(s, "GET", "/api/auth/csrf", null);
        assertEquals(200, r.status());
        assertNotNull(s.csrf);
        return s;
    }

    private static void assertMoney(JsonNode node, String expected) {
        assertNotNull(node, "money field is missing (expected " + expected + ")");
        assertEquals(0, node.decimalValue().compareTo(new BigDecimal(expected)),
                "expected " + expected + " but was " + node);
    }

    private static void assertCode(Resp r, int status, String code) {
        assertEquals(status, r.status(), "unexpected status, body: " + r.raw());
        assertNotNull(r.body(), "body missing: " + r.raw());
        assertEquals(code, r.body().path("error").path("code").asText(), "body: " + r.raw());
    }

    @Test
    void fullBusinessFlow() throws Exception {
        Session anon = newSession();

        // CSRF: unsafe call without the header is rejected
        HttpRequest noCsrf = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/auth/register"))
                .header("Content-Type", "application/json")
                .header("Cookie", "csrf_token=" + anon.csrf)
                .POST(HttpRequest.BodyPublishers.ofString("{}")).build();
        HttpResponse<String> noCsrfRes = http.send(noCsrf, HttpResponse.BodyHandlers.ofString());
        assertEquals(403, noCsrfRes.statusCode());
        assertTrue(noCsrfRes.body().contains("CSRF_INVALID"));

        // Unknown API path (before sign in) is a 404, not an auth error
        Resp unknown = call(anon, "GET", "/api/does-not-exist", null);
        assertCode(unknown, 404, "NOT_FOUND");

        // ---- Register a Staff account ----
        Resp reg = call(anon, "POST", "/api/auth/register",
                Map.of("full_name", "Ama Staff", "email", "ama@example.com", "password", "Staffpass1"));
        assertEquals(201, reg.status(), reg.raw());
        assertEquals("PENDING", reg.body().path("user").path("status").asText());
        int staffId = reg.body().path("user").path("id").asInt();

        // Pending account cannot sign in (403) and gets no auth cookie
        Session staffPending = newSession();
        Resp pendingLogin = call(staffPending, "POST", "/api/auth/login",
                Map.of("email", "ama@example.com", "password", "Staffpass1"));
        assertCode(pendingLogin, 403, "ACCOUNT_PENDING");
        assertEquals(null, staffPending.auth);

        // A forged token for the pending account is also rejected with 403
        Resp pendingMe = call(staffPending, "GET", "/api/auth/me", null);
        assertCode(pendingMe, 401, "AUTH_REQUIRED");

        // ---- Admin signs in with the seeded account ----
        Session admin = newSession();
        Resp adminLogin = call(admin, "POST", "/api/auth/login",
                Map.of("email", "admin@example.com", "password", "Admin@12345"));
        assertEquals(200, adminLogin.status(), adminLogin.raw());
        assertEquals("Admin", adminLogin.body().path("user").path("role").asText());

        // Pending list contains the new account
        Resp users = call(admin, "GET", "/api/users?status=PENDING", null);
        assertEquals(200, users.status());
        assertTrue(users.raw().contains("ama@example.com"));

        // Admin cannot approve their own account
        Resp selfApprove = call(admin, "PATCH", "/api/users/1/approve", Map.of("role", "Admin"));
        assertCode(selfApprove, 403, "SELF_ACTION_FORBIDDEN");

        // Admin approves the Staff account
        Resp approve = call(admin, "PATCH", "/api/users/" + staffId + "/approve", Map.of("role", "Staff"));
        assertEquals(200, approve.status(), approve.raw());
        assertEquals("ACTIVE", approve.body().path("user").path("status").asText());
        assertEquals("Staff", approve.body().path("user").path("role").asText());
        Resp approveAgain = call(admin, "PATCH", "/api/users/" + staffId + "/approve", Map.of("role", "Admin"));
        assertCode(approveAgain, 409, "ALREADY_ACTIVE");

        // ---- Staff signs in ----
        Session staff = newSession();
        Resp staffLogin = call(staff, "POST", "/api/auth/login",
                Map.of("email", "ama@example.com", "password", "Staffpass1"));
        assertEquals(200, staffLogin.status(), staffLogin.raw());
        assertEquals("Staff", staffLogin.body().path("user").path("role").asText());

        // ---- Admin creates products ----
        Resp riceRes = call(admin, "POST", "/api/products", Map.of(
                "sku_or_id", "RICE", "name", "Rice 5kg", "category", "Food", "is_misc", false,
                "purchase_price", 4.00, "selling_price", 6.00, "current_stock", 5,
                "min_stock_threshold", 3, "supplier", "Acme Supplies"));
        assertEquals(201, riceRes.status(), riceRes.raw());
        int riceId = riceRes.body().path("product").path("id").asInt();

        Resp serviceRes = call(admin, "POST", "/api/products", Map.of(
                "sku_or_id", "REPAIR", "name", "Phone Repair", "category", "Services", "is_misc", true,
                "purchase_price", 2.00, "selling_price", 10.00));
        assertEquals(201, serviceRes.status(), serviceRes.raw());
        int serviceId = serviceRes.body().path("product").path("id").asInt();
        assertTrue(serviceRes.body().path("product").path("current_stock").isNull());

        // Staff cannot create products
        assertCode(call(staff, "POST", "/api/products", Map.of("sku_or_id", "X", "name", "X", "selling_price", 1)), 403, "FORBIDDEN");

        // ---- Staff product view has no cost or supplier ----
        Resp staffProducts = call(staff, "GET", "/api/products", null);
        assertEquals(200, staffProducts.status());
        String staffProductJson = staffProducts.raw();
        assertFalse(staffProductJson.contains("purchase_price"), "staff must not see purchase_price");
        assertFalse(staffProductJson.contains("supplier"), "staff must not see supplier");
        assertFalse(staffProductJson.contains("Acme"), "staff must not see supplier name");
        assertFalse(staffProductJson.contains("margin_percent"), "staff must not see margin");
        assertTrue(staffProductJson.contains("selling_price"));

        // ---- Admin purchase: stock up + weighted average cost ----
        Resp purchase = call(admin, "POST", "/api/transactions/purchase", Map.of(
                "product_id", riceId, "quantity", 5, "unit_cost", 4.40,
                "payment_method", "Cash", "reference_note", "Supplier: Acme Supplies | INV-1"));
        assertEquals(201, purchase.status(), purchase.raw());
        assertEquals(10, purchase.body().path("product").path("current_stock").asInt());
        assertMoney(purchase.body().path("product").path("purchase_price"), "4.20");
        long purchaseId = purchase.body().path("transaction").path("id").asLong();
        assertCode(call(staff, "POST", "/api/transactions/purchase", Map.of(
                "product_id", riceId, "quantity", 1, "unit_cost", 1.00, "payment_method", "Cash")), 403, "FORBIDDEN");

        // ---- Staff price override is forbidden ----
        assertCode(call(staff, "POST", "/api/transactions/sale", Map.of(
                "payment_method", "Cash",
                "items", List.of(Map.of("product_id", riceId, "quantity", 1, "unit_price", 0.01)))), 403, "PRICE_OVERRIDE_FORBIDDEN");

        // ---- Staff sale: 2 rice + 1 repair = 12.00 + 10.00 = 22.00 ----
        Resp sale = call(staff, "POST", "/api/transactions/sale", Map.of(
                "payment_method", "Cash", "reference_note", "Walk-in customer",
                "items", List.of(
                        Map.of("product_id", riceId, "quantity", 2),
                        Map.of("product_id", serviceId, "quantity", 1))));
        assertEquals(201, sale.status(), sale.raw());
        assertMoney(sale.body().path("receipt").path("total_amount"), "22.00");
        assertEquals(3, sale.body().path("receipt").path("item_count").asInt());
        assertEquals("Ama Staff", sale.body().path("receipt").path("cashier").asText());
        assertFalse(sale.raw().contains("unit_cost_snapshot"), "staff sale response must not leak cost");
        assertFalse(sale.raw().contains("profit"), "staff sale response must not leak profit");

        // Stock went down from 10 to 8
        Resp riceAfterSale = call(admin, "GET", "/api/products/" + riceId, null);
        assertEquals(8, riceAfterSale.body().path("product").path("current_stock").asInt());
        assertMoney(riceAfterSale.body().path("product").path("purchase_price"), "4.20");

        // Sale row ids (rice row is the one with product_id == riceId)
        long riceSaleId = 0;
        long serviceSaleId = 0;
        for (JsonNode tx : sale.body().path("transactions")) {
            if (tx.path("product_id").asInt() == riceId) riceSaleId = tx.path("id").asLong();
            if (tx.path("product_id").asInt() == serviceId) serviceSaleId = tx.path("id").asLong();
        }
        assertTrue(riceSaleId > 0 && serviceSaleId > 0);

        // Selling more than stock is blocked
        assertCode(call(staff, "POST", "/api/transactions/sale", Map.of(
                "payment_method", "Cash", "items", List.of(Map.of("product_id", riceId, "quantity", 999)))), 409, "INSUFFICIENT_STOCK");

        // ---- Staff expense: 3.00 ----
        Resp expense = call(staff, "POST", "/api/transactions/expense", Map.of(
                "category", "Transport", "description", "Fuel for delivery bike",
                "total_amount", 3.00, "payment_method", "Cash"));
        assertEquals(201, expense.status(), expense.raw());
        long expenseId = expense.body().path("transaction").path("id").asLong();
        assertFalse(expense.raw().contains("unit_cost_snapshot"), "staff expense response must not leak cost fields");

        // ---- Staff cannot use Admin-only endpoints ----
        assertCode(call(staff, "GET", "/api/reports/summary?period=monthly", null), 403, "FORBIDDEN");
        assertCode(call(staff, "GET", "/api/reports/export?period=monthly&type=summary", null), 403, "FORBIDDEN");
        assertCode(call(staff, "GET", "/api/audit-logs", null), 403, "FORBIDDEN");
        assertCode(call(staff, "POST", "/api/transactions/" + riceSaleId + "/void", Map.of("reason", "test void")), 403, "FORBIDDEN");
        assertCode(call(staff, "POST", "/api/transactions/refund", Map.of("transaction_id", riceSaleId, "quantity", 1)), 403, "FORBIDDEN");
        assertCode(call(staff, "GET", "/api/transactions/" + purchaseId, null), 403, "FORBIDDEN");

        // Staff sees only their own transactions, without cost or profit
        Resp staffTx = call(staff, "GET", "/api/transactions", null);
        assertEquals(200, staffTx.status());
        assertFalse(staffTx.raw().contains("unit_cost_snapshot"));
        assertFalse(staffTx.raw().contains("profit"));
        assertTrue(staffTx.raw().contains("Rice 5kg"));
        assertFalse(staffTx.raw().contains("PURCHASE"), "staff must not see the admin purchase");

        // ---- Staff daily shift summary ----
        Resp shift = call(staff, "GET", "/api/reports/my-shift", null);
        assertEquals(200, shift.status(), shift.raw());
        JsonNode shiftSummary = shift.body().path("shift").path("summary");
        assertMoney(shiftSummary.path("sales_total"), "22.00");
        assertMoney(shiftSummary.path("expenses_total"), "3.00");
        assertMoney(shiftSummary.path("refunds_total"), "0.00");
        assertMoney(shiftSummary.path("net_cash"), "19.00");
        assertFalse(shift.raw().contains("profit"), "shift summary must not leak profit");
        assertFalse(shift.raw().contains("cogs"), "shift summary must not leak COGS");
        assertFalse(shift.raw().contains("unit_cost_snapshot"));

        // ---- Shift cash: opening float, expected cash, close with a gap ----
        Resp shiftToday = call(staff, "GET", "/api/shifts/today", null);
        assertEquals(200, shiftToday.status(), shiftToday.raw());
        assertTrue(shiftToday.body().path("shift").path("status").isNull());
        assertTrue(shiftToday.body().path("shift").path("cash_control").asBoolean());
        assertCode(call(staff, "POST", "/api/shifts/open", Map.of("opening_cash", -5)), 422, "VALIDATION_ERROR");
        assertCode(call(staff, "POST", "/api/shifts/close", Map.of()), 409, "SHIFT_NOT_OPEN");
        Resp opened = call(staff, "POST", "/api/shifts/open", Map.of("opening_cash", 50));
        assertEquals(200, opened.status(), opened.raw());
        assertEquals("OPEN", opened.body().path("shift").path("status").asText());
        assertMoney(opened.body().path("shift").path("opening_cash"), "50.00");
        // 50 opening + 22 cash sales - 3 cash expenses = 69 expected
        assertMoney(opened.body().path("shift").path("expected_cash"), "69.00");
        assertCode(call(staff, "POST", "/api/shifts/open", Map.of("opening_cash", 10)), 409, "SHIFT_ALREADY_OPEN");
        Resp closed = call(staff, "POST", "/api/shifts/close", Map.of("counted_cash", 65, "note", "Short by 4"));
        assertEquals(200, closed.status(), closed.raw());
        assertEquals("CLOSED", closed.body().path("shift").path("status").asText());
        assertMoney(closed.body().path("shift").path("expected_cash"), "69.00");
        assertMoney(closed.body().path("shift").path("counted_cash"), "65.00");
        assertMoney(closed.body().path("shift").path("difference"), "-4.00");
        assertFalse(closed.raw().contains("profit"), "shift data must not leak profit");
        assertCode(call(staff, "POST", "/api/shifts/close", Map.of()), 409, "SHIFT_ALREADY_CLOSED");
        // The system fills the expected amount when counted cash is empty
        jdbc.update("DELETE FROM shifts WHERE user_id = ?", staffId);
        assertEquals(200, call(staff, "POST", "/api/shifts/open", Map.of("opening_cash", 10)).status());
        Resp autoClose = call(staff, "POST", "/api/shifts/close", Map.of());
        assertEquals(200, autoClose.status(), autoClose.raw());
        assertMoney(autoClose.body().path("shift").path("expected_cash"), "29.00");
        assertMoney(autoClose.body().path("shift").path("counted_cash"), "29.00");
        assertMoney(autoClose.body().path("shift").path("difference"), "0.00");

        // ---- Admin ledger view: cost and profit are present ----
        Resp ledger = call(admin, "GET", "/api/transactions?limit=50", null);
        assertEquals(200, ledger.status());
        assertTrue(ledger.raw().contains("unit_cost_snapshot"));
        JsonNode riceSaleRow = null;
        for (JsonNode tx : ledger.body().path("transactions")) {
            if (tx.path("id").asLong() == riceSaleId) riceSaleRow = tx;
        }
        assertNotNull(riceSaleRow);
        assertMoney(riceSaleRow.path("unit_cost_snapshot"), "4.20");
        assertMoney(riceSaleRow.path("total_amount"), "12.00");
        assertMoney(riceSaleRow.path("profit"), "3.60");

        // ---- Financial report before refunds ----
        Resp report1 = call(admin, "GET", "/api/reports/summary?period=monthly", null);
        assertEquals(200, report1.status(), report1.raw());
        JsonNode s1 = report1.body().path("report").path("summary");
        assertMoney(s1.path("sales_total"), "22.00");
        assertMoney(s1.path("refunds_total"), "0.00");
        assertMoney(s1.path("total_revenue"), "22.00");
        assertMoney(s1.path("cogs"), "10.40");
        assertMoney(s1.path("gross_profit"), "11.60");
        assertMoney(s1.path("gross_margin_percent"), "52.73");
        assertMoney(s1.path("operating_expenses"), "3.00");
        assertMoney(s1.path("net_profit"), "8.60");
        assertMoney(s1.path("purchases_total"), "22.00");
        assertMoney(s1.path("money_in"), "22.00");
        assertMoney(s1.path("money_out"), "25.00");
        assertMoney(s1.path("net_cash_flow"), "-3.00");
        assertEquals(4, s1.path("transaction_count").asInt());

        // Breakdowns
        JsonNode reportJson = report1.body().path("report");
        JsonNode food = null;
        for (JsonNode c : reportJson.path("by_category")) if (c.path("category").asText().equals("Food")) food = c;
        assertNotNull(food);
        assertMoney(food.path("revenue"), "12.00");
        assertMoney(food.path("cogs"), "8.40");
        assertMoney(food.path("gross_profit"), "3.60");
        JsonNode cash = reportJson.path("by_payment_method").get(0);
        assertEquals("Cash", cash.path("payment_method").asText());
        assertMoney(cash.path("net_cash_flow"), "-3.00");
        assertTrue(reportJson.path("daily").size() >= 1);

        // Multi-month report: only the selected months are added together
        java.time.YearMonth curMonth = java.time.YearMonth.now(java.time.ZoneId.of("Africa/Kigali"));
        String monthsQuery = curMonth.minusMonths(1) + "," + curMonth;
        Resp monthReport = call(admin, "GET", "/api/reports/summary?months=" + monthsQuery, null);
        assertEquals(200, monthReport.status(), monthReport.raw());
        assertEquals("months", monthReport.body().path("report").path("period").asText());
        assertMoney(monthReport.body().path("report").path("summary").path("sales_total"), "22.00");
        assertMoney(monthReport.body().path("report").path("summary").path("net_profit"), "8.60");
        assertCode(call(admin, "GET", "/api/reports/summary?months=2026-13", null), 422, "INVALID_MONTHS");
        Resp monthTx = call(admin, "GET", "/api/transactions?months=" + monthsQuery, null);
        assertEquals(200, monthTx.status(), monthTx.raw());
        assertTrue(monthTx.raw().contains("PURCHASE"));

        // Weekly / yearly / custom ranges work
        assertEquals(200, call(admin, "GET", "/api/reports/summary?period=weekly", null).status());
        assertEquals(200, call(admin, "GET", "/api/reports/summary?period=yearly", null).status());
        String today = java.time.LocalDate.now(java.time.ZoneId.of("Africa/Kigali")).toString();
        assertEquals(200, call(admin, "GET", "/api/reports/summary?period=custom&from=" + today + "&to=" + today, null).status());
        assertCode(call(admin, "GET", "/api/reports/summary?period=custom&from=2026-12-31&to=2026-12-01", null), 422, "INVALID_RANGE");

        // ---- Refund 1 rice (6.00), restock 8 -> 9 ----
        Resp refund = call(admin, "POST", "/api/transactions/refund", Map.of(
                "transaction_id", riceSaleId, "quantity", 1, "reason", "Damaged pack"));
        assertEquals(201, refund.status(), refund.raw());
        assertMoney(refund.body().path("transaction").path("total_amount"), "6.00");
        assertMoney(refund.body().path("transaction").path("profit"), "-1.80");
        long refundId = refund.body().path("transaction").path("id").asLong();
        assertEquals(9, call(admin, "GET", "/api/products/" + riceId, null).body().path("product").path("current_stock").asInt());

        // Refund cannot exceed the remaining quantity (1 left)
        assertCode(call(admin, "POST", "/api/transactions/refund", Map.of("transaction_id", riceSaleId, "quantity", 2)), 409, "REFUND_EXCEEDS_SALE");
        // The sale cannot be voided while it has an active refund
        assertCode(call(admin, "POST", "/api/transactions/" + riceSaleId + "/void", Map.of("reason", "should not work")), 409, "HAS_REFUNDS");

        Resp report2 = call(admin, "GET", "/api/reports/summary?period=monthly", null);
        JsonNode s2 = report2.body().path("report").path("summary");
        assertMoney(s2.path("sales_total"), "22.00");
        assertMoney(s2.path("refunds_total"), "6.00");
        assertMoney(s2.path("total_revenue"), "16.00");
        assertMoney(s2.path("cogs"), "6.20");
        assertMoney(s2.path("gross_profit"), "9.80");
        assertMoney(s2.path("operating_expenses"), "3.00");
        assertMoney(s2.path("net_profit"), "6.80");
        assertMoney(s2.path("money_out"), "31.00");
        assertMoney(s2.path("net_cash_flow"), "-9.00");

        // ---- Void the refund (reason required; blank is rejected) ----
        assertCode(call(admin, "POST", "/api/transactions/" + refundId + "/void", Map.of("reason", " ")), 422, "VALIDATION_ERROR");
        Resp voidRefund = call(admin, "POST", "/api/transactions/" + refundId + "/void", Map.of("reason", "Refund entered by mistake"));
        assertEquals(200, voidRefund.status(), voidRefund.raw());
        assertTrue(voidRefund.body().path("transaction").path("is_voided").asBoolean());
        assertEquals("Refund entered by mistake", voidRefund.body().path("transaction").path("void_reason").asText());
        assertEquals(8, call(admin, "GET", "/api/products/" + riceId, null).body().path("product").path("current_stock").asInt());
        // The row is kept (soft delete), not removed
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*)::int FROM transactions WHERE id = ?", Integer.class, refundId));

        // ---- Void the expense; profit goes back up ----
        assertEquals(200, call(admin, "POST", "/api/transactions/" + expenseId + "/void", Map.of("reason", "Duplicate entry")).status());
        // ---- Void the rice sale; stock 8 -> 10 ----
        Resp voidSale = call(admin, "POST", "/api/transactions/" + riceSaleId + "/void", Map.of("reason", "Customer cancelled"));
        assertEquals(200, voidSale.status(), voidSale.raw());
        assertEquals(10, call(admin, "GET", "/api/products/" + riceId, null).body().path("product").path("current_stock").asInt());
        assertCode(call(admin, "POST", "/api/transactions/" + riceSaleId + "/void", Map.of("reason", "again")), 409, "ALREADY_VOIDED");

        // Report after voids: only the service sale (10.00, cost 2.00) and the purchase (22.00) are active
        Resp report3 = call(admin, "GET", "/api/reports/summary?period=monthly", null);
        JsonNode s3 = report3.body().path("report").path("summary");
        assertMoney(s3.path("sales_total"), "10.00");
        assertMoney(s3.path("refunds_total"), "0.00");
        assertMoney(s3.path("cogs"), "2.00");
        assertMoney(s3.path("total_revenue"), "10.00");
        assertMoney(s3.path("gross_profit"), "8.00");
        assertMoney(s3.path("operating_expenses"), "0.00");
        assertMoney(s3.path("net_profit"), "8.00");
        assertMoney(s3.path("purchases_total"), "22.00");
        assertMoney(s3.path("money_out"), "22.00");
        assertMoney(s3.path("net_cash_flow"), "-12.00");

        // ---- CSV export ----
        Resp csv = call(admin, "GET", "/api/reports/export?period=monthly&type=summary", null);
        assertEquals(200, csv.status());
        assertTrue(csv.raw().contains("Net Cash Flow"));
        assertTrue(csv.headers().getOrDefault("content-type", List.of("")).get(0).startsWith("text/csv"));
        Resp csvTx = call(admin, "GET", "/api/reports/export?period=monthly&type=transactions", null);
        assertEquals(200, csvTx.status());
        assertTrue(csvTx.raw().contains("Rice 5kg"));
        assertFalse(csvTx.raw().contains("VOIDED"), "voided rows are left out of the ledger export");
        assertCode(call(admin, "GET", "/api/reports/export?period=monthly&type=bogus", null), 422, "INVALID_EXPORT_TYPE");

        // ---- PDF report (English, Kinyarwanda, French) ----
        for (String lang : List.of("en", "rw", "fr")) {
            Resp pdf = call(admin, "GET", "/api/reports/pdf?period=monthly&lang=" + lang, null);
            assertEquals(200, pdf.status(), pdf.raw());
            assertTrue(pdf.raw().startsWith("%PDF"), "PDF file must start with %PDF");
            assertTrue(pdf.headers().getOrDefault("content-type", List.of("")).get(0).startsWith("application/pdf"));
        }
        assertCode(call(staff, "GET", "/api/reports/pdf?period=monthly", null), 403, "FORBIDDEN");

        // ---- Price change and stock adjustment are audited ----
        Resp update = call(admin, "PUT", "/api/products/" + riceId, Map.of("selling_price", 7.00, "supplier", "New Supplier"));
        assertEquals(200, update.status(), update.raw());
        assertMoney(update.body().path("product").path("selling_price"), "7.00");
        Resp stockAdj = call(admin, "PATCH", "/api/products/" + riceId + "/stock", Map.of("new_stock", 2, "reason", "Physical count correction"));
        assertEquals(200, stockAdj.status(), stockAdj.raw());
        assertEquals(2, stockAdj.body().path("product").path("current_stock").asInt());
        assertTrue(stockAdj.body().path("product").path("low_stock").asBoolean());

        // Low stock filter and staff visibility
        Resp low = call(admin, "GET", "/api/products?low_stock=true", null);
        assertTrue(low.raw().contains("RICE"));
        Resp staffLow = call(staff, "GET", "/api/products?low_stock=true", null);
        assertEquals(200, staffLow.status());
        assertFalse(staffLow.raw().contains("purchase_price"));

        // ---- Deactivate (soft delete) ----
        Resp deactivate = call(admin, "DELETE", "/api/products/" + serviceId, null);
        assertEquals(200, deactivate.status(), deactivate.raw());
        assertFalse(deactivate.body().path("product").path("is_active").asBoolean());
        assertFalse(call(staff, "GET", "/api/products", null).raw().contains("Phone Repair"));
        assertTrue(call(admin, "GET", "/api/products?include_inactive=true", null).raw().contains("Phone Repair"));
        assertCode(call(admin, "DELETE", "/api/products/" + serviceId, null), 409, "ALREADY_INACTIVE");
        assertCode(call(staff, "POST", "/api/transactions/sale", Map.of(
                "payment_method", "Cash", "items", List.of(Map.of("product_id", serviceId, "quantity", 1)))), 409, "PRODUCT_INACTIVE");

        // ---- Config: default currency is RWF / FRW ----
        Resp cfg = call(anon, "GET", "/api/config", null);
        assertEquals(200, cfg.status(), cfg.raw());
        assertEquals("RWF", cfg.body().path("currency_code").asText());
        assertEquals("FRW", cfg.body().path("currency_symbol").asText());
        assertEquals(0, cfg.body().path("currency_decimals").asInt());

        // ---- Admin settings: business name, currency symbol ----
        Resp settings = call(admin, "GET", "/api/settings", null);
        assertEquals(200, settings.status(), settings.raw());
        assertTrue(settings.raw().contains("RWF"));
        Resp settingsUpdate = call(admin, "PUT", "/api/settings", Map.of(
                "business_name", "Kigali Shop", "currency_symbol", "FRW", "currency_decimals", "0"));
        assertEquals(200, settingsUpdate.status(), settingsUpdate.raw());
        assertCode(call(admin, "PUT", "/api/settings", Map.of("currency_code", "XXX")), 422, "INVALID_CURRENCY");
        assertCode(call(admin, "PUT", "/api/settings", Map.of("unknown_key", "x")), 422, "INVALID_SETTING");
        assertCode(call(staff, "GET", "/api/settings", null), 403, "FORBIDDEN");
        assertEquals("Kigali Shop", call(anon, "GET", "/api/config", null).body().path("business_name").asText());

        // Shift cash control is optional: Admin can turn it off and on
        assertCode(call(admin, "PUT", "/api/settings", Map.of("shift_cash_control", "maybe")), 422, "VALIDATION_ERROR");
        assertEquals(200, call(admin, "PUT", "/api/settings", Map.of("shift_cash_control", "false")).status());
        assertFalse(call(anon, "GET", "/api/config", null).body().path("shift_cash_control").asBoolean());
        assertCode(call(staff, "POST", "/api/shifts/open", Map.of("opening_cash", 10)), 409, "SHIFT_CASH_DISABLED");
        assertEquals(200, call(admin, "PUT", "/api/settings", Map.of("shift_cash_control", "true")).status());
        assertTrue(call(anon, "GET", "/api/config", null).body().path("shift_cash_control").asBoolean());

        // ---- Categories: Admin creates, edits and deactivates; Staff can only read ----
        Resp catCreate = call(admin, "POST", "/api/categories", Map.of("name", "Electronics", "description", "Phones and chargers"));
        assertEquals(201, catCreate.status(), catCreate.raw());
        int catId = catCreate.body().path("category").path("id").asInt();
        assertCode(call(admin, "POST", "/api/categories", Map.of("name", "electronics")), 409, "CATEGORY_TAKEN");
        assertCode(call(staff, "POST", "/api/categories", Map.of("name", "Hacked")), 403, "FORBIDDEN");
        Resp catList = call(staff, "GET", "/api/categories", null);
        assertEquals(200, catList.status());
        assertTrue(catList.raw().contains("Electronics"));
        Resp catUpdate = call(admin, "PUT", "/api/categories/" + catId, Map.of("name", "Electronics & Phones", "description", "Phones"));
        assertEquals(200, catUpdate.status(), catUpdate.raw());
        Resp catDeactivate = call(admin, "DELETE", "/api/categories/" + catId, null);
        assertEquals(200, catDeactivate.status(), catDeactivate.raw());
        assertFalse(call(staff, "GET", "/api/categories", null).raw().contains("Electronics & Phones"));
        assertTrue(call(admin, "GET", "/api/categories?include_inactive=true", null).raw().contains("Electronics & Phones"));
        Resp catRestore = call(admin, "PATCH", "/api/categories/" + catId + "/restore", null);
        assertEquals(200, catRestore.status(), catRestore.raw());

        // ---- RBAC: job title + permissions ----
        Resp titleOnly = call(admin, "PATCH", "/api/users/" + staffId, Map.of("job_title", "Cashier"));
        assertEquals(200, titleOnly.status(), titleOnly.raw());
        assertEquals("Cashier", titleOnly.body().path("user").path("job_title").asText());
        assertCode(call(admin, "PATCH", "/api/users/1", Map.of("role", "Staff")), 403, "SELF_ACTION_FORBIDDEN");
        assertCode(call(admin, "PATCH", "/api/users/" + staffId, Map.of("permissions", List.of("made.up"))), 422, "INVALID_PERMISSION");

        // Remove the sales permission: the staff case is now blocked by the API
        Resp removeSales = call(admin, "PATCH", "/api/users/" + staffId,
                Map.of("permissions", List.of("products.view", "expenses.create")));
        assertEquals(200, removeSales.status(), removeSales.raw());
        assertEquals(403, call(staff, "POST", "/api/transactions/sale", Map.of(
                "payment_method", "Cash", "items", List.of(Map.of("product_id", riceId, "quantity", 1)))).status());
        Resp staffMe = call(staff, "GET", "/api/auth/me", null);
        assertEquals(200, staffMe.status(), staffMe.raw());
        assertEquals("Cashier", staffMe.body().path("user").path("job_title").asText());
        assertTrue(staffMe.raw().contains("products.view"));
        assertTrue(staffMe.raw().contains("permission_details"), "account response must list rights with labels");
        assertTrue(staffMe.raw().contains("View product prices and stock"));
        assertFalse(staffMe.raw().contains("sales.create"));
        // No permissions at all: product list is blocked too
        assertEquals(200, call(admin, "PATCH", "/api/users/" + staffId, Map.of("permissions", List.of())).status());
        assertCode(call(staff, "GET", "/api/products", null), 403, "FORBIDDEN");
        // Restore the default Staff permissions
        assertEquals(200, call(admin, "PATCH", "/api/users/" + staffId,
                Map.of("permissions", List.of("sales.create", "products.view", "expenses.create", "shift.view"))).status());
        assertEquals(200, call(staff, "GET", "/api/products", null).status());

        // ---- RBAC grants: reports.view and products.manage give real access ----
        Resp grant = call(admin, "PATCH", "/api/users/" + staffId,
                Map.of("permissions", List.of("reports.view", "products.manage")));
        assertEquals(200, grant.status(), grant.raw());
        assertTrue(grant.raw().contains("products.view"), "products.manage must imply products.view");
        Resp staffReport = call(staff, "GET", "/api/reports/summary?period=monthly", null);
        assertEquals(200, staffReport.status(), staffReport.raw());
        assertTrue(staffReport.raw().contains("purchases_total"));
        assertTrue(staffReport.raw().contains("gross_profit"));
        assertTrue(staffReport.raw().contains("units_sold"));
        Resp staffMeGranted = call(staff, "GET", "/api/auth/me", null);
        assertEquals(200, staffMeGranted.status(), staffMeGranted.raw());
        assertTrue(staffMeGranted.raw().contains("reports.view"));
        assertTrue(staffMeGranted.raw().contains("View financial reports and export CSV"));
        // Restore the default Staff permissions: the report is blocked again
        assertEquals(200, call(admin, "PATCH", "/api/users/" + staffId,
                Map.of("permissions", List.of("sales.create", "products.view", "expenses.create", "shift.view"))).status());
        assertCode(call(staff, "GET", "/api/reports/summary?period=monthly", null), 403, "FORBIDDEN");

        // ---- Reactivate a deactivated product ----
        Resp reactivate = call(admin, "PATCH", "/api/products/" + serviceId + "/activate", null);
        assertEquals(200, reactivate.status(), reactivate.raw());
        assertTrue(reactivate.body().path("product").path("is_active").asBoolean());

        // ---- Second registration is rejected ----
        Session anon2 = newSession();
        Resp reg2 = call(anon2, "POST", "/api/auth/register",
                Map.of("full_name", "Kofi Reject", "email", "kofi@example.com", "password", "Kofipass123"));
        assertEquals(201, reg2.status(), reg2.raw());
        int kofiId = reg2.body().path("user").path("id").asInt();
        Resp reject = call(admin, "PATCH", "/api/users/" + kofiId + "/reject", Map.of("reason", "Not an employee"));
        assertEquals(200, reject.status(), reject.raw());
        assertEquals("REJECTED", reject.body().path("user").path("status").asText());
        Session kofi = newSession();
        assertCode(call(kofi, "POST", "/api/auth/login", Map.of("email", "kofi@example.com", "password", "Kofipass123")), 403, "ACCOUNT_REJECTED");

        // Duplicate email
        assertCode(call(anon, "POST", "/api/auth/register",
                Map.of("full_name", "Ama Again", "email", "ama@example.com", "password", "Staffpass1")), 409, "EMAIL_TAKEN");

        // ---- Audit log: actions recorded and JSON values readable ----
        Resp audit = call(admin, "GET", "/api/audit-logs?limit=100", null);
        assertEquals(200, audit.status(), audit.raw());
        String auditJson = audit.raw();
        for (String action : List.of("USER_REGISTERED", "USER_APPROVED", "USER_REJECTED", "LOGIN_SUCCESS",
                "LOGIN_BLOCKED", "PRODUCT_CREATED", "PRODUCT_UPDATED", "PRODUCT_DEACTIVATED",
                "PRICE_CHANGED", "STOCK_ADJUSTED", "SALE_CREATED", "PURCHASE_CREATED", "EXPENSE_CREATED",
                "REFUND_CREATED", "TRANSACTION_VOIDED", "USER_UPDATED", "SETTINGS_UPDATED",
                "CATEGORY_CREATED", "CATEGORY_UPDATED", "CATEGORY_DEACTIVATED", "CATEGORY_RESTORED",
                "PRODUCT_ACTIVATED", "SHIFT_OPENED", "SHIFT_CLOSED")) {
            assertTrue(auditJson.contains("\"" + action + "\""), "audit log is missing action " + action);
        }
        assertFalse(auditJson.toLowerCase().contains("password_hash"), "audit log must not contain password hashes");
        // Price change entry keeps old and new values
        Integer priceAudits = jdbc.queryForObject("SELECT COUNT(*)::int FROM audit_logs WHERE action = 'PRICE_CHANGED'", Integer.class);
        assertEquals(1, priceAudits);
        Map<String, Object> priceRow = jdbc.queryForMap("SELECT old_value, new_value FROM audit_logs WHERE action = 'PRICE_CHANGED' LIMIT 1");
        assertTrue(String.valueOf(priceRow.get("old_value")).contains("6.00"));
        assertTrue(String.valueOf(priceRow.get("new_value")).contains("7.00"));

        // ---- Audit table is immutable (database trigger blocks UPDATE and DELETE) ----
        assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE audit_logs SET action = 'HACKED' WHERE id = 1"));
        assertThrows(DataAccessException.class, () -> jdbc.update("DELETE FROM audit_logs WHERE id = 1"));
        assertThrows(DataAccessException.class, () -> jdbc.execute("TRUNCATE audit_logs"));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*)::int FROM audit_logs WHERE action = 'HACKED'", Integer.class));

        // ---- Sales cannot be hard-deleted through the API (no such route) ----
        Resp deleteTx = call(admin, "DELETE", "/api/transactions/" + riceSaleId, null);
        assertEquals(405, deleteTx.status());

        // ---- Password change ----
        assertCode(call(staff, "POST", "/api/auth/change-password",
                Map.of("current_password", "wrong-pass1", "new_password", "Newstaffpass1")), 400, "WRONG_PASSWORD");
        Resp changed = call(staff, "POST", "/api/auth/change-password",
                Map.of("current_password", "Staffpass1", "new_password", "Newstaffpass1"));
        assertEquals(200, changed.status(), changed.raw());
        Session staff2 = newSession();
        assertCode(call(staff2, "POST", "/api/auth/login", Map.of("email", "ama@example.com", "password", "Staffpass1")), 401, "INVALID_CREDENTIALS");
        Integer failedLogins = jdbc.queryForObject("SELECT COUNT(*)::int FROM audit_logs WHERE action = 'LOGIN_FAILED'", Integer.class);
        assertTrue(failedLogins != null && failedLogins >= 1, "failed sign-in attempts must be audited");
        assertEquals(200, call(staff2, "POST", "/api/auth/login", Map.of("email", "ama@example.com", "password", "Newstaffpass1")).status());

        // ---- Logout clears the auth cookie ----
        Resp logout = call(staff, "POST", "/api/auth/logout", null);
        assertEquals(200, logout.status());
        assertTrue(logout.raw().contains("Signed out"));
    }
}
