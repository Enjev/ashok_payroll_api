package com.jeevantech.payroll.dto.response.report;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Data Transfer Object for Relieving Order PDF template.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RelievingOrderData {

    /**
     * Date of the relieving letter (e.g., "31-07-2023").
     */
    private String relievingLetterDate;

    /**
     * Resignation letter submission / Certificate apply date (e.g., "25-07-2023").
     */
    private String resignationDate;

    /**
     * Relieving / close of business hours working date (e.g., "31-07-2023").
     */
    private String workingDate;

    /**
     * Company Name retrieved from MasterCompany (e.g., "Ashok Textile Mills (P) Ltd").
     */
    private String companyName;

    /**
     * Prefix (e.g., "Mr." or "Ms.").
     */
    private String employeePrefix;

    /**
     * Employee full name.
     */
    private String employeeName;

    /**
     * Employee Number / ID (e.g., "10063").
     */
    private String empNo;

    /**
     * Designation (e.g., "Packing Supervisor").
     */
    private String designation;

    /**
     * Department (e.g., "Packing").
     */
    private String department;

    /**
     * Date of Joining (DOJ, e.g., "01-04-2013").
     */
    private String dateOfJoining;

    /**
     * Date of Relieving (DOR, e.g., "31-07-2023").
     */
    private String dateOfRelieving;

    /**
     * Last drawn monthly salary amount (e.g., "17500" or "17500/-").
     */
    private String salary;

    /**
     * Month of last drawn salary (e.g., "July-23" or "July-2023").
     */
    private String lastMonth;

    /**
     * Subject pronoun: "He" or "She".
     */
    private String pronounSubject;

    /**
     * Possessive pronoun: "his" or "her".
     */
    private String pronounPossessive;

    /**
     * Authorized Signatory title replacing "Managing Director".
     */
    @Builder.Default
    private String signatoryTitle = "Authorized Signatory";

    /**
     * Authorized Signatory name or label (e.g. "(Authorized Signatory)").
     */
    private String signatoryName;

    /**
     * Recipient address lines for "To" section.
     */
    private List<String> recipientAddressLines;
}
