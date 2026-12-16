package dppsdk.auth;

import java.util.List;
import java.util.Objects;

import dppsdk.core.semantic.SemanticResolver;

/** Profile identity and supported content specifications paired with the core semantic resolver. */
public record SemanticProfileContext(String profileId, String profileVersion,
        List<String> supportedContentSpecificationIds, SemanticResolver resolver) {
    public SemanticProfileContext {
        if (profileId == null || profileId.isBlank() || profileVersion == null || profileVersion.isBlank()) {
            throw new IllegalArgumentException("Semantic profile identity is incomplete");
        }
        supportedContentSpecificationIds = List.copyOf(
                Objects.requireNonNull(supportedContentSpecificationIds, "supportedContentSpecificationIds"));
        if (supportedContentSpecificationIds.isEmpty()
                || supportedContentSpecificationIds.stream().anyMatch(id -> id == null || id.isBlank())
                || supportedContentSpecificationIds.stream().distinct().count() != supportedContentSpecificationIds.size()) {
            throw new IllegalArgumentException("Supported content specification IDs are invalid");
        }
        Objects.requireNonNull(resolver, "resolver");
    }

    /** Whether a passport declaring these content specifications belongs to this profile. */
    public boolean supports(List<String> contentSpecificationIds) {
        return contentSpecificationIds != null && !contentSpecificationIds.isEmpty()
                && contentSpecificationIds.stream().noneMatch(id -> id == null || id.isBlank())
                && contentSpecificationIds.stream().distinct().count() == contentSpecificationIds.size()
                && supportedContentSpecificationIds.containsAll(contentSpecificationIds);
    }
}
