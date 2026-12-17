# Enterprise Employee Payroll & Task Execution System

## Stage 1: Architecture

`Main` (input and output) → `PayrollProcessor` (storage and threads) → `Employee` objects (calculation) → `TaxCalculator`

| Class | Package | Responsibility |
|---|---|---|
| `Main` | payroll | Menu, input validation, printing |
| `Payable` | payroll | Contract for `computePay()` |
| `PayrollProcessor` | payroll | `ArrayList` of employees, search, threads, log, totals (nested `PayrollSummary`) |
| `TaxCalculator` | payroll | Validates and applies tax brackets |
| `PayrollResult` (added) | payroll | Read-only payslip, so the report never recalculates and each thread stores its own outcome |
| `SelfTest` (added) | payroll | Runs the 13 required tests without JUnit |
| `Employee` | workers | Abstract base: ID, name, tax ID, static counter, `run()` |
| `PermanentEmployee` | workers | Salary, bonus, deductions |
| `Contractor` | workers | Rate × hours, deductions |
| `PayrollCalculationException` | exceptions | Bad data or failed calculation |
| `InvalidTaxBracketException` | exceptions | Bad tax configuration |

**Payroll rules (made up for this project, not Indian tax law)**

| Monthly gross slab | Rate on the part inside the slab |
|---|---|
| 0 to 30,000 | 0% |
| 30,000 to 60,000 | 10% |
| 60,000 to 100,000 | 20% |
| Above 100,000 | 30% |

- Permanent: gross = basic + bonus (10%, or 20% for executives, if eligible). Other deductions = 5% of basic + a fixed amount.
- Contractor: gross = rate × hours. Other deductions = the contract deduction.
- Both: net = gross − tax − other deductions. A negative net is reported as a failure.
- Tax ID format: `TX-123456-AB`.
- The "executive" yes/no field was added to decide which threads get `MAX_PRIORITY`.

## Stage 2: Source code

### 2.1 `PayrollCalculationException.java`

Package `enterprise.exceptions`. Location: `src/enterprise/exceptions/PayrollCalculationException.java`

```java
package enterprise.exceptions;

/** Checked exception for invalid payroll data or a failed salary calculation. */
public class PayrollCalculationException extends Exception {
    private static final long serialVersionUID = 1L;

    public PayrollCalculationException(String message) {
        super(message);
    }
}
```

### 2.2 `InvalidTaxBracketException.java`

Package `enterprise.exceptions`. Location: `src/enterprise/exceptions/InvalidTaxBracketException.java`

```java
package enterprise.exceptions;

/** Checked exception for a wrongly configured tax bracket table. */
public class InvalidTaxBracketException extends Exception {
    private static final long serialVersionUID = 1L;

    public InvalidTaxBracketException(String message) {
        super(message);
    }
}
```

### 2.3 `Payable.java`

Package `enterprise.payroll`. Location: `src/enterprise/payroll/Payable.java`

```java
package enterprise.payroll;

import enterprise.exceptions.PayrollCalculationException;

/** Anything that can be paid. */
public interface Payable {
    /** @return the net salary */
    Double computePay() throws PayrollCalculationException;
}
```

### 2.4 `TaxCalculator.java`

Package `enterprise.payroll`. Location: `src/enterprise/payroll/TaxCalculator.java`

```java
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
```

### 2.5 `PayrollResult.java`

Package `enterprise.payroll`. Location: `src/enterprise/payroll/PayrollResult.java`

```java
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
```

### 2.6 `Employee.java`

Package `enterprise.workers`. Location: `src/enterprise/workers/Employee.java`

```java
package enterprise.workers;

import enterprise.exceptions.PayrollCalculationException;
import enterprise.payroll.Payable;
import enterprise.payroll.PayrollResult;
import enterprise.payroll.TaxCalculator;

/** Base class of all employees. Each employee is also a payroll task (Runnable). */
public abstract class Employee implements Payable, Runnable {
    public static final String COMPANY_PREFIX = "ENT";
    private static final long SIMULATED_WORK_MS = 200;
    private static int employeeCount = 0;

    private String employeeId;
    private String name;
    private String taxId;

    // Supplied by prepareTask() before a calculation
    private TaxCalculator taxCalculator;
    private StringBuffer payrollLog;
    private PayrollResult lastResult;

    protected Employee(String name, String taxId) throws PayrollCalculationException {
        setName(name);
        setTaxId(taxId);
    }

    /** Subclasses call this last, so rejected data never uses up an ID or raises the count. */
    protected final void register() {
        synchronized (Employee.class) {
            employeeCount++;
            employeeId = COMPANY_PREFIX + "-" + (1000 + employeeCount);
        }
    }

    public static synchronized int getEmployeeCount() {
        return employeeCount;
    }

    // ---------- String handling ----------

    /** Trims, collapses spaces and capitalises each word: "  asha   RAO " becomes "Asha Rao". */
    private static String formatName(String raw) throws PayrollCalculationException {
        if (raw == null || raw.trim().length() < 2 || raw.trim().length() > 50) {
            throw new PayrollCalculationException("Name must be 2 to 50 characters long.");
        }
        StringBuilder formatted = new StringBuilder();
        for (String word : raw.trim().split("\\s+")) {
            for (char c : word.toCharArray()) {
                if (!Character.isLetter(c) && c != '.' && c != '\'' && c != '-') {
                    throw new PayrollCalculationException("Name contains an invalid character: " + c);
                }
            }
            if (formatted.length() > 0) {
                formatted.append(' ');
            }
            formatted.append(word.substring(0, 1).toUpperCase())
                     .append(word.substring(1).toLowerCase());
        }
        return formatted.toString();
    }

    /** Format: TX-123456-AB (a made-up format for this project). Returns the cleaned ID. */
    public static String normaliseTaxId(String raw) throws PayrollCalculationException {
        String value = (raw == null) ? "" : raw.trim().toUpperCase();
        String[] parts = value.split("-");
        boolean valid = value.length() == 12 && value.startsWith("TX-") && parts.length == 3
                && parts[1].length() == 6 && parts[2].length() == 2
                && allDigits(parts[1]) && allLetters(parts[2]);
        if (!valid) {
            throw new PayrollCalculationException("Invalid tax ID. Expected format: TX-123456-AB");
        }
        return value;
    }

    private static boolean allDigits(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) < '0' || text.charAt(i) > '9') {
                return false;
            }
        }
        return true;
    }

    private static boolean allLetters(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) < 'A' || text.charAt(i) > 'Z') {
                return false;
            }
        }
        return true;
    }

    /** Shared range check for all money and hour values. Also rejects NaN and Infinity. */
    protected static Double requireRange(Double value, double min, double max, String field)
            throws PayrollCalculationException {
        if (value == null || !Double.isFinite(value) || value < min || value > max) {
            throw new PayrollCalculationException(
                    String.format("%s must be between %.2f and %.2f.", field, min, max));
        }
        return value;
    }

    private static double round(double amount) {
        return Math.round(amount * 100.0) / 100.0;
    }

    // ---------- Payroll ----------

    public final void prepareTask(TaxCalculator calculator, StringBuffer log) {
        this.taxCalculator = calculator;
        this.payrollLog = log;
        this.lastResult = null;
    }

    /** Common last part of every computePay(): tax, deductions, net salary. */
    protected final Double buildResult(double gross, double deductions)
            throws PayrollCalculationException {
        if (taxCalculator == null) {
            throw new PayrollCalculationException("Tax calculator has not been supplied.");
        }
        double roundedGross = round(gross);
        double tax = round(taxCalculator.calculateTax(roundedGross));
        double other = round(deductions);
        Double net = round(roundedGross - tax - other);
        if (net < 0) {
            throw new PayrollCalculationException("Deductions exceed salary after tax.");
        }
        lastResult = PayrollResult.success(employeeId, name, getEmployeeType(),
                roundedGross, tax, other, net);
        return net;
    }

    /** One line is built from several appends, so the whole group is synchronized. */
    private void writeLog(String message) {
        synchronized (payrollLog) {
            payrollLog.append('[').append(Thread.currentThread().getName())
                      .append(" | priority ").append(Thread.currentThread().getPriority())
                      .append("] ").append(employeeId).append(' ')
                      .append(message).append('\n');
        }
    }

    @Override
    public final void run() {
        try {
            writeLog("STARTED");
            Thread.sleep(SIMULATED_WORK_MS);   // makes the overlap of threads visible
            Double net = computePay();
            writeLog(String.format("SUCCESS net=%.2f", net));
        } catch (PayrollCalculationException e) {
            fail(e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fail("Task was interrupted.");
        } catch (RuntimeException e) {
            fail("Unexpected error: " + e.getMessage());
        } finally {
            writeLog("FINISHED");
        }
    }

    private void fail(String reason) {
        lastResult = PayrollResult.failure(employeeId, name, getEmployeeType(), reason);
        writeLog("FAILED " + reason);
    }

    // ---------- Abstract and overridable behaviour ----------

    public abstract String getEmployeeType();

    public boolean isExecutive() {
        return false;
    }

    // ---------- Getters and setters ----------

    public String getEmployeeId() { return employeeId; }
    public String getName() { return name; }
    public String getTaxId() { return taxId; }
    public PayrollResult getLastResult() { return lastResult; }

    public final void setName(String name) throws PayrollCalculationException {
        this.name = formatName(name);
    }

    public final void setTaxId(String taxId) throws PayrollCalculationException {
        this.taxId = normaliseTaxId(taxId);
    }

    @Override
    public String toString() {
        return String.format("%s | %s | %s | Tax ID: %s", employeeId, name, getEmployeeType(), taxId);
    }
}
```

### 2.7 `PermanentEmployee.java`

Package `enterprise.workers`. Location: `src/enterprise/workers/PermanentEmployee.java`

```java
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
```

### 2.8 `Contractor.java`

Package `enterprise.workers`. Location: `src/enterprise/workers/Contractor.java`

```java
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
```

### 2.9 `PayrollProcessor.java`

Package `enterprise.payroll`. Location: `src/enterprise/payroll/PayrollProcessor.java`

```java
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
```

### 2.10 `Main.java`

Package `enterprise.payroll`. Location: `src/enterprise/payroll/Main.java`

```java
package enterprise.payroll;

import enterprise.exceptions.InvalidTaxBracketException;
import enterprise.exceptions.PayrollCalculationException;
import enterprise.workers.Contractor;
import enterprise.workers.Employee;
import enterprise.workers.PermanentEmployee;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Scanner;

/** Console menu: reads input and prints output. */
public class Main {
    private final Scanner scanner = new Scanner(System.in);
    private final PayrollProcessor processor;

    private Main(PayrollProcessor processor) {
        this.processor = processor;
    }

    public static void main(String[] args) {
        try {
            new Main(new PayrollProcessor(new TaxCalculator())).runMenu();
        } catch (InvalidTaxBracketException e) {
            System.out.println("Tax configuration error: " + e.getMessage());
        }
    }

    private void runMenu() {
        boolean running = true;
        while (running) {
            printMenu();
            try {
                running = handleChoice(readLine("Enter your choice: ").trim());
            } catch (PayrollCalculationException e) {
                System.out.println("Error: " + e.getMessage());
            } catch (NoSuchElementException e) {
                System.out.println("\nInput closed. Exiting.");
                running = false;
            } finally {
                System.out.println("--- Operation finished ---");
            }
        }
        scanner.close();
    }

    private void printMenu() {
        System.out.println("\n========== ENTERPRISE PAYROLL SYSTEM ==========\n");
        System.out.println("1. Add Permanent Employee");
        System.out.println("2. Add Contractor");
        System.out.println("3. View All Employees");
        System.out.println("4. Search Employee by ID");
        System.out.println("5. Calculate Individual Salary");
        System.out.println("6. Execute Monthly Payroll");
        System.out.println("7. View Payroll Execution Log");
        System.out.println("8. View Employee Statistics");
        System.out.println("9. Exit\n");
    }

    private boolean handleChoice(String choice) throws PayrollCalculationException {
        switch (choice) {
            case "1" -> addPermanent();
            case "2" -> addContractor();
            case "3" -> viewAll();
            case "4" -> search();
            case "5" -> calculateIndividual();
            case "6" -> executePayroll();
            case "7" -> viewLog();
            case "8" -> viewStatistics();
            case "9" -> {
                System.out.println("Goodbye!");
                return false;
            }
            default -> System.out.println("Invalid choice. Enter a number from 1 to 9.");
        }
        return true;
    }

    private void addPermanent() throws PayrollCalculationException {
        String name = readLine("Name: ");
        String taxId = readTaxId();
        Double salary = readDouble("Monthly basic salary: ");
        boolean bonus = readYesNo("Bonus eligible (y/n): ");
        Double deduction = readDouble("Other monthly deduction: ");
        boolean executive = readYesNo("Executive (y/n): ");
        save(new PermanentEmployee(name, taxId, salary, bonus, deduction, executive));
    }

    private void addContractor() throws PayrollCalculationException {
        String name = readLine("Name: ");
        String taxId = readTaxId();
        Double rate = readDouble("Hourly rate: ");
        Double hours = readDouble("Hours worked this month: ");
        Double deduction = readDouble("Contract deduction: ");
        save(new Contractor(name, taxId, rate, hours, deduction));
    }

    private String readTaxId() throws PayrollCalculationException {
        String taxId = Employee.normaliseTaxId(readLine("Tax ID (TX-123456-AB): "));
        processor.ensureTaxIdUnused(taxId);
        return taxId;
    }

    private void save(Employee employee) throws PayrollCalculationException {
        processor.addEmployee(employee);
        System.out.println("Added successfully. Employee ID: " + employee.getEmployeeId());
    }

    private void viewAll() {
        List<Employee> employees = processor.getEmployees();
        if (employees.isEmpty()) {
            System.out.println("No employees registered.");
        }
        for (Employee employee : employees) {
            System.out.println(employee);
        }
    }

    private void search() {
        Employee employee = processor.findById(readLine("Employee ID: "));
        System.out.println(employee == null ? "Employee not found." : employee);
    }

    /** Nested try: the outer block covers the lookup, the inner one the calculation. */
    private void calculateIndividual() {
        try {
            Employee employee = processor.findById(readLine("Employee ID: "));
            if (employee == null) {
                System.out.println("Employee not found.");
                return;
            }
            try {
                System.out.println(processor.calculateIndividual(employee));
            } catch (PayrollCalculationException e) {
                System.out.println("Calculation failed: " + e.getMessage());
            } finally {
                System.out.println("Calculation attempt completed.");
            }
        } catch (RuntimeException e) {
            if (e instanceof NoSuchElementException) {
                throw e;                    // let the menu loop handle closed input
            }
            System.out.println("Unexpected error: " + e.getMessage());
        }
    }

    private void executePayroll() {
        List<PayrollResult> results = processor.executeMonthlyPayroll();
        if (results.isEmpty()) {
            System.out.println("No employees to process.");
            return;
        }
        System.out.println("\n---------- MONTHLY PAYROLL REPORT ----------");
        for (PayrollResult result : results) {
            System.out.println(result);
        }
        PayrollProcessor.PayrollSummary summary = PayrollProcessor.summarise(results);
        System.out.println("\nTotal employees processed : " + summary.getProcessed());
        System.out.println("Failed                    : " + summary.getFailed());
        System.out.printf("Total gross payroll       : %.2f%n", summary.getGross());
        System.out.printf("Total tax collected       : %.2f%n", summary.getTax());
        System.out.printf("Total other deductions    : %.2f%n", summary.getDeductions());
        System.out.printf("Total net payroll         : %.2f%n", summary.getNet());
        System.out.println("Payroll status            : " + summary.getStatus());
    }

    private void viewLog() {
        String log = processor.getLog();
        System.out.println(log.isEmpty() ? "The log is empty." : log);
    }

    private void viewStatistics() {
        int permanent = 0;
        int contractors = 0;
        int executives = 0;
        for (Employee employee : processor.getEmployees()) {
            if (employee instanceof PermanentEmployee) {
                permanent++;
            } else if (employee instanceof Contractor) {
                contractors++;
            }
            if (employee.isExecutive()) {
                executives++;
            }
        }
        System.out.println("Employee instances created : " + Employee.getEmployeeCount());
        System.out.println("Permanent employees        : " + permanent);
        System.out.println("Contractors                : " + contractors);
        System.out.println("Executives                 : " + executives);
        System.out.println("Payroll runs               : " + processor.getPayrollRuns());
    }

    private String readLine(String prompt) {
        System.out.print(prompt);
        return scanner.nextLine();
    }

    /** Repeats until a number is typed. Range checks are done by the employee setters. */
    private Double readDouble(String prompt) {
        while (true) {
            try {
                return Double.valueOf(readLine(prompt).trim());
            } catch (NumberFormatException e) {
                System.out.println("Please enter a number, for example 45000.");
            }
        }
    }

    private boolean readYesNo(String prompt) {
        while (true) {
            String answer = readLine(prompt).trim();
            if (answer.equalsIgnoreCase("y")) {
                return true;
            }
            if (answer.equalsIgnoreCase("n")) {
                return false;
            }
            System.out.println("Please enter y or n.");
        }
    }
}
```

### 2.11 `SelfTest.java`

Package `enterprise.payroll`. Location: `src/enterprise/payroll/SelfTest.java`

```java
package enterprise.payroll;

import enterprise.exceptions.InvalidTaxBracketException;
import enterprise.exceptions.PayrollCalculationException;
import enterprise.workers.Contractor;
import enterprise.workers.PermanentEmployee;
import java.util.List;

/** Added class: runs the 13 required test cases without any external library. */
public class SelfTest {
    private static int failures = 0;

    private static void check(String testName, boolean condition) {
        System.out.println((condition ? "PASS  " : "FAIL  ") + testName);
        if (!condition) {
            failures++;
        }
    }

    public static void main(String[] args)
            throws InvalidTaxBracketException, PayrollCalculationException {
        PayrollProcessor processor = new PayrollProcessor(new TaxCalculator());
        PermanentEmployee asha =
                new PermanentEmployee("asha rao", "TX-123456-AB", 80_000.0, true, 1_000.0, true);
        Contractor ravi = new Contractor("Ravi Kumar", "TX-654321-CD", 500.0, 160.0, 2_000.0);
        processor.addEmployee(asha);
        processor.addEmployee(ravi);

        check("T1 add permanent employee", processor.findById("ENT-1001") == asha);
        check("T2 add contractor", processor.findById("ENT-1002") == ravi);
        check("T3 permanent net = 80800", processor.calculateIndividual(asha).getNetSalary() == 80_800.0);
        check("T4 contractor net = 71000", processor.calculateIndividual(ravi).getNetSalary() == 71_000.0);
        check("T5 valid tax ID", isValidTaxId(" tx-111111-zz "));
        check("T6 invalid tax ID", !isValidTaxId("TX-12A456-AB"));
        check("T7 invalid salary rejected", rejectsSalary(-5.0) && rejectsSalary(Double.NaN));
        check("T8 invalid tax bracket rejected", rejectsBrackets());
        check("T9 overloaded bonus",
                asha.calculateBonus(80_000) == 8_000 && asha.calculateBonus(80_000, 20) == 16_000);

        List<PayrollResult> results = processor.executeMonthlyPayroll();
        check("T10 concurrent tasks all succeed",
                results.size() == 2 && results.stream().allMatch(PayrollResult::isSuccessful));
        check("T11 log lines complete", isLogWellFormed(processor.getLog()));
        check("T12 unknown employee", processor.findById("ENT-9999") == null);

        PayrollProcessor.PayrollSummary summary = PayrollProcessor.summarise(results);
        check("T13 totals", summary.getGross() == 176_000.0 && summary.getTax() == 17_200.0
                && summary.getDeductions() == 7_000.0 && summary.getNet() == 151_800.0);

        System.out.println(failures == 0 ? "All tests passed." : failures + " test(s) failed.");
    }

    private static boolean isValidTaxId(String taxId) {
        try {
            PermanentEmployee.normaliseTaxId(taxId);
            return true;
        } catch (PayrollCalculationException e) {
            return false;
        }
    }

    private static boolean rejectsSalary(double salary) {
        try {
            new PermanentEmployee("Test User", "TX-000000-AA", salary, false, 0.0, false);
            return false;
        } catch (PayrollCalculationException e) {
            return true;
        }
    }

    private static boolean rejectsBrackets() {
        try {
            new TaxCalculator(new double[] {0, 50_000, 40_000}, new Double[] {0.0, 0.1, 0.2});
            return false;
        } catch (InvalidTaxBracketException e) {
            return true;
        }
    }

    /** Every line is either a run marker or a complete "[thread] ID message" entry. */
    private static boolean isLogWellFormed(String log) {
        int finished = 0;
        for (String line : log.split("\n")) {
            if (line.startsWith("===")) {
                continue;
            }
            if (!line.matches("\\[[^\\]]+\\] ENT-\\d+ (STARTED|SUCCESS.*|FINISHED)")) {
                return false;
            }
            if (line.endsWith("FINISHED")) {
                finished++;
            }
        }
        return finished == 2;
    }
}
```

## Stage 3: IntelliJ IDEA setup

1. Install IntelliJ IDEA (the free Community features are enough).
2. Unzip the project.
3. Choose **Open** and select the `EnterprisePayrollSystem` folder (the one that contains `src`).
4. Go to **File → Project Structure → Project**. Set **SDK** to JDK 17 or later (use **Download JDK** if none is listed) and set the language level to 17.
5. In the Project panel, right-click `src` → **Mark Directory as → Sources Root**. Skip this if the folder is already blue.
6. If asked for a compiler output folder, set it to `EnterprisePayrollSystem/out` in the same window.
7. Open `enterprise/payroll/Main.java` and click the green triangle beside `main`.
8. Run `SelfTest.java` the same way to see the 13 tests.

From a terminal inside the project folder (macOS or Linux):

```bash
javac -d out $(find src -name "*.java")
java -cp out enterprise.payroll.Main
java -cp out enterprise.payroll.SelfTest
```

## Stage 4: Sample executions

Captured from a real run. The repeated menu is shown once. Thread order in the log can differ on your machine.

### Menu

```text
========== ENTERPRISE PAYROLL SYSTEM ==========

1. Add Permanent Employee
2. Add Contractor
3. View All Employees
4. Search Employee by ID
5. Calculate Individual Salary
6. Execute Monthly Payroll
7. View Payroll Execution Log
8. View Employee Statistics
9. Exit
```

### Add permanent employee

```text
Enter your choice: 1
Name: asha rao
Tax ID (TX-123456-AB): TX-123456-AB
Monthly basic salary: 80000
Bonus eligible (y/n): y
Other monthly deduction: 1000
Executive (y/n): y
Added successfully. Employee ID: ENT-1001
```

### Add contractor (with a non-numeric entry)

```text
Enter your choice: 2
Name: ravi kumar
Tax ID (TX-123456-AB): TX-654321-CD
Hourly rate: abc
Please enter a number, for example 45000.
Hourly rate: 500
Hours worked this month: 160
Contract deduction: 2000
Added successfully. Employee ID: ENT-1002
```

### View all employees

```text
Enter your choice: 3
ENT-1001 | Asha Rao | Permanent | Tax ID: TX-123456-AB | Basic: 80000.00 | Bonus: Yes | Deduction: 1000.00 | Executive: Yes
ENT-1002 | Ravi Kumar | Contractor | Tax ID: TX-654321-CD | Rate: 500.00 | Hours: 160.00 | Deduction: 2000.00
```

### Search: found

```text
Enter your choice: 4
Employee ID: ent-1001
ENT-1001 | Asha Rao | Permanent | Tax ID: TX-123456-AB | Basic: 80000.00 | Bonus: Yes | Deduction: 1000.00 | Executive: Yes
```

### Search: not found

```text
Enter your choice: 4
Employee ID: ENT-9999
Employee not found.
```

### Individual salary

```text
Enter your choice: 5
Employee ID: ENT-1002
ENT-1002 | Ravi Kumar | Contractor | Gross: 80000.00 | Tax: 7000.00 | Deductions: 2000.00 | Net: 71000.00 | SUCCESS
Calculation attempt completed.
```

### Monthly payroll

```text
Enter your choice: 6

---------- MONTHLY PAYROLL REPORT ----------
ENT-1001 | Asha Rao | Permanent | Gross: 96000.00 | Tax: 10200.00 | Deductions: 5000.00 | Net: 80800.00 | SUCCESS
ENT-1002 | Ravi Kumar | Contractor | Gross: 80000.00 | Tax: 7000.00 | Deductions: 2000.00 | Net: 71000.00 | SUCCESS

Total employees processed : 2
Failed                    : 0
Total gross payroll       : 176000.00
Total tax collected       : 17200.00
Total other deductions    : 7000.00
Total net payroll         : 151800.00
Payroll status            : COMPLETED SUCCESSFULLY
```

### Execution log

```text
Enter your choice: 7
=== PAYROLL RUN 1 BEGIN ===
[Payroll-ENT-1001 | priority 10] ENT-1001 STARTED
[Payroll-ENT-1002 | priority 5] ENT-1002 STARTED
[Payroll-ENT-1001 | priority 10] ENT-1001 SUCCESS net=80800.00
[Payroll-ENT-1001 | priority 10] ENT-1001 FINISHED
[Payroll-ENT-1002 | priority 5] ENT-1002 SUCCESS net=71000.00
[Payroll-ENT-1002 | priority 5] ENT-1002 FINISHED
=== PAYROLL RUN 1 END ===
```

### Statistics

```text
Enter your choice: 8
Employee instances created : 2
Permanent employees        : 1
Contractors                : 1
Executives                 : 1
Payroll runs               : 1
```

### Invalid tax ID

```text
Enter your choice: 1
Name: Bad
Tax ID (TX-123456-AB): XX-1
Error: Invalid tax ID. Expected format: TX-123456-AB
```

### Contractor whose deduction is too large

```text
Enter your choice: 2
Name: Meena
Tax ID (TX-123456-AB): TX-222222-EF
Hourly rate: 100
Hours worked this month: 10
Contract deduction: 5000
Added successfully. Employee ID: ENT-1003
```

### Payroll with one failure

```text
Enter your choice: 6

---------- MONTHLY PAYROLL REPORT ----------
ENT-1001 | Asha Rao | Permanent | Gross: 96000.00 | Tax: 10200.00 | Deductions: 5000.00 | Net: 80800.00 | SUCCESS
ENT-1002 | Ravi Kumar | Contractor | Gross: 80000.00 | Tax: 7000.00 | Deductions: 2000.00 | Net: 71000.00 | SUCCESS
ENT-1003 | Meena | Contractor | FAILED: Deductions exceed salary after tax.

Total employees processed : 2
Failed                    : 1
Total gross payroll       : 176000.00
Total tax collected       : 17200.00
Total other deductions    : 7000.00
Total net payroll         : 151800.00
Payroll status            : COMPLETED WITH ERRORS
```

### Invalid menu choice

```text
Enter your choice: hello
Invalid choice. Enter a number from 1 to 9.
```

### Exit

```text
Enter your choice: 9
Goodbye!
```

## Stage 5: Test cases

Start with an empty system and add these two, in this order:

- **E1**: Asha Rao, `TX-123456-AB`, basic 80000, bonus y, deduction 1000, executive y
- **E2**: Ravi Kumar, `TX-654321-CD`, rate 500, hours 160, deduction 2000

| # | Test | Input | Expected output | What to verify |
|---|---|---|---|---|
| 1 | Add permanent | E1 | ID `ENT-1001` | Appears in option 3 |
| 2 | Add contractor | E2 | ID `ENT-1002` | Appears in option 3 |
| 3 | Permanent salary | Option 5, `ENT-1001` | Gross 96000, tax 10200, deductions 5000, net 80800 | Matches hand calculation |
| 4 | Contractor salary | Option 5, `ENT-1002` | Gross 80000, tax 7000, deductions 2000, net 71000 | Matches hand calculation |
| 5 | Valid tax ID | ` tx-111111-zz ` | Accepted | Stored in capitals, without spaces |
| 6 | Invalid tax ID | `TX-12A456-AB` | Invalid tax ID error | Menu returns |
| 7 | Invalid salary | -5 or `NaN` | Range error | Nobody is added, no ID is used up |
| 8 | Invalid bracket | Limits 0, 50000, 40000 | `InvalidTaxBracketException` | Run `SelfTest` |
| 9 | Overloaded bonus | 80000; 80000 and 20 | 8000; 16000 | Run `SelfTest` |
| 10 | Concurrency | Option 6 | Both SUCCESS | Log shows both STARTED before either finishes (usual, not guaranteed) |
| 11 | Synchronized log | Option 7 | Whole lines only | No mixed or broken lines |
| 12 | Not found | `ENT-9999` | Employee not found. | No crash |
| 13 | Totals | Option 6 | Gross 176000, tax 17200, deductions 7000, net 151800 | Sum of the two rows |

All 13 `SelfTest` checks passed on JDK 21 compiled with `-source 17 -target 17`. It has not been run on a JDK 17 installation or inside IntelliJ.

## Stage 6: Requirement checklist

| Requirement | Where |
|---|---|
| Java 17, console, no libraries or database | All files |
| Package structure | `enterprise.payroll`, `.workers`, `.exceptions` |
| Encapsulation, getters, setters, validation | `Employee`, `PermanentEmployee`, `Contractor` setters; `requireRange` |
| Abstract class | `Employee` |
| Inheritance | `PermanentEmployee`, `Contractor` |
| Interfaces | `Payable`; `Employee implements Payable, Runnable` |
| Polymorphism, dynamic dispatch | `computePay()` overrides; called in `Employee.run`, `PayrollProcessor.calculateIndividual` |
| Parameterized constructors, `super()` | Both subclass constructors |
| Overloading | `PermanentEmployee.calculateBonus` (two versions), used in `computePay` |
| Static counter | `Employee.employeeCount`, `register`, `getEmployeeCount` |
| Final company prefix | `Employee.COMPANY_PREFIX` |
| `Double`, autoboxing, unboxing | `TaxCalculator.calculateTax`, `PayrollSummary.add`, `Contractor.computePay` |
| Add permanent / contractor | `Main.addPermanent`, `addContractor`, `PayrollProcessor.addEmployee` |
| Unique automatic IDs | `Employee.register` |
| View, search, `ArrayList` | `Main.viewAll`, `search`; `PayrollProcessor.findById`, `employees` |
| Required employee details | Fields of the three employee classes; `getEmployeeType` |
| Permanent and contractor salary logic | `computePay` in each; `Employee.buildResult` |
| Separate configurable tax class | `TaxCalculator(double[], Double[])` |
| Validation, no negative net | Setters, `TaxCalculator.validate`, `buildResult` |
| Two custom checked exceptions, messages | `enterprise.exceptions` |
| try-catch-finally | `Main.runMenu`, `Employee.run` |
| Nested try-catch | `Main.calculateIndividual` |
| Invalid input never crashes | `Main.readDouble`, `readYesNo`, `handleChoice`, `runMenu` |
| Tax ID validation, parsing | `Employee.normaliseTaxId`, `formatName` |
| Shared `StringBuffer`, synchronization | `PayrollProcessor.payrollLog`; `Employee.writeLog`, `appendRunMarker` |
| Runnable, `Thread` objects, names | `Employee.run`; `PayrollProcessor.executeMonthlyPayroll` |
| `MAX_PRIORITY` for executives | `executeMonthlyPayroll`, `isExecutive` |
| Exceptions inside worker threads | `Employee.run`, `fail` |
| Wait for all threads | `PayrollProcessor.waitForAll` |
| Nine menu options | `Main.printMenu`, `handleChoice` |
| Report columns and status | `PayrollResult.toString`, `Main.executePayroll` |
| Totals | `PayrollProcessor.summarise`, `PayrollSummary` |
| Testing | `SelfTest`, Stage 5 |

## Stage 7: Concepts, explained for your viva

- **Encapsulation:** fields are private, so changes go through setters that reject bad values.
- **Abstraction:** `Employee` says every employee can be paid, but leaves the method to the subclass.
- **Inheritance:** both subclasses reuse name, tax ID, ID generation and threading.
- **Polymorphism:** `employee.computePay()` runs the version belonging to the actual object, decided at run time.
- **Interface:** `Payable` describes what an object can do; `Runnable` lets a `Thread` run it.
- **Static and final:** one counter is shared by all employees; the company prefix cannot change.
- **Exceptions:** invalid data throws a custom exception, which is caught and reported. `finally` runs either way.
- **Strings:** `trim`, `toUpperCase`, `split`, `startsWith`, `charAt` and `length` clean and check input.
- **Multithreading:** all threads are started first, then `join()` waits for each. Calling `run()` directly would not create a new thread.
- **Synchronization:** `StringBuffer` makes each `append` safe, but one log line uses several appends, so a `synchronized` block keeps them together.
- **Priority:** only a hint to the scheduler. An executive's thread may still finish later.
