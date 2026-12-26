package com.bizpos.controller;

import com.bizpos.security.AuthInterceptor;
import com.bizpos.security.AuthUser;
import com.bizpos.security.Permissions;
import com.bizpos.security.RequirePermission;
import com.bizpos.service.PdfReportService;
import com.bizpos.service.PdfReportService.PdfFile;
import com.bizpos.service.ReportService;
import com.bizpos.service.ReportService.CsvFile;
import com.bizpos.util.DateRange;
import com.bizpos.util.Maps;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final ReportService reportService;
    private final PdfReportService pdfReportService;

    public ReportController(ReportService reportService, PdfReportService pdfReportService) {
        this.reportService = reportService;
        this.pdfReportService = pdfReportService;
    }

    /** Staff and Admin: own daily shift summary (staff data is stripped of costs). */
    @GetMapping("/my-shift")
    @RequirePermission(Permissions.SHIFT_VIEW)
    public Map<String, Object> myShift(@RequestAttribute(AuthInterceptor.AUTH_USER) AuthUser user) {
        return reportService.myShift(user);
    }

    /** Admin only: full financial report. */
    @GetMapping("/summary")
        @RequirePermission(Permissions.REPORTS_VIEW)
    public Map<String, Object> summary(@RequestParam(required = false) String period,
                                       @RequestParam(required = false) String date,
                                       @RequestParam(required = false) String from,
                                       @RequestParam(required = false) String to,
                                       @RequestParam(required = false) String months) {
        if (months != null && !months.isBlank()) {
            return Maps.of("report", reportService.summaryForMonths(DateRange.parseMonths(months)));
        }
        return Maps.of("report", reportService.summaryFor(period, date, from, to));
    }

    /** Admin only: CSV download. */
    @GetMapping("/export")
        @RequirePermission(Permissions.REPORTS_VIEW)
    public void export(@RequestParam(required = false) String period,
                       @RequestParam(required = false) String date,
                       @RequestParam(required = false) String from,
                       @RequestParam(required = false) String to,
                       @RequestParam(required = false) String type,
                       HttpServletResponse res) throws IOException {
        CsvFile file = reportService.exportCsv(period, date, from, to, type);
        byte[] body = ("\uFEFF" + file.csv()).getBytes(StandardCharsets.UTF_8);
        res.setStatus(200);
        res.setContentType("text/csv; charset=UTF-8");
        res.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + file.filename() + "\"");
        res.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        res.setContentLength(body.length);
        res.getOutputStream().write(body);
    }

    /** Admin only: PDF download. lang = en | rw | fr (default en). */
    @GetMapping("/pdf")
        @RequirePermission(Permissions.REPORTS_VIEW)
    public void pdf(@RequestParam(required = false) String period,
                    @RequestParam(required = false) String date,
                    @RequestParam(required = false) String from,
                    @RequestParam(required = false) String to,
                    @RequestParam(required = false) String lang,
                    HttpServletResponse res) throws IOException {
        PdfFile file = pdfReportService.exportPdf(period, date, from, to, lang);
        res.setStatus(200);
        res.setContentType("application/pdf");
        res.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + file.filename() + "\"");
        res.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        res.setContentLength(file.bytes().length);
        res.getOutputStream().write(file.bytes());
    }
}
