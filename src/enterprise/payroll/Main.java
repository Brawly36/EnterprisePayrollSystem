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
