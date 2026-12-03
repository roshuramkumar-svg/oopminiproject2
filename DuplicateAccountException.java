package lumen;

// EXCEPTIONS: Reports when an account name or email is already taken.
public final class DuplicateAccountException extends Exception {
    private static final long serialVersionUID = 1L;

    // EXCEPTIONS: Creates the duplicate-account message.
    public DuplicateAccountException() {
        super("That username or email is already in use.");
    }
}
