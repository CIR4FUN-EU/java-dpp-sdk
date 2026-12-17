package dppsdk.auth;

import java.util.Set;

/**
 * Field access an actor holds on one passport, combined over all roles whose scope covers it.
 * The {@code owner*} sets contain only grants from {@link AccessScope#OWN_ORGANIZATION} roles.
 */
public record AccessGrant(Set<String> read, Set<String> write, Set<String> ownerRead, Set<String> ownerWrite) {
    public static final AccessGrant NONE = new AccessGrant(Set.of(), Set.of(), Set.of(), Set.of());

    public AccessGrant {
        read = Set.copyOf(read);
        write = Set.copyOf(write);
        ownerRead = Set.copyOf(ownerRead);
        ownerWrite = Set.copyOf(ownerWrite);
    }

    /**
     * Keeps only whole-document ({@code "*"}) and header grants. Element paths have meaning only within the policy's
     * semantic profile, so callers apply this to passports whose content specifications the profile does not support.
     */
    public AccessGrant wholeDocumentOnly() {
        return new AccessGrant(wholeDocument(read), wholeDocument(write), wholeDocument(ownerRead), wholeDocument(ownerWrite));
    }

    private static Set<String> wholeDocument(Set<String> paths) {
        return paths.stream().filter(path -> path.equals(FieldAccess.ALL) || path.startsWith(FieldAccess.HEADER_PREFIX))
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    public boolean canRead() { return !read.isEmpty(); }
    /** Withdrawing a passport requires an owning role that may write all of it. */
    public boolean canDelete() { return ownerWrite.contains(FieldAccess.ALL); }
    /** Lifecycle events are audit metadata of the owner. */
    public boolean canReadEvents() { return ownerRead.contains(FieldAccess.ALL); }
}
