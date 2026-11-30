package lumen;

// EXCEPTIONS: Reports invalid user input to the request handler.
public class ValidationException extends Exception {
    private static final long serialVersionUID = 1L;

    // EXCEPTIONS: Creates a validation error with a friendly message.
    public ValidationException(String message) {
        super(message);
    }
}