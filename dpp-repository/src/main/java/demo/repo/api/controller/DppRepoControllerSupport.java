package demo.repo.api.controller;

import demo.repo.error.RepoApiException;
import demo.repo.api.response.ApiResponseFactory;
import demo.repo.service.DppRepoService;
import dpp.repo.payloads.DppRepresentation;
import dpp.repo.payloads.DppStatusCode;

abstract class DppRepoControllerSupport {
    protected static final String API_PREFIX = "/v1";
    protected static final String INTERNAL_PREFIX = "/internal";
    protected static final String SEEDED_DPP_ID = "49192c87-20c8-4b6f-88de-48b56ca4c211";
    protected static final String SEEDED_PRODUCT_ID = "04012345678901";

    protected final DppRepoService repoService;
    protected final ApiResponseFactory responseFactory;

    DppRepoControllerSupport(DppRepoService repoService, ApiResponseFactory responseFactory) {
        this.repoService = repoService;
        this.responseFactory = responseFactory;
    }

    protected DppRepresentation parseRepresentation(String value) {
        try {
            return DppRepresentation.fromQuery(value);
        } catch (IllegalArgumentException exception) {
            throw new RepoApiException(DppStatusCode.ClientErrorBadRequest,
                    "INVALID_REPRESENTATION", exception.getMessage());
        }
    }
}
