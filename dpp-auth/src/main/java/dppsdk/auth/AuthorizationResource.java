package dppsdk.auth;

/** Stored or validated DPP identity and its economic operator. */
public record AuthorizationResource(String dppId, String organization) {
    public AuthorizationResource {
        if (dppId == null || dppId.isBlank() || organization == null || organization.isBlank()) {
            throw new IllegalArgumentException("Access resource is incomplete");
        }
    }
}
