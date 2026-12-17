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
