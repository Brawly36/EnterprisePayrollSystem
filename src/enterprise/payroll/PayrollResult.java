package enterprise.payroll;

/** Read-only payslip: the outcome of one employee's payroll calculation. */
public class PayrollResult {
    private final String employeeId;
    private final String name;
    private final String type;
    private final Double grossSalary;
    private final Double tax;
    private final Double deductions;
    private final Double netSalary;
    private final boolean successful;
    private final String status;

    private PayrollResult(String employeeId, String name, String type, Double grossSalary,
                          Double tax, Double deductions, Double netSalary,
                          boolean successful, String status) {
        this.employeeId = employeeId;
        this.name = name;
        this.type = type;
        this.grossSalary = grossSalary;
        this.tax = tax;
        this.deductions = deductions;
        this.netSalary = netSalary;
        this.successful = successful;
        this.status = status;
    }

    public static PayrollResult success(String id, String name, String type, Double gross,
                                        Double tax, Double deductions, Double net) {
        return new PayrollResult(id, name, type, gross, tax, deductions, net, true, "SUCCESS");
    }

    public static PayrollResult failure(String id, String name, String type, String reason) {
        return new PayrollResult(id, name, type, 0.0, 0.0, 0.0, 0.0, false, "FAILED: " + reason);
    }

    public String getEmployeeId() { return employeeId; }
    public String getName() { return name; }
    public String getType() { return type; }
    public Double getGrossSalary() { return grossSalary; }
    public Double getTax() { return tax; }
    public Double getDeductions() { return deductions; }
    public Double getNetSalary() { return netSalary; }
    public boolean isSuccessful() { return successful; }
    public String getStatus() { return status; }

    @Override
    public String toString() {
        if (!successful) {
            return String.format("%s | %s | %s | %s", employeeId, name, type, status);
        }
        return String.format("%s | %s | %s | Gross: %.2f | Tax: %.2f | Deductions: %.2f | Net: %.2f | %s",
                employeeId, name, type, grossSalary, tax, deductions, netSalary, status);
    }
}
