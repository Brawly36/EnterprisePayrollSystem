package enterprise.workers;

import enterprise.exceptions.PayrollCalculationException;

/** Employee paid by the hour. */
public class Contractor extends Employee {
    private Double hourlyRate;
    private Double hoursWorked;
    private Double contractDeduction;

    public Contractor(String name, String taxId, Double hourlyRate, Double hoursWorked,
                      Double contractDeduction) throws PayrollCalculationException {
        super(name, taxId);
        setHourlyRate(hourlyRate);
        setHoursWorked(hoursWorked);
        setContractDeduction(contractDeduction);
        register();
    }

    @Override
    public Double computePay() throws PayrollCalculationException {
        double gross = hourlyRate * hoursWorked;   // unboxing
        return buildResult(gross, contractDeduction);
    }

    @Override
    public String getEmployeeType() {
        return "Contractor";
    }

    public Double getHourlyRate() { return hourlyRate; }
    public Double getHoursWorked() { return hoursWorked; }
    public Double getContractDeduction() { return contractDeduction; }

    public final void setHourlyRate(Double value) throws PayrollCalculationException {
        hourlyRate = requireRange(value, 1, 100_000, "Hourly rate");
    }

    public final void setHoursWorked(Double value) throws PayrollCalculationException {
        hoursWorked = requireRange(value, 0.5, 744, "Hours worked");
    }

    public final void setContractDeduction(Double value) throws PayrollCalculationException {
        contractDeduction = requireRange(value, 0, 10_000_000, "Deduction");
    }

    @Override
    public String toString() {
        return super.toString() + String.format(" | Rate: %.2f | Hours: %.2f | Deduction: %.2f",
                hourlyRate, hoursWorked, contractDeduction);
    }
}
