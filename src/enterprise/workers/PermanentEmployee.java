package enterprise.workers;

import enterprise.exceptions.PayrollCalculationException;

/** Salaried employee with optional bonus. */
public class PermanentEmployee extends Employee {
    private static final double STANDARD_BONUS_PERCENT = 10.0;
    private static final double EXECUTIVE_BONUS_PERCENT = 20.0;
    private static final double RETIREMENT_RATE = 0.05;
    private static final double MAX_AMOUNT = 10_000_000;

    private Double basicSalary;
    private Double fixedDeduction;
    private boolean bonusEligible;
    private boolean executive;

    public PermanentEmployee(String name, String taxId, Double basicSalary, boolean bonusEligible,
                             Double fixedDeduction, boolean executive)
            throws PayrollCalculationException {
        super(name, taxId);
        setBasicSalary(basicSalary);
        setFixedDeduction(fixedDeduction);
        this.bonusEligible = bonusEligible;
        this.executive = executive;
        register();
    }

    /** Overload 1: standard bonus percentage. */
    public double calculateBonus(double basic) throws PayrollCalculationException {
        return calculateBonus(basic, STANDARD_BONUS_PERCENT);
    }

    /** Overload 2: caller chooses the percentage. */
    public double calculateBonus(double basic, double percentage) throws PayrollCalculationException {
        requireRange(basic, 0, MAX_AMOUNT, "Basic salary");
        requireRange(percentage, 0, 100, "Bonus percentage");
        return basic * percentage / 100.0;
    }

    @Override
    public Double computePay() throws PayrollCalculationException {
        double bonus = 0;
        if (bonusEligible) {
            bonus = executive
                    ? calculateBonus(basicSalary, EXECUTIVE_BONUS_PERCENT)
                    : calculateBonus(basicSalary);
        }
        double gross = basicSalary + bonus;
        double deductions = basicSalary * RETIREMENT_RATE + fixedDeduction;
        return buildResult(gross, deductions);
    }

    @Override
    public String getEmployeeType() {
        return "Permanent";
    }

    @Override
    public boolean isExecutive() {
        return executive;
    }

    public Double getBasicSalary() { return basicSalary; }
    public Double getFixedDeduction() { return fixedDeduction; }
    public boolean isBonusEligible() { return bonusEligible; }

    public final void setBasicSalary(Double value) throws PayrollCalculationException {
        basicSalary = requireRange(value, 1, MAX_AMOUNT, "Basic salary");
    }

    public final void setFixedDeduction(Double value) throws PayrollCalculationException {
        fixedDeduction = requireRange(value, 0, MAX_AMOUNT, "Deduction");
    }

    public void setBonusEligible(boolean bonusEligible) { this.bonusEligible = bonusEligible; }
    public void setExecutive(boolean executive) { this.executive = executive; }

    @Override
    public String toString() {
        return super.toString() + String.format(
                " | Basic: %.2f | Bonus: %s | Deduction: %.2f | Executive: %s",
                basicSalary, bonusEligible ? "Yes" : "No", fixedDeduction, executive ? "Yes" : "No");
    }
}
