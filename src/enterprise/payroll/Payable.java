package enterprise.payroll;

import enterprise.exceptions.PayrollCalculationException;

/** Anything that can be paid. */
public interface Payable {
    /** @return the net salary */
    Double computePay() throws PayrollCalculationException;
}
