package enterprise.payroll;

import enterprise.exceptions.PayrollCalculationException;
import enterprise.workers.Employee;
import java.util.ArrayList;
import java.util.List;

/** Stores employees and runs payroll. Contains no keyboard input code. */
public class PayrollProcessor {
    private final ArrayList<Employee> employees = new ArrayList<>();
    private final StringBuffer payrollLog = new StringBuffer();
    private final TaxCalculator taxCalculator;
    private int payrollRuns = 0;

    public PayrollProcessor(TaxCalculator taxCalculator) {
        this.taxCalculator = taxCalculator;
    }

    public void addEmployee(Employee employee) throws PayrollCalculationException {
        ensureTaxIdUnused(employee.getTaxId());
        employees.add(employee);
    }

    /** Call before constructing an employee so a duplicate does not consume an ID. */
    public void ensureTaxIdUnused(String taxId) throws PayrollCalculationException {
        for (Employee employee : employees) {
            if (employee.getTaxId().equalsIgnoreCase(taxId)) {
                throw new PayrollCalculationException("This tax ID is already registered.");
            }
        }
    }

    /** @return the matching employee, or null if there is none */
    public Employee findById(String id) {
        if (id == null) {
            return null;
        }
        for (Employee employee : employees) {
            if (employee.getEmployeeId().equalsIgnoreCase(id.trim())) {
                return employee;
            }
        }
        return null;
    }

    /** Returns a copy so outside code cannot change the internal list. */
    public List<Employee> getEmployees() {
        return new ArrayList<>(employees);
    }

    /** Calculates one salary on the current thread. */
    public PayrollResult calculateIndividual(Employee employee) throws PayrollCalculationException {
        employee.prepareTask(taxCalculator, payrollLog);
        employee.computePay();              // dynamic method dispatch
        return employee.getLastResult();
    }

    /** One thread per employee; returns only after every thread has finished. */
    public List<PayrollResult> executeMonthlyPayroll() {
        List<PayrollResult> results = new ArrayList<>();
        if (employees.isEmpty()) {
            return results;
        }
        payrollRuns++;
        appendRunMarker("BEGIN");

        List<Thread> threads = new ArrayList<>();
        for (Employee employee : employees) {
            employee.prepareTask(taxCalculator, payrollLog);
            Thread thread = new Thread(employee, "Payroll-" + employee.getEmployeeId());
            // A scheduling hint only; it does not guarantee execution order.
            thread.setPriority(employee.isExecutive() ? Thread.MAX_PRIORITY : Thread.NORM_PRIORITY);
            threads.add(thread);
        }
        for (Thread thread : threads) {
            thread.start();                 // start all first, so they run concurrently
        }
        waitForAll(threads);

        for (Employee employee : employees) {
            results.add(employee.getLastResult());
        }
        appendRunMarker("END");
        return results;
    }

    private void waitForAll(List<Thread> threads) {
        boolean interrupted = false;
        for (Thread thread : threads) {
            while (thread.isAlive()) {
                try {
                    thread.join();
                } catch (InterruptedException e) {
                    interrupted = true;     // keep waiting, restore the flag afterwards
                }
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private void appendRunMarker(String marker) {
        synchronized (payrollLog) {
            payrollLog.append("=== PAYROLL RUN ").append(payrollRuns)
                      .append(' ').append(marker).append(" ===\n");
        }
    }

    public String getLog() {
        return payrollLog.toString();
    }

    public int getPayrollRuns() {
        return payrollRuns;
    }

    /** Totals of the successful results only. */
    public static PayrollSummary summarise(List<PayrollResult> results) {
        PayrollSummary summary = new PayrollSummary();
        for (PayrollResult result : results) {
            summary.add(result);
        }
        return summary;
    }

    /** Running totals for one payroll run. */
    public static class PayrollSummary {
        private int processed;
        private int failed;
        private Double gross = 0.0;
        private Double tax = 0.0;
        private Double deductions = 0.0;
        private Double net = 0.0;

        private void add(PayrollResult result) {
            if (!result.isSuccessful()) {
                failed++;
                return;
            }
            processed++;
            gross += result.getGrossSalary();   // unbox, add, autobox
            tax += result.getTax();
            deductions += result.getDeductions();
            net += result.getNetSalary();
        }

        public int getProcessed() { return processed; }
        public int getFailed() { return failed; }
        public Double getGross() { return gross; }
        public Double getTax() { return tax; }
        public Double getDeductions() { return deductions; }
        public Double getNet() { return net; }

        public String getStatus() {
            if (failed == 0) {
                return processed == 0 ? "NOTHING TO PROCESS" : "COMPLETED SUCCESSFULLY";
            }
            return processed == 0 ? "FAILED" : "COMPLETED WITH ERRORS";
        }
    }
}
