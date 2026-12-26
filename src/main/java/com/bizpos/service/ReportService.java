package com.bizpos.service;

import com.bizpos.config.AppProperties;
import com.bizpos.model.TransactionRow;
import com.bizpos.repository.ReportRepository;
import com.bizpos.repository.TransactionRepository;
import com.bizpos.repository.TransactionRepository.TxFilter;
import com.bizpos.security.AuthUser;
import com.bizpos.util.ApiException;
import com.bizpos.util.CsvWriter;
import com.bizpos.util.DateRange;
import com.bizpos.util.Maps;
import com.bizpos.util.Money;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class ReportService {

    private static final Set<String> EXPORT_TYPES = Set.of("transactions", "summary", "category", "payment", "daily");

    private final ReportRepository reports;
    private final TransactionRepository transactions;
    private final AppProperties props;
    private final SettingsService settings;

    public ReportService(ReportRepository reports, TransactionRepository transactions,
                         AppProperties props, SettingsService settings) {
        this.reports = reports;
        this.transactions = transactions;
        this.props = props;
        this.settings = settings;
    }

    public record CsvFile(String filename, String csv) {
    }

    private static class TypeTotal {
        BigDecimal amount = BigDecimal.ZERO;
        BigDecimal cost = BigDecimal.ZERO;
        int count = 0;
        int units = 0;
    }

    private static BigDecimal r2(BigDecimal v) {
        return Money.round2(v);
    }

    /**
     * Build the full financial report for a period:
     *   Total Revenue      = Sales - Refunds
     *   COGS               = cost of sold items - cost of refunded items
     *   Gross Profit       = Total Revenue - COGS
     *   Operating Expenses = sum of EXPENSE rows
     *   Net Profit / Loss  = Gross Profit - Operating Expenses
     *   Net Cash Flow      = Sales - (Purchases + Expenses + Refunds)
     */
    public Map<String, Object> summaryFor(String period, String date, String from, String to) {
        DateRange.Range range = DateRange.resolve(period, date, from, to, settings.zone());
        return buildReport(range, null);
    }

    /** Report over one or more calendar months (YYYY-MM list, already validated and sorted). */
    public Map<String, Object> summaryForMonths(List<String> months) {
        java.time.YearMonth first = java.time.YearMonth.parse(months.get(0));
        java.time.YearMonth last = java.time.YearMonth.parse(months.get(months.size() - 1));
        String from = first.atDay(1).toString();
        String to = last.atEndOfMonth().toString();
        List<String> labels = months.stream().map(DateRange::monthLabel).toList();
        String label = labels.size() <= 3 ? String.join(", ", labels)
                : String.join(", ", labels.subList(0, 2)) + " + " + (labels.size() - 2) + " more month(s)";
        DateRange.Range range = new DateRange.Range("months", from, to, label);
        return buildReport(range, months);
    }

    private Map<String, Object> buildReport(DateRange.Range range, List<String> months) {
        String tz = settings.timezone();

        List<Map<String, Object>> totalRows = reports.totals(tz, range.from(), range.to(), months);
        List<Map<String, Object>> categoryRows = reports.byCategory(tz, range.from(), range.to(), months);
        List<Map<String, Object>> paymentRows = reports.byPaymentMethod(tz, range.from(), range.to(), months);
        List<Map<String, Object>> dailyRows = reports.daily(tz, range.from(), range.to(), months);

        Map<String, TypeTotal> totals = new LinkedHashMap<>();
        for (String type : List.of("SALE", "PURCHASE", "EXPENSE", "REFUND")) {
            totals.put(type, new TypeTotal());
        }
        for (Map<String, Object> row : totalRows) {
            TypeTotal t = totals.get(String.valueOf(row.get("type")));
            if (t == null) continue;
            t.count = toInt(row.get("tx_count"));
            t.units = toInt(row.get("units"));
            t.amount = r2(Money.toBig(row.get("amount")));
            t.cost = r2(Money.toBig(row.get("cost")));
        }

        BigDecimal sales = totals.get("SALE").amount;
        BigDecimal refunds = totals.get("REFUND").amount;
        BigDecimal purchases = totals.get("PURCHASE").amount;
        BigDecimal expenses = totals.get("EXPENSE").amount;

        BigDecimal totalRevenue = r2(sales.subtract(refunds));
        BigDecimal cogs = r2(totals.get("SALE").cost.subtract(totals.get("REFUND").cost));
        BigDecimal grossProfit = r2(totalRevenue.subtract(cogs));
        BigDecimal grossMargin = Money.percent(grossProfit, totalRevenue);
        BigDecimal operatingExpenses = expenses;
        BigDecimal netProfit = r2(grossProfit.subtract(operatingExpenses));
        BigDecimal netMargin = Money.percent(netProfit, totalRevenue);
        BigDecimal moneyIn = sales;
        BigDecimal moneyOut = r2(purchases.add(expenses).add(refunds));
        BigDecimal netCashFlow = r2(moneyIn.subtract(moneyOut));
        int transactionCount = totals.values().stream().mapToInt(t -> t.count).sum();

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("sales_total", sales);
        summary.put("refunds_total", refunds);
        summary.put("purchases_total", purchases);
        summary.put("total_revenue", totalRevenue);
        summary.put("cogs", cogs);
        summary.put("gross_profit", grossProfit);
        summary.put("gross_margin_percent", grossMargin);
        summary.put("operating_expenses", operatingExpenses);
        summary.put("net_profit", netProfit);
        summary.put("net_margin_percent", netMargin);
        summary.put("money_in", moneyIn);
        summary.put("money_out", moneyOut);
        summary.put("net_cash_flow", netCashFlow);
        summary.put("transaction_count", transactionCount);
        summary.put("units_sold", totals.get("SALE").units);
        summary.put("units_refunded", totals.get("REFUND").units);
        summary.put("units_purchased", totals.get("PURCHASE").units);
        summary.put("counts", Maps.of(
                "sales", totals.get("SALE").count,
                "refunds", totals.get("REFUND").count,
                "purchases", totals.get("PURCHASE").count,
                "expenses", totals.get("EXPENSE").count));

        List<Map<String, Object>> byCategory = new ArrayList<>();
        for (Map<String, Object> row : categoryRows) {
            BigDecimal cSales = r2(Money.toBig(row.get("sales")));
            BigDecimal cRefunds = r2(Money.toBig(row.get("refunds")));
            BigDecimal revenue = r2(cSales.subtract(cRefunds));
            BigDecimal cCogs = r2(Money.toBig(row.get("cogs")));
            BigDecimal gross = r2(revenue.subtract(cCogs));
            BigDecimal cExpenses = r2(Money.toBig(row.get("expenses")));
            byCategory.add(Maps.of(
                    "category", row.get("category"),
                    "sales", cSales,
                    "refunds", cRefunds,
                    "purchases", r2(Money.toBig(row.get("purchases"))),
                    "expenses", cExpenses,
                    "revenue", revenue,
                    "cogs", cCogs,
                    "gross_profit", gross,
                    "net_profit", r2(gross.subtract(cExpenses))));
        }

        List<Map<String, Object>> byPayment = new ArrayList<>();
        for (Map<String, Object> row : paymentRows) {
            BigDecimal pSales = r2(Money.toBig(row.get("sales")));
            BigDecimal pRefunds = r2(Money.toBig(row.get("refunds")));
            BigDecimal pPurchases = r2(Money.toBig(row.get("purchases")));
            BigDecimal pExpenses = r2(Money.toBig(row.get("expenses")));
            byPayment.add(Maps.of(
                    "payment_method", row.get("payment_method"),
                    "sales", pSales,
                    "refunds", pRefunds,
                    "purchases", pPurchases,
                    "expenses", pExpenses,
                    "net_cash_flow", r2(pSales.subtract(pRefunds).subtract(pPurchases).subtract(pExpenses))));
        }

        List<Map<String, Object>> daily = new ArrayList<>();
        for (Map<String, Object> row : dailyRows) {
            BigDecimal dSales = r2(Money.toBig(row.get("sales")));
            BigDecimal dRefunds = r2(Money.toBig(row.get("refunds")));
            BigDecimal dPurchases = r2(Money.toBig(row.get("purchases")));
            BigDecimal dExpenses = r2(Money.toBig(row.get("expenses")));
            daily.add(Maps.of(
                    "date", row.get("day"),
                    "sales", dSales,
                    "refunds", dRefunds,
                    "purchases", dPurchases,
                    "expenses", dExpenses,
                    "revenue", r2(dSales.subtract(dRefunds)),
                    "net_cash_flow", r2(dSales.subtract(dRefunds).subtract(dPurchases).subtract(dExpenses))));
        }

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("period", range.period());
        report.put("from", range.from());
        report.put("to", range.to());
        report.put("label", range.label());
        report.put("timezone", tz);
        report.put("currency", settings.currencyCode());
        report.put("generated_at", Instant.now().toString());
        report.put("summary", summary);
        report.put("by_category", byCategory);
        report.put("by_payment_method", byPayment);
        report.put("daily", daily);
        return report;
    }

    public CsvFile exportCsv(String period, String date, String from, String to, String typeInput) {
        String type = typeInput == null || typeInput.isBlank() ? "transactions" : typeInput.trim().toLowerCase();
        if (!EXPORT_TYPES.contains(type)) {
            throw new ApiException(422, "Export type must be transactions, summary, category, payment, or daily.", "INVALID_EXPORT_TYPE");
        }

        @SuppressWarnings("unchecked")
        Map<String, Object> report = summaryFor(period, date, from, to);
        @SuppressWarnings("unchecked")
        Map<String, Object> summary = (Map<String, Object>) report.get("summary");
        String reportFrom = String.valueOf(report.get("from"));
        String reportTo = String.valueOf(report.get("to"));
        String tz = String.valueOf(report.get("timezone"));

        List<Map<String, Object>> rows = new ArrayList<>();
        List<CsvWriter.Column> columns = new ArrayList<>();
        String csv;

        switch (type) {
            case "transactions": {
                TxFilter filter = new TxFilter();
                filter.tz = tz;
                filter.from = reportFrom;
                filter.to = reportTo;
                filter.status = "active";
                filter.page = 1;
                filter.limit = 50000;
                for (TransactionRow tx : transactions.list(filter)) {
                    Map<String, Object> view = Serializers.transaction(tx, "Admin");
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", view.get("id"));
                    row.put("date_utc", tx.createdAt().toInstant().toString());
                    row.put("type", view.get("type"));
                    row.put("category", view.get("category"));
                    row.put("item_or_service_name", view.get("item_or_service_name"));
                    row.put("quantity", view.get("quantity"));
                    row.put("unit_price", view.get("unit_price"));
                    row.put("unit_cost_snapshot", view.get("unit_cost_snapshot"));
                    row.put("total_amount", view.get("total_amount"));
                    row.put("profit", view.get("profit"));
                    row.put("payment_method", view.get("payment_method"));
                    row.put("reference_note", view.get("reference_note"));
                    row.put("created_by_name", view.get("created_by_name"));
                    row.put("status", Boolean.TRUE.equals(view.get("is_voided")) ? "VOIDED" : "ACTIVE");
                    row.put("void_reason", view.get("void_reason"));
                    rows.add(row);
                }
                columns = List.of(
                        new CsvWriter.Column("Transaction ID", "id"),
                        new CsvWriter.Column("Date (UTC)", "date_utc"),
                        new CsvWriter.Column("Type", "type"),
                        new CsvWriter.Column("Category", "category"),
                        new CsvWriter.Column("Item or Service", "item_or_service_name"),
                        new CsvWriter.Column("Quantity", "quantity"),
                        new CsvWriter.Column("Unit Price", "unit_price"),
                        new CsvWriter.Column("Unit Cost", "unit_cost_snapshot"),
                        new CsvWriter.Column("Total Amount", "total_amount"),
                        new CsvWriter.Column("Profit", "profit"),
                        new CsvWriter.Column("Payment Method", "payment_method"),
                        new CsvWriter.Column("Reference Note", "reference_note"),
                        new CsvWriter.Column("Recorded By", "created_by_name"),
                        new CsvWriter.Column("Status", "status"),
                        new CsvWriter.Column("Void Reason", "void_reason"));
                break;
            }
            case "summary": {
                rows.add(Maps.of("metric", "Period", "value", reportFrom + " to " + reportTo));
                rows.add(Maps.of("metric", "Total Revenue (Sales - Refunds)", "value", summary.get("total_revenue")));
                rows.add(Maps.of("metric", "Sales Total", "value", summary.get("sales_total")));
                rows.add(Maps.of("metric", "Units Sold (items)", "value", summary.get("units_sold")));
                rows.add(Maps.of("metric", "Units Purchased (items)", "value", summary.get("units_purchased")));
                rows.add(Maps.of("metric", "Refunds Total", "value", summary.get("refunds_total")));
                rows.add(Maps.of("metric", "COGS (sold items)", "value", summary.get("cogs")));
                rows.add(Maps.of("metric", "Gross Profit", "value", summary.get("gross_profit")));
                rows.add(Maps.of("metric", "Gross Margin %", "value", summary.get("gross_margin_percent")));
                rows.add(Maps.of("metric", "Operating Expenses", "value", summary.get("operating_expenses")));
                rows.add(Maps.of("metric", "Net Profit / Loss", "value", summary.get("net_profit")));
                rows.add(Maps.of("metric", "Net Margin %", "value", summary.get("net_margin_percent")));
                rows.add(Maps.of("metric", "Money In (Sales)", "value", summary.get("money_in")));
                rows.add(Maps.of("metric", "Purchases Total", "value", summary.get("purchases_total")));
                rows.add(Maps.of("metric", "Money Out (Purchases + Expenses + Refunds)", "value", summary.get("money_out")));
                rows.add(Maps.of("metric", "Net Cash Flow", "value", summary.get("net_cash_flow")));
                columns = List.of(new CsvWriter.Column("Metric", "metric"), new CsvWriter.Column("Value", "value"));
                break;
            }
            case "category": {
                rows = listOfMaps(report.get("by_category"));
                columns = List.of(
                        new CsvWriter.Column("Category", "category"),
                        new CsvWriter.Column("Sales", "sales"),
                        new CsvWriter.Column("Refunds", "refunds"),
                        new CsvWriter.Column("Purchases", "purchases"),
                        new CsvWriter.Column("Expenses", "expenses"),
                        new CsvWriter.Column("Revenue", "revenue"),
                        new CsvWriter.Column("COGS", "cogs"),
                        new CsvWriter.Column("Gross Profit", "gross_profit"),
                        new CsvWriter.Column("Net Profit", "net_profit"));
                break;
            }
            case "payment": {
                rows = listOfMaps(report.get("by_payment_method"));
                columns = List.of(
                        new CsvWriter.Column("Payment Method", "payment_method"),
                        new CsvWriter.Column("Sales", "sales"),
                        new CsvWriter.Column("Refunds", "refunds"),
                        new CsvWriter.Column("Purchases", "purchases"),
                        new CsvWriter.Column("Expenses", "expenses"),
                        new CsvWriter.Column("Net Cash Flow", "net_cash_flow"));
                break;
            }
            default: {
                rows = listOfMaps(report.get("daily"));
                columns = List.of(
                        new CsvWriter.Column("Date", "date"),
                        new CsvWriter.Column("Sales", "sales"),
                        new CsvWriter.Column("Refunds", "refunds"),
                        new CsvWriter.Column("Purchases", "purchases"),
                        new CsvWriter.Column("Expenses", "expenses"),
                        new CsvWriter.Column("Revenue", "revenue"),
                        new CsvWriter.Column("Net Cash Flow", "net_cash_flow"));
            }
        }

        csv = CsvWriter.write(rows, columns);
        String filename = "bizpos-report_" + reportFrom + "_to_" + reportTo + "_" + type + ".csv";
        return new CsvFile(filename, csv);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> listOfMaps(Object value) {
        return value == null ? new ArrayList<>() : (List<Map<String, Object>>) value;
    }

    /**
     * Daily shift summary for the signed-in user.
     * Shows only that user's own non-voided rows for today; Staff data is stripped of costs.
     */
    public Map<String, Object> myShift(AuthUser user) {
        String tz = settings.timezone();
        String date = DateRange.todayIn(settings.zone());

        List<Map<String, Object>> totalsRows = transactions.shiftTotals(user.id(), tz, date);
        TxFilter filter = new TxFilter();
        filter.createdBy = user.id();
        filter.tz = tz;
        filter.from = date;
        filter.to = date;
        filter.page = 1;
        filter.limit = 200;
        List<Map<String, Object>> txViews = transactions.list(filter).stream()
                .map(r -> Serializers.transaction(r, user.role())).toList();

        Map<String, Map<String, Object>> byMethod = new LinkedHashMap<>();
        BigDecimal sales = BigDecimal.ZERO;
        BigDecimal refunds = BigDecimal.ZERO;
        BigDecimal expenses = BigDecimal.ZERO;
        int salesCount = 0;
        int refundsCount = 0;
        int expensesCount = 0;

        for (Map<String, Object> row : totalsRows) {
            String type = String.valueOf(row.get("type"));
            String method = String.valueOf(row.get("payment_method"));
            BigDecimal amount = r2(Money.toBig(row.get("amount")));
            int count = toInt(row.get("tx_count"));

            Map<String, Object> entry = byMethod.computeIfAbsent(method, m -> {
                Map<String, Object> e = new LinkedHashMap<>();
                e.put("payment_method", m);
                e.put("sales", BigDecimal.ZERO);
                e.put("refunds", BigDecimal.ZERO);
                e.put("expenses", BigDecimal.ZERO);
                return e;
            });
            if ("SALE".equals(type)) {
                sales = sales.add(amount);
                salesCount += count;
                entry.put("sales", r2(Money.toBig(entry.get("sales")).add(amount)));
            } else if ("REFUND".equals(type)) {
                refunds = refunds.add(amount);
                refundsCount += count;
                entry.put("refunds", r2(Money.toBig(entry.get("refunds")).add(amount)));
            } else if ("EXPENSE".equals(type)) {
                expenses = expenses.add(amount);
                expensesCount += count;
                entry.put("expenses", r2(Money.toBig(entry.get("expenses")).add(amount)));
            }
        }

        List<Map<String, Object>> byPayment = new ArrayList<>();
        for (Map<String, Object> entry : byMethod.values()) {
            BigDecimal s = r2(Money.toBig(entry.get("sales")));
            BigDecimal r = r2(Money.toBig(entry.get("refunds")));
            BigDecimal e = r2(Money.toBig(entry.get("expenses")));
            byPayment.add(Maps.of(
                    "payment_method", entry.get("payment_method"),
                    "sales", s,
                    "refunds", r,
                    "expenses", e,
                    "net_cash", r2(s.subtract(r).subtract(e))));
        }

        BigDecimal salesTotal = r2(sales);
        BigDecimal refundsTotal = r2(refunds);
        BigDecimal expensesTotal = r2(expenses);

        Map<String, Object> shift = new LinkedHashMap<>();
        shift.put("date", date);
        shift.put("timezone", tz);
        shift.put("user", Maps.of("id", user.id(), "full_name", user.fullName(), "role", user.role()));
        shift.put("summary", Maps.of(
                "sales_total", salesTotal,
                "sales_count", salesCount,
                "refunds_total", refundsTotal,
                "refunds_count", refundsCount,
                "expenses_total", expensesTotal,
                "expenses_count", expensesCount,
                "net_cash", r2(salesTotal.subtract(refundsTotal).subtract(expensesTotal))));
        shift.put("by_payment_method", byPayment);
        shift.put("transactions", txViews);
        return Maps.of("shift", shift);
    }

    private static int toInt(Object value) {
        if (value == null) return 0;
        if (value instanceof Number n) return n.intValue();
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException ex) {
            return 0;
        }
    }
}
