package enterprise.exceptions;

/** Checked exception for invalid payroll data or a failed salary calculation. */
public class PayrollCalculationException extends Exception {
    private static final long serialVersionUID = 1L;

    public PayrollCalculationException(String message) {
        super(message);
    }
}
