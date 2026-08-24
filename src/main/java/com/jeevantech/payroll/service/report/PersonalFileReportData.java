package com.jeevantech.payroll.service.report;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;

/**
 * Everything the personal-file form pack binds to. One instance per employee per
 * generation — assembled fresh from live entities in {@link PersonalFileDataService},
 * never persisted itself (only the rendered PDF is cached, in emp_personal_file_report).
 *
 * <p>Grouped into nested records rather than a flat field list because the pack is ~20
 * documents deep: each page binds to the one or two groups it actually needs, so a
 * template can't accidentally reach a field that page has no business printing.
 *
 * <p>Every field is nullable by design. The reference pack is a *printable* artifact —
 * where the system holds nothing, the page prints a ruled blank for hand entry rather
 * than failing. Templates must therefore null-guard, not assume.
 */
public record PersonalFileReportData(
        Company company,
        Employee employee,
        Job job,
        Benefit benefit,
        Fitness fitness,
        Education education,
        Address address,
        Contact contact,
        Nominee nominee,
        List<WageRow> wageRows,
        Attachments attachments,
        List<ChecklistRow> checklist
) {

    /**
     * Establishment details printed in headers and on the statutory forms.
     * {@code address} is the head-office branch address — master_company has no
     * address column of its own. {@code isoLine} comes from configuration; no
     * schema field exists for it.
     */
    public record Company(
            String name,
            String address,
            String phone,
            String isoLine,
            String place,
            String signatoryName,
            String signatoryDesignation
    ) {
    }

    public record Employee(
            String empNo,
            String name,
            /** Used to name the generated file (FirstName_EmpNo_Language.pdf), not printed
             *  on any page. Nullable — falls back to the first token of {@code name}. */
            String firstName,
            String fatherOrHusbandName,
            LocalDate dob,
            String gender,
            String maritalStatus,
            String religion,
            String nationality,
            String motherTongue,
            /**
             * The photo as a self-contained {@code data:} URI, not a link. Gotenberg
             * renders in its own container with no route to our object storage, so a
             * URL here — presigned or not — resolves to nothing. Null when the employee
             * has no photo or it couldn't be read, which templates render as the empty
             * "Employee Photo" box.
             */
            String photoDataUri
    ) {
    }

    public record Job(
            LocalDate dateOfJoining,
            String division,
            String department,
            String designation,
            String branch,
            String salaryCategory,
            String weekOff,
            String accommodation,
            /** Current basic wage, printed on the appointment letter and office-use page. */
            BigDecimal wages
            // Deliberately no wagesInWords() accessor here: the words are in the pack's
            // second language (Tamil or Hindi), which this record doesn't know — the same
            // Job is assembled once and could in principle render into either language.
            // PersonalFileReportService computes it at render time, when lang is in scope,
            // and passes it in as its own template variable instead.
    ) {
    }

    public record Benefit(
            boolean pfEligible,
            String pfNo,
            String uanNo,
            boolean esiEligible,
            String esiNo,
            String uhIdNo,
            BigDecimal volPfPct
    ) {
    }

    public record Fitness(
            String bloodGroup,
            String height,
            String weight,
            String idMark1,
            String idMark2,
            boolean physicalChallenge,
            String handicapCategory
    ) {
    }

    public record Education(
            String qualification,
            String institute,
            String universityBoard,
            String department,
            String score,
            Integer yearPass
    ) {
    }

    /**
     * Addresses are a free-text blob plus geo FKs — the schema has no street/town/city
     * split, so {@code present}/{@code permanent} carry the whole address text and the
     * statutory forms' Village/Thana/Sub-division lines stay blank for hand entry.
     */
    public record Address(
            String present,
            String permanent,
            String pincode,
            String district,
            String state,
            String country
    ) {
    }

    public record Contact(
            String mobile,
            String resMobile,
            String email
    ) {
    }

    /**
     * The family member flagged as heir, which is what the three nomination forms
     * (Form 34, Form F, EPF Form 2) all print. Null when no family member carries
     * the heirship flag — the forms then print blank nominee rows.
     */
    public record Nominee(
            String name,
            String relation,
            LocalDate dob,
            Integer age,
            String address,
            BigDecimal sharePct
    ) {
    }

    /**
     * One row of the wages-history ledger. There is no DA or total column in the
     * schema: {@code da} and {@code otherAllowance} are derived from the assignment's
     * variable lines and {@code total} is their sum with basic. {@code pfPct}/{@code esiPct}
     * are the global statutory rates from master_benefits_norms, not per-employee.
     */
    public record WageRow(
            LocalDate effectiveDate,
            BigDecimal basic,
            BigDecimal da,
            BigDecimal otherAllowance,
            BigDecimal total,
            BigDecimal pfPct,
            BigDecimal esiPct
    ) {
    }

    /**
     * Supporting documents that are scanned uploads rather than generated pages.
     * Each is null when nothing is on file, which makes the pack emit a placeholder
     * page ("No ... attached") and tick NOT AVAILABLE on the checklist.
     */
    public record Attachments(
            Attachment ageProofFront,
            Attachment ageProofBack,
            Attachment epfForm2,
            Attachment esicPehchan
    ) {
        /** True when at least one attachment needs merging rather than inlining. */
        public boolean hasPdf() {
            // Stream.of, not List.of — every element is nullable and List.of rejects nulls.
            return Stream.of(ageProofFront, ageProofBack, epfForm2, esicPehchan)
                    .anyMatch(a -> a != null && a.isMergeable());
        }

        /** Every attachment slot in the order the checklist lists them, nulls included. */
        public Stream<Attachment> inOrder() {
            return Stream.of(ageProofFront, ageProofBack, epfForm2, esicPehchan);
        }
    }

    /**
     * A single stored document, already fetched. Images are inlined into the HTML as
     * a data URI; PDFs cannot be — those are merged onto the rendered pack afterwards
     * via Gotenberg's PDF engine, so {@code bytes} is kept for that second pass.
     */
    public record Attachment(
            String label,
            String contentType,
            byte[] bytes,
            String dataUri,
            /** Pages in the document, for PDFs; 0 when it could not be determined.
             *  Used to refuse merging something implausibly long. */
            int pageCount,
            /** True when the document was read but deliberately not merged (too long).
             *  The pack prints a "not included" page instead of silently growing. */
            boolean oversized
    ) {
        public boolean isPdf() {
            return contentType != null && contentType.contains("pdf");
        }

        /** A PDF that is short enough to append. An oversized one is deliberately left
         *  out and reported on its own page instead. */
        public boolean isMergeable() {
            return isPdf() && !oversized && bytes != null && bytes.length > 0;
        }

        public boolean isImage() {
            return contentType != null && contentType.startsWith("image/");
        }
    }

    /**
     * A row of the cover checklist. {@code available} is derived — generated pages are
     * always available; attachment-backed rows reflect whether the file is actually
     * on file, which is what makes the printed tick meaningful.
     */
    public record ChecklistRow(
            int serial,
            String label,
            boolean available
    ) {
    }
}
