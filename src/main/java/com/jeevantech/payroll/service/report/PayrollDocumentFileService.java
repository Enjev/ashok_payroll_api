package com.jeevantech.payroll.service.report;

import com.jeevantech.payroll.dto.response.report.PayrollDocumentsResponse;
import com.jeevantech.payroll.dto.response.report.PayrollDocumentsResponse.BankRow;
import com.jeevantech.payroll.dto.response.report.PayrollDocumentsResponse.BankSheet;
import com.jeevantech.payroll.dto.response.report.PayrollDocumentsResponse.CashRow;
import com.jeevantech.payroll.dto.response.report.PayrollDocumentsResponse.EsiRow;
import com.jeevantech.payroll.dto.response.report.PayrollDocumentsResponse.PfRow;
import com.jeevantech.payroll.exception.ValidationException;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

/** Renders the monthly payroll documents as PDF and Excel, in the layouts the office already files. */
@Service
@RequiredArgsConstructor
public class PayrollDocumentFileService {

    /** Rows per printed page. Cells never wrap, so a page holds exactly this many. */
    static final int BANK_ROWS_PER_PAGE = 23;
    static final int CASH_ROWS_PER_PAGE = 26;
    static final int ESI_ROWS_PER_PAGE = 30;
    static final int PF_ROWS_PER_PAGE = 39;

    private final SpringTemplateEngine templateEngine;
    private final ReportRenderer reportRenderer;

    public enum Document {
        BANK_NEFT("bank-neft", "Bank-NEFT"),
        BANK_TRANSFER("bank-transfer", "Bank-Transfer"),
        CASH_PAYMENT("cash-payment", "Cash-Payment"),
        ESI_UPLOAD("esi-upload", "ESI-Upload"),
        PF_UPLOAD("pf-upload", "PF-Upload"),
        PF_ESI_ABSTRACT("pf-esi-abstract", "PF-ESI-Abstract");

        private final String slug;
        private final String fileStem;

        Document(String slug, String fileStem) {
            this.slug = slug;
            this.fileStem = fileStem;
        }

        public String fileStem() { return fileStem; }

        public static Document parse(String slug) {
            for (Document d : values()) {
                if (d.slug.equalsIgnoreCase(slug)) return d;
            }
            throw new ValidationException("Unknown payroll document '" + slug + "'");
        }
    }

    /** Refuses to produce an empty file: an empty upload looks like a successful one. */
    public void requireContent(Document doc, PayrollDocumentsResponse d) {
        boolean empty = switch (doc) {
            case BANK_NEFT -> d.getNeft().getRows().isEmpty();
            case BANK_TRANSFER -> d.getTransfer().getRows().isEmpty();
            case CASH_PAYMENT -> d.getCash().getRows().isEmpty();
            case ESI_UPLOAD -> d.getEsiRows().isEmpty();
            case PF_UPLOAD -> d.getPfRows().isEmpty();
            case PF_ESI_ABSTRACT -> d.getPfAbstract().getPersons() == 0 && d.getEsiAbstract().getPersons() == 0;
        };
        if (empty) {
            throw new ValidationException("There is nothing to put in this document for " + d.getPayMonthLabel()
                    + ". Publish the payroll run first, or include unpublished figures to preview.");
        }
    }

    // ═══ PDF ═════════════════════════════════════════════════════════════════════════════════════

    public byte[] pdf(Document doc, PayrollDocumentsResponse d) {
        return reportRenderer.renderToPdf(html(doc, d), List.of());
    }

    String html(Document doc, PayrollDocumentsResponse d) {
        Context ctx = new Context();
        ctx.setVariable("d", d);
        String template = switch (doc) {
            case BANK_NEFT, BANK_TRANSFER -> {
                boolean neft = doc == Document.BANK_NEFT;
                BankSheet sheet = neft ? d.getNeft() : d.getTransfer();
                ctx.setVariable("neft", neft);
                ctx.setVariable("title", title(doc, d));
                ctx.setVariable("sheet", sheet);
                ctx.setVariable("pages", pages(sheet.getRows(), BANK_ROWS_PER_PAGE));
                yield "reports/bank-payment";
            }
            case CASH_PAYMENT -> {
                ctx.setVariable("title", title(doc, d));
                ctx.setVariable("pages", pages(d.getCash().getRows(), CASH_ROWS_PER_PAGE));
                yield "reports/cash-payment";
            }
            case ESI_UPLOAD -> {
                ctx.setVariable("title", title(doc, d));
                ctx.setVariable("pages", pages(d.getEsiRows(), ESI_ROWS_PER_PAGE));
                yield "reports/esi-upload";
            }
            case PF_UPLOAD -> {
                ctx.setVariable("title", title(doc, d));
                ctx.setVariable("pages", pages(d.getPfRows(), PF_ROWS_PER_PAGE));
                yield "reports/pf-upload";
            }
            case PF_ESI_ABSTRACT -> "reports/pf-esi-abstract";
        };
        return templateEngine.process(template, ctx);
    }

    private static String title(Document doc, PayrollDocumentsResponse d) {
        String month = d.getPayMonthLabel();
        return switch (doc) {
            case BANK_NEFT -> "Salary Online Neft for the Month of " + month;
            case BANK_TRANSFER -> "Salary Online Transfer for the Month of " + month;
            case CASH_PAYMENT -> "Salary Cash Payment for the Month of " + month;
            case ESI_UPLOAD -> "ESI Contribution for the month of " + month;
            case PF_UPLOAD -> "PF ECR UPLOAD STATEMENT FOR THE MONTH OF " + month;
            case PF_ESI_ABSTRACT -> "PF & ESI Abstract for the month of " + month;
        };
    }

    private static <T> List<List<T>> pages(List<T> rows, int size) {
        List<List<T>> out = new ArrayList<>();
        for (int i = 0; i < rows.size(); i += size) {
            out.add(rows.subList(i, Math.min(rows.size(), i + size)));
        }
        return out;
    }

    // ═══ Excel ═══════════════════════════════════════════════════════════════════════════════════

    public byte[] excel(Document doc, PayrollDocumentsResponse d) {
        if (doc == Document.PF_ESI_ABSTRACT) {
            throw new ValidationException("The PF & ESI abstract is available as PDF only");
        }
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("Sheet1");
            Styles styles = new Styles(wb);
            switch (doc) {
                case BANK_NEFT -> bankSheet(sheet, styles, d, d.getNeft(), true);
                case BANK_TRANSFER -> bankSheet(sheet, styles, d, d.getTransfer(), false);
                case CASH_PAYMENT -> cashSheet(sheet, styles, d);
                case ESI_UPLOAD -> esiSheet(sheet, styles, d.getEsiRows());
                case PF_UPLOAD -> pfSheet(sheet, d);
                default -> throw new IllegalStateException(doc.name());
            }
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not write the Excel file", e);
        }
    }

    private void bankSheet(Sheet sheet, Styles s, PayrollDocumentsResponse d, BankSheet data, boolean neft) {
        Row heading = sheet.createRow(0);
        text(heading, 0, d.getCompanyName(), null);
        text(heading, 1, title(neft ? Document.BANK_NEFT : Document.BANK_TRANSFER, d) + draftSuffix(d), null);

        List<String> columns = new ArrayList<>(List.of(neft ? "E.No" : "E.No.", "S_No", "Receiver", "City",
                "Account_Number", "Payment"));
        if (neft) columns.addAll(List.of("Description", "IFSC_Code"));
        columns.addAll(List.of("Bank", "Mail_ID"));
        header(sheet.createRow(1), columns, s);

        int r = 2;
        for (BankRow row : data.getRows()) {
            Row x = sheet.createRow(r++);
            int c = 0;
            code(x, c++, row.getEmpNo(), s);
            number(x, c++, row.getSerialNo(), s.whole);
            text(x, c++, row.getReceiver(), null);
            text(x, c++, row.getCity(), null);
            // Always text: account numbers have leading zeros and more digits than Excel keeps.
            text(x, c++, row.getAccountNumber(), s.text);
            number(x, c++, row.getPayment(), s.whole);
            if (neft) {
                text(x, c++, "Payment", null);
                text(x, c++, row.getIfscCode(), null);
            }
            text(x, c++, row.getBankName(), null);
            text(x, c, row.getMailId(), null);
        }
        Row total = sheet.createRow(r);
        text(total, 2, "Total", s.bold);
        number(total, 5, data.getTotal(), s.boldWhole);

        widths(sheet, neft ? new int[]{9, 7, 32, 12, 22, 11, 12, 15, 34, 32}
                           : new int[]{9, 7, 32, 12, 22, 11, 34, 32});
    }

    private void cashSheet(Sheet sheet, Styles s, PayrollDocumentsResponse d) {
        Row heading = sheet.createRow(0);
        text(heading, 0, d.getCompanyName(), null);
        text(heading, 1, title(Document.CASH_PAYMENT, d) + draftSuffix(d), null);
        header(sheet.createRow(1), List.of("S_No", "E.No", "Name", "Amount", "Reason", "Signature"), s);
        int r = 2;
        for (CashRow row : d.getCash().getRows()) {
            Row x = sheet.createRow(r++);
            number(x, 0, row.getSerialNo(), s.whole);
            code(x, 1, row.getEmpNo(), s);
            text(x, 2, row.getEmpName(), null);
            number(x, 3, row.getAmount(), s.whole);
            text(x, 4, row.getReason(), null);
        }
        Row total = sheet.createRow(r);
        text(total, 2, "Total", s.bold);
        number(total, 3, d.getCash().getTotal(), s.boldWhole);
        widths(sheet, new int[]{7, 9, 32, 12, 42, 24});
    }

    private void esiSheet(Sheet sheet, Styles s, List<EsiRow> rows) {
        header(sheet.createRow(0), List.of("S.No.", "ESI No", "Insured Person", "Paid Days", "Total Wages",
                "Reason", "Last Working Day"), s);
        int r = 1;
        for (EsiRow row : rows) {
            Row x = sheet.createRow(r++);
            number(x, 0, row.getSerialNo(), s.whole);
            code(x, 1, row.getEsiNo(), s);
            text(x, 2, row.getInsuredPerson(), null);
            number(x, 3, row.getPaidDays(), s.whole);
            number(x, 4, row.getTotalWages(), s.decimal);
            number(x, 5, row.getReason(), s.grouped);
            text(x, 6, row.getLastWorkingDay(), s.text);
        }
        widths(sheet, new int[]{7, 16, 34, 11, 13, 8, 18});
    }

    private void pfSheet(Sheet sheet, PayrollDocumentsResponse d) {
        Row heading = sheet.createRow(0);
        text(heading, 0, d.getCompanyName(), null);
        text(heading, 1, title(Document.PF_UPLOAD, d) + draftSuffix(d), null);
        int r = 1;
        for (PfRow row : d.getPfRows()) {
            text(sheet.createRow(r++), 0, row.getEcrLine(), null);
        }
        widths(sheet, new int[]{100});
    }

    private static String draftSuffix(PayrollDocumentsResponse d) {
        return d.isHasDraft() ? " (SAMPLE - NOT PUBLISHED)" : "";
    }

    private static final class Styles {
        final CellStyle bold, boldWhole, whole, decimal, grouped, text;

        Styles(Workbook wb) {
            Font strong = wb.createFont();
            strong.setBold(true);
            bold = wb.createCellStyle();
            bold.setFont(strong);
            whole = format(wb, "0");
            boldWhole = format(wb, "0");
            boldWhole.setFont(strong);
            decimal = format(wb, "0.00");
            grouped = format(wb, "#,##0");
            text = format(wb, "@");
        }

        private static CellStyle format(Workbook wb, String pattern) {
            CellStyle s = wb.createCellStyle();
            s.setDataFormat(wb.createDataFormat().getFormat(pattern));
            return s;
        }
    }

    private static void header(Row row, List<String> names, Styles s) {
        for (int i = 0; i < names.size(); i++) text(row, i, names.get(i), s.bold);
    }

    private static void text(Row row, int col, String value, CellStyle style) {
        Cell c = row.createCell(col);
        c.setCellValue(value == null ? "" : value);
        if (style != null) c.setCellStyle(style);
    }

    private static void number(Row row, int col, long value, CellStyle style) {
        Cell c = row.createCell(col);
        c.setCellValue(value);
        c.setCellStyle(style);
    }

    /** A number cell for plain numeric codes; text when that would lose a leading zero or digits. */
    private static void code(Row row, int col, String value, Styles s) {
        if (value != null && value.matches("[1-9]\\d{0,14}")) number(row, col, Long.parseLong(value), s.whole);
        else text(row, col, value, s.text);
    }

    private static void widths(Sheet sheet, int[] chars) {
        for (int i = 0; i < chars.length; i++) sheet.setColumnWidth(i, chars[i] * 256);
    }
}
