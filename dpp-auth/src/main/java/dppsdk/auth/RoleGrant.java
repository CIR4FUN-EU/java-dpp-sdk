package dppsdk.auth;

import java.util.Objects;
import java.util.Set;

/** Field paths one role may read and write within its scope. See {@link FieldAccess} for the path syntax. */
public record RoleGrant(AccessScope scope, Set<String> read, Set<String> write) {
    public RoleGrant {
        Objects.requireNonNull(scope, "scope");
        read = Set.copyOf(read);
        write = Set.copyOf(write);
    }
}
