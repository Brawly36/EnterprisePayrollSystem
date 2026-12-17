package enterprise.payroll;

import enterprise.exceptions.InvalidTaxBracketException;
import enterprise.exceptions.PayrollCalculationException;

/**
 * Progressive monthly tax calculator.
 * The slabs are ILLUSTRATIVE ONLY and are not Indian income-tax rules.
 * The object never changes after construction, so threads can share it safely.
 */
public class TaxCalculator {
    private static final double[] DEFAULT_LIMITS = {0, 30_000, 60_000, 100_000};
    private static final Double[] DEFAULT_RATES = {0.00, 0.10, 0.20, 0.30};

    private final double[] lowerLimits;
    private final Double[] rates;

    public TaxCalculator() throws InvalidTaxBracketException {
        this(DEFAULT_LIMITS, DEFAULT_RATES);
    }

    /**
     * @param lowerLimits where each slab starts; the first must be 0
     * @param rates       rate of each slab as a fraction (0.10 means 10%)
     */
    public TaxCalculator(double[] lowerLimits, Double[] rates) throws InvalidTaxBracketException {
        validate(lowerLimits, rates);
        this.lowerLimits = lowerLimits.clone();
        this.rates = rates.clone();
    }

    private static void validate(double[] limits, Double[] rates) throws InvalidTaxBracketException {
        if (limits == null || rates == null || limits.length == 0 || limits.length != rates.length) {
            throw new InvalidTaxBracketException("Limits and rates must be non-empty and of equal length.");
        }
        if (limits[0] != 0) {
            throw new InvalidTaxBracketException("The first tax bracket must start at 0.");
        }
        for (int i = 0; i < limits.length; i++) {
            if (!Double.isFinite(limits[i]) || (i > 0 && limits[i] <= limits[i - 1])) {
                throw new InvalidTaxBracketException("Bracket limits must be finite and strictly increasing.");
            }
            if (rates[i] == null || !(rates[i] >= 0 && rates[i] <= 1)) {
                throw new InvalidTaxBracketException("Each tax rate must be between 0 and 1.");
            }
        }
    }

    /** Each rate applies only to the part of the salary that falls inside its slab. */
    public Double calculateTax(Double grossSalary) throws PayrollCalculationException {
        if (grossSalary == null || !Double.isFinite(grossSalary) || grossSalary < 0) {
            throw new PayrollCalculationException("Gross salary must be a non-negative number.");
        }
        Double tax = 0.0;                       // autoboxing
        for (int i = 0; i < lowerLimits.length; i++) {
            if (grossSalary <= lowerLimits[i]) { // unboxing
                break;
            }
            double upper = (i + 1 < lowerLimits.length) ? lowerLimits[i + 1] : grossSalary;
            double taxablePart = Math.min(grossSalary, upper) - lowerLimits[i];
            tax += taxablePart * rates[i];       // unbox, add, box again
        }
        return tax;
    }
}
