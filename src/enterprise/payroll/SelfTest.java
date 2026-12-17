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
