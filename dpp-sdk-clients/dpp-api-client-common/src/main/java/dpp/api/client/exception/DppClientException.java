package dpp.api.client.exception;

/**
 * Base runtime exception for DPP API client failures.
 */
public class DppClientException extends RuntimeException {
    public DppClientException(String message) {
        super(message);
    }

    public DppClientException(String message, Throwable cause) {
        super(message, cause);
    }
}
