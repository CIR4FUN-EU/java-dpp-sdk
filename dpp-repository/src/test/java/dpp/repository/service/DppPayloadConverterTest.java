package dpp.repository.service;
import dpp.repository.api.response.*;
import dpp.repository.api.error.*;
import dpp.repository.api.tracing.*;
import dpp.repository.api.openapi.*;
import dpp.repository.service.*;
import dpp.repository.repository.*;
import dpp.repository.repository.impl.memory.*;
import dpp.repository.repository.impl.postgres.*;
import dpp.repository.profile.*;
import dpp.repository.security.*;
import dpp.repository.config.*;
import dpp.repository.bootstrap.*;
import dpp.repository.error.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import dpp.repository.testsupport.DemoDppFactory;
import dpp.repository.profile.RepositoryProfiles;
import dpp.repository.profile.RepositoryProfilesTestFactory;
import dpp.repo.payloads.DppRepresentation;
import dpp.repo.payloads.DppStatusCode;
import dppsdk.core.transport.json.DppJsonCodec;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DppPayloadConverterTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final DppJsonCodec codec = new DppJsonCodec();
    private final DppPayloadConverter converter = new DppPayloadConverter(codec,
            RepositoryProfilesTestFactory.defaults(),
            mapper);

    @Test
    void fullAndCompressedRepresentationsRoundTripThroughProfileValidation() throws Exception {
        var passport = new DemoDppFactory().createValidBedDpp().asDigitalProductPassport();
        var full = converter.parse(codec.toExpandedJson(passport), DppRepresentation.FULL);
        var compressed = converter.parse(codec.toCompressedJson(passport), DppRepresentation.COMPRESSED);

        assertEquals(passport.getDppHeader().getDigitalProductPassportId(),
                full.getDppHeader().getDigitalProductPassportId());
        assertEquals(passport.getDppHeader().getDigitalProductPassportId(),
                compressed.getDppHeader().getDigitalProductPassportId());
        assertEquals(converter.represent(passport, DppRepresentation.FULL),
                converter.represent(full, DppRepresentation.FULL));
        assertEquals(converter.represent(passport, DppRepresentation.COMPRESSED),
                converter.represent(compressed, DppRepresentation.COMPRESSED));
        assertTrue(converter.sameCanonicalContent(full, compressed));
    }

    @Test
    void compressedModeRejectsExpandedWirePayloadWithExistingErrorCode() throws Exception {
        var passport = new DemoDppFactory().createValidBedDpp().asDigitalProductPassport();

        RepoApiException error = assertThrows(RepoApiException.class,
                () -> converter.parse(codec.toExpandedJson(passport), DppRepresentation.COMPRESSED));

        assertEquals(DppStatusCode.ClientErrorBadRequest, error.statusCode());
        assertEquals("INVALID_REPRESENTATION", error.errorCode());
    }

    @Test
    void malformedJsonAndExpandedElementMetadataKeepTheirExistingHandling() throws Exception {
        RepoApiException error = assertThrows(RepoApiException.class,
                () -> converter.readTree("{malformed"));

        assertEquals(DppStatusCode.ClientErrorBadRequest, error.statusCode());
        assertEquals("MALFORMED_JSON", error.errorCode());
        assertTrue(converter.containsExpandedDataElementMetadata(
                mapper.readTree("{\"nested\":[{\"objectType\":\"DataElement\"}]}")));
        assertFalse(converter.containsExpandedDataElementMetadata(
                mapper.readTree("{\"value\":\"compressed\",\"children\":[]}")));
    }

    @Test
    void canonicalComparisonRetainsNumericMagnitudeAndArrayOrderSemantics() throws Exception {
        var left = mapper.readTree("{\"n\":1,\"a\":[\"x\",\"y\"]}");
        var same = mapper.readTree("{\"a\":[\"x\",\"y\"],\"n\":1.0}");
        var reordered = mapper.readTree("{\"n\":1.0,\"a\":[\"y\",\"x\"]}");

        assertTrue(converter.sameJsonValue(left, same));
        assertFalse(converter.sameJsonValue(left, reordered));
    }
}
