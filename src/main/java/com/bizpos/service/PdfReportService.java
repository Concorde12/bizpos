package com.bizpos.service;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds PDF financial reports (same numbers as /api/reports/summary and the CSV export).
 * Labels are available in English, Kinyarwanda and French.
 */
@Service
public class PdfReportService {

    public record PdfFile(String filename, byte[] bytes) {
    }

    private static final Color BLUE = new Color(0x1d, 0x4e, 0xd8);
    private static final Color LIGHT = new Color(0xef, 0xf3, 0xfb);
    private static final Color LINE = new Color(0xc7, 0xd2, 0xe0);
    private static final Color INK = new Color(0x0f, 0x17, 0x2a);
    private static final Color MUTED = new Color(0x55, 0x63, 0x77);

    private final ReportService reports;
    private final SettingsService settings;

    public PdfReportService(ReportService reports, SettingsService settings) {
        this.reports = reports;
        this.settings = settings;
    }

    private static Map<String, String> labels(String lang) {
        Map<String, String> en = new LinkedHashMap<>();
        en.put("title", "Financial Report");
        en.put("period", "Period");
        en.put("generated", "Generated");
        en.put("timezone", "Timezone");
        en.put("summary", "Summary");
        en.put("metric", "Metric");
        en.put("value", "Value");
        en.put("total_revenue", "Total Revenue (Sales - Refunds)");
        en.put("sales_total", "Sales Total");
        en.put("refunds_total", "Refunds Total");
        en.put("cogs", "COGS (cost of items sold)");
        en.put("gross_profit", "Gross Profit");
        en.put("gross_margin_percent", "Gross Margin %");
        en.put("operating_expenses", "Operating Expenses");
        en.put("net_profit", "Net Profit / Loss");
        en.put("net_margin_percent", "Net Margin %");
        en.put("money_in", "Money In (Sales)");
        en.put("purchases_total", "Purchases Total");
        en.put("money_out", "Money Out (Purchases + Expenses + Refunds)");
        en.put("net_cash_flow", "Net Cash Flow");
        en.put("transaction_count", "Transaction Count");
        en.put("by_category", "Breakdown by Category");
        en.put("by_payment", "Breakdown by Payment Method");
        en.put("daily", "Daily Totals");
        en.put("category", "Category");
        en.put("payment_method", "Payment Method");
        en.put("date", "Date");
        en.put("sales", "Sales");
        en.put("refunds", "Refunds");
        en.put("purchases", "Purchases");
        en.put("expenses", "Expenses");
        en.put("revenue", "Revenue");
        en.put("net", "Net Profit");
        en.put("empty", "No activity in this period.");
        en.put("formula", "Total Revenue = Sales - Refunds. Gross Profit = Total Revenue - COGS. Net Profit = Gross Profit - Operating Expenses. Net Cash Flow = Sales - (Purchases + Expenses + Refunds). Voided rows are excluded.");
        en.put("page", "Page");

        Map<String, String> rw = new LinkedHashMap<>();
        rw.put("title", "Raporo y'imari");
        rw.put("period", "Igihe");
        rw.put("generated", "Yakozwe");
        rw.put("timezone", "Isaha y'akarere");
        rw.put("summary", "Incamake");
        rw.put("metric", "Ikigero");
        rw.put("value", "Agaciro");
        rw.put("total_revenue", "Amafaranga yinjiye yose (Kugurisha - Gusubiza)");
        rw.put("sales_total", "Igiteranyo cy'ubugurishwa");
        rw.put("refunds_total", "Igiteranyo cy'amasubizwa");
        rw.put("cogs", "Ikiguzi cy'ibyagurishijwe (COGS)");
        rw.put("gross_profit", "Inyungu y'ibanze");
        rw.put("gross_margin_percent", "Inyungu y'ibanze %");
        rw.put("operating_expenses", "Amafaranga yakoreshejwe mu bikorwa");
        rw.put("net_profit", "Inyungu yose cyangwa igihombo");
        rw.put("net_margin_percent", "Inyungu yose %");
        rw.put("money_in", "Amafaranga yinjiye (Kugurisha)");
        rw.put("purchases_total", "Igiteranyo cy'amagura");
        rw.put("money_out", "Amafaranga yasohotse (Amagura + Ibikoreshejwe + Amasubizwa)");
        rw.put("net_cash_flow", "Amafaranga asigaye (Net Cash Flow)");
        rw.put("transaction_count", "Umubare w'ibikorwa");
        rw.put("by_category", "Ibyiciro (Category)");
        rw.put("by_payment", "Uburyo bwo kwishyura");
        rw.put("daily", "Imibare ya buri munsi");
        rw.put("category", "Icyiciro");
        rw.put("payment_method", "Uburyo bwo kwishyura");
        rw.put("date", "Itariki");
        rw.put("sales", "Kugurisha");
        rw.put("refunds", "Gusubiza");
        rw.put("purchases", "Amagura");
        rw.put("expenses", "Ibikoreshejwe");
        rw.put("revenue", "Amafaranga yinjiye");
        rw.put("net", "Inyungu yose");
        rw.put("empty", "Nta gikorwa muri iki gihe.");
        rw.put("formula", "Amafaranga yinjiye yose = Kugurisha - Gusubiza. Inyungu y'ibanze = Amafaranga yinjiye - COGS. Inyungu yose = Inyungu y'ibanze - Ibikoreshejwe. Amafaranga asigaye = Kugurisha - (Amagura + Ibikoreshejwe + Gusubiza). Ibikorwa byahanaguwe ntibibazwa.");
        rw.put("page", "Ipaji");

        Map<String, String> fr = new LinkedHashMap<>();
        fr.put("title", "Rapport financier");
        fr.put("period", "Période");
        fr.put("generated", "Généré le");
        fr.put("timezone", "Fuseau horaire");
        fr.put("summary", "Résumé");
        fr.put("metric", "Indicateur");
        fr.put("value", "Valeur");
        fr.put("total_revenue", "Chiffre d'affaires total (Ventes - Remboursements)");
        fr.put("sales_total", "Total des ventes");
        fr.put("refunds_total", "Total des remboursements");
        fr.put("cogs", "Coût des marchandises vendues (COGS)");
        fr.put("gross_profit", "Marge brute");
        fr.put("gross_margin_percent", "Marge brute %");
        fr.put("operating_expenses", "Charges d'exploitation");
        fr.put("net_profit", "Résultat net / Perte");
        fr.put("net_margin_percent", "Marge nette %");
        fr.put("money_in", "Encaissements (Ventes)");
        fr.put("purchases_total", "Total des achats");
        fr.put("money_out", "Décaissements (Achats + Charges + Remboursements)");
        fr.put("net_cash_flow", "Flux de trésorerie net");
        fr.put("transaction_count", "Nombre de transactions");
        fr.put("by_category", "Répartition par catégorie");
        fr.put("by_payment", "Répartition par mode de paiement");
        fr.put("daily", "Totaux journaliers");
        fr.put("category", "Catégorie");
        fr.put("payment_method", "Mode de paiement");
        fr.put("date", "Date");
        fr.put("sales", "Ventes");
        fr.put("refunds", "Remboursements");
        fr.put("purchases", "Achats");
        fr.put("expenses", "Charges");
        fr.put("revenue", "Chiffre d'affaires");
        fr.put("net", "Résultat net");
        fr.put("empty", "Aucune activité sur cette période.");
        fr.put("formula", "Chiffre d'affaires total = Ventes - Remboursements. Marge brute = Chiffre d'affaires - COGS. Résultat net = Marge brute - Charges. Flux de trésorerie net = Ventes - (Achats + Charges + Remboursements). Les opérations annulées sont exclues.");
        fr.put("page", "Page");

        if ("rw".equalsIgnoreCase(lang)) return rw;
        if ("fr".equalsIgnoreCase(lang)) return fr;
        return en;
    }

    private static String pdfSafe(String value) {
        if (value == null) return "";
        // Built-in PDF fonts use WinAnsi; replace characters outside it.
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            sb.append(c >= 32 && c <= 255 ? c : '?');
        }
        return sb.toString();
    }

    private static BigDecimal dec(Object value) {
        if (value instanceof BigDecimal b) return b;
        if (value instanceof Number n) return BigDecimal.valueOf(n.doubleValue());
        try {
            return new BigDecimal(String.valueOf(value));
        } catch (Exception ex) {
            return BigDecimal.ZERO;
        }
    }

    private String money(Object value) {
        BigDecimal amount = dec(value).setScale(settings.currencyDecimals(), RoundingMode.HALF_UP);
        DecimalFormat df = new DecimalFormat("#,##0");
        df.setMinimumFractionDigits(settings.currencyDecimals());
        df.setMaximumFractionDigits(settings.currencyDecimals());
        return pdfSafe(settings.currencySymbol()) + " " + df.format(amount);
    }

    private static String text(Object value) {
        return pdfSafe(value == null ? "" : String.valueOf(value));
    }

    @SuppressWarnings("unchecked")
    public PdfFile exportPdf(String period, String date, String from, String to, String lang) {
        Map<String, String> t = labels(lang);
        Map<String, Object> report = reports.summaryFor(period, date, from, to);
        Map<String, Object> summary = (Map<String, Object>) report.get("summary");
        List<Map<String, Object>> byCategory = (List<Map<String, Object>>) report.get("by_category");
        List<Map<String, Object>> byPayment = (List<Map<String, Object>>) report.get("by_payment_method");
        List<Map<String, Object>> daily = (List<Map<String, Object>>) report.get("daily");

        String reportFrom = text(report.get("from"));
        String reportTo = text(report.get("to"));
        String tz = text(report.get("timezone"));
        DateTimeFormatter dtf = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.of(settings.timezone()));
        String generated = dtf.format(Instant.now());

        Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18, INK);
        Font subFont = FontFactory.getFont(FontFactory.HELVETICA, 10, MUTED);
        Font h2Font = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 12, BLUE);
        Font headFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8.5f, Color.WHITE);
        Font cellFont = FontFactory.getFont(FontFactory.HELVETICA, 8.5f, INK);
        Font cellBold = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8.5f, INK);
        Font smallFont = FontFactory.getFont(FontFactory.HELVETICA, 7.5f, MUTED);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(com.lowagie.text.PageSize.A4, 36, 36, 36, 42);
        PdfWriter writer = PdfWriter.getInstance(doc, out);
        doc.open();

        // ---- Header ----
        Paragraph name = new Paragraph(pdfSafe(settings.businessName()), titleFont);
        doc.add(name);
        Paragraph subtitle = new Paragraph(pdfSafe(t.get("title")) + "  |  " + text(report.get("label")), h2Font);
        subtitle.setSpacingBefore(2);
        doc.add(subtitle);
        StringBuilder meta = new StringBuilder();
        String address = settings.get("business_address", "");
        String phone = settings.get("business_phone", "");
        String email = settings.get("business_email", "");
        List<String> contact = new ArrayList<>();
        if (!address.isBlank()) contact.add(address);
        if (!phone.isBlank()) contact.add(phone);
        if (!email.isBlank()) contact.add(email);
        if (!contact.isEmpty()) {
            doc.add(new Paragraph(pdfSafe(String.join("  |  ", contact)), subFont));
        }
        doc.add(new Paragraph(
                pdfSafe(t.get("period")) + ": " + reportFrom + " - " + reportTo
                        + "   |   " + pdfSafe(t.get("timezone")) + ": " + tz
                        + "   |   " + pdfSafe(t.get("generated")) + ": " + generated, subFont));
        Paragraph spacer = new Paragraph(" ");
        doc.add(spacer);

        // ---- Summary ----
        doc.add(new Paragraph(pdfSafe(t.get("summary")), h2Font));
        PdfPTable sum = new PdfPTable(new float[]{64, 36});
        sum.setWidthPercentage(100);
        sum.setSpacingBefore(6);
        sum.setSpacingAfter(12);
        sum.addCell(cell(t.get("metric"), headFont, BLUE, Element.ALIGN_LEFT, 6));
        sum.addCell(cell(t.get("value"), headFont, BLUE, Element.ALIGN_RIGHT, 6));
        for (String key : List.of("total_revenue", "sales_total", "refunds_total", "cogs", "gross_profit",
                "gross_margin_percent", "operating_expenses", "net_profit", "net_margin_percent",
                "money_in", "purchases_total", "money_out", "net_cash_flow")) {
            boolean percent = key.endsWith("_percent");
            String value = percent
                    ? dec(summary.get(key)).setScale(1, RoundingMode.HALF_UP).toPlainString() + "%"
                    : money(summary.get(key));
            sum.addCell(cell(t.get(key), cellFont, null, Element.ALIGN_LEFT, 5));
            sum.addCell(cell(value, cellBold, null, Element.ALIGN_RIGHT, 5));
        }
        sum.addCell(cell(t.get("transaction_count"), cellFont, null, Element.ALIGN_LEFT, 5));
        sum.addCell(cell(text(summary.get("transaction_count")), cellBold, null, Element.ALIGN_RIGHT, 5));
        doc.add(sum);

        // ---- By category ----
        doc.add(new Paragraph(pdfSafe(t.get("by_category")), h2Font));
        PdfPTable cat = new PdfPTable(new float[]{20, 10, 10, 10, 10, 10, 10, 20});
        cat.setWidthPercentage(100);
        cat.setSpacingBefore(6);
        cat.setSpacingAfter(12);
        addHead(cat, headFont, t.get("category"), t.get("sales"), t.get("refunds"),
                t.get("revenue"), t.get("cogs"), t.get("gross_profit"), t.get("expenses"), t.get("net"));
        if (byCategory.isEmpty()) {
            emptyRow(cat, cellFont, t.get("empty"), 8);
        } else {
            for (Map<String, Object> row : byCategory) {
                addRow(cat, cellFont, text(row.get("category")), money(row.get("sales")), money(row.get("refunds")),
                        money(row.get("revenue")), money(row.get("cogs")), money(row.get("gross_profit")),
                        money(row.get("expenses")), money(row.get("net_profit")));
            }
        }
        doc.add(cat);

        // ---- By payment method ----
        doc.add(new Paragraph(pdfSafe(t.get("by_payment")), h2Font));
        PdfPTable pay = new PdfPTable(new float[]{20, 16, 16, 16, 16, 16});
        pay.setWidthPercentage(100);
        pay.setSpacingBefore(6);
        pay.setSpacingAfter(12);
        addHead(pay, headFont, t.get("payment_method"), t.get("sales"), t.get("refunds"),
                t.get("purchases"), t.get("expenses"), t.get("net_cash_flow"));
        if (byPayment.isEmpty()) {
            emptyRow(pay, cellFont, t.get("empty"), 6);
        } else {
            for (Map<String, Object> row : byPayment) {
                addRow(pay, cellFont, text(row.get("payment_method")), money(row.get("sales")),
                        money(row.get("refunds")), money(row.get("purchases")), money(row.get("expenses")),
                        money(row.get("net_cash_flow")));
            }
        }
        doc.add(pay);

        // ---- Daily totals ----
        doc.add(new Paragraph(pdfSafe(t.get("daily")), h2Font));
        PdfPTable day = new PdfPTable(new float[]{16, 14, 14, 14, 14, 14, 14});
        day.setWidthPercentage(100);
        day.setSpacingBefore(6);
        day.setSpacingAfter(12);
        addHead(day, headFont, t.get("date"), t.get("sales"), t.get("refunds"),
                t.get("purchases"), t.get("expenses"), t.get("revenue"), t.get("net_cash_flow"));
        if (daily.isEmpty()) {
            emptyRow(day, cellFont, t.get("empty"), 7);
        } else {
            for (Map<String, Object> row : daily) {
                addRow(day, cellFont, text(row.get("date")), money(row.get("sales")), money(row.get("refunds")),
                        money(row.get("purchases")), money(row.get("expenses")), money(row.get("revenue")),
                        money(row.get("net_cash_flow")));
            }
        }
        doc.add(day);

        Paragraph note = new Paragraph(pdfSafe(t.get("formula")), smallFont);
        note.setSpacingBefore(6);
        doc.add(note);

        doc.close();

        String filename = "bizpos-report_" + reportFrom + "_to_" + reportTo + ".pdf";
        return new PdfFile(filename, out.toByteArray());
    }

    private static PdfPCell cell(String value, Font font, Color bg, int align, float pad) {
        PdfPCell c = new PdfPCell(new Phrase(pdfSafe(value), font));
        c.setHorizontalAlignment(align);
        c.setVerticalAlignment(Element.ALIGN_MIDDLE);
        c.setPadding(pad);
        c.setBorderColor(LINE);
        if (bg != null) c.setBackgroundColor(bg);
        return c;
    }

    private static void addHead(PdfPTable table, Font font, String... titles) {
        for (int i = 0; i < titles.length; i++) {
            table.addCell(cell(titles[i], font, BLUE, i == 0 ? Element.ALIGN_LEFT : Element.ALIGN_RIGHT, 5));
        }
    }

    private static void addRow(PdfPTable table, Font font, String... values) {
        for (int i = 0; i < values.length; i++) {
            table.addCell(cell(values[i], font, null, i == 0 ? Element.ALIGN_LEFT : Element.ALIGN_RIGHT, 4));
        }
    }

    private static void emptyRow(PdfPTable table, Font font, String message, int colspan) {
        PdfPCell c = new PdfPCell(new Phrase(pdfSafe(message), font));
        c.setColspan(colspan);
        c.setPadding(8);
        c.setBorderColor(LINE);
        c.setBackgroundColor(LIGHT);
        c.setHorizontalAlignment(Element.ALIGN_CENTER);
        table.addCell(c);
    }
}
