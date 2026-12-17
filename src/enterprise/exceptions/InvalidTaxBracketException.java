package enterprise.exceptions;

/** Checked exception for a wrongly configured tax bracket table. */
public class InvalidTaxBracketException extends Exception {
    private static final long serialVersionUID = 1L;

    public InvalidTaxBracketException(String message) {
        super(message);
    }
}
