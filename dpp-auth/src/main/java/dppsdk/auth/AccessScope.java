package dppsdk.auth;

/** Which passports a role's grant covers. */
public enum AccessScope {
    /** Only passports whose economic operator is one of the actor's organizations. */
    OWN_ORGANIZATION,
    /** Every passport, regardless of its economic operator. */
    ANY
}
