package dppsdk.auth;

/** Raised when a change touches fields outside the actor's write grant. */
public class AccessDeniedException extends RuntimeException {
    public AccessDeniedException(String message) {
        super(message);
    }
}
