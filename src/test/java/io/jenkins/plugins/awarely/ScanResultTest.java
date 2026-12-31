package io.jenkins.plugins.awarely;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class ScanResultTest {
    static String report(String precision, String severity, String coverage, String unevaluated) {
        return """
        {"schemaVersion":1,"status":"complete",
         "coverage":{"inventoryCoverage":"%s","componentsSubmitted":1,"from":"2025-01-01T00:00:00Z","to":"2026-01-01T00:00:00Z","unevaluated":%s},
         "components":[{"ecosystem":"npm","name":"demo","version":"1.0.0"}],
         "matches":[{"cveId":"CVE-2026-12345","severity":"%s","components":[{"componentIndex":0,"precision":"%s"}]}],
         "summary":{"matchedCves":1,"componentMatches":1}}
        """.formatted(coverage, unevaluated, severity, precision);
    }

    private ScanResult parse(String report, String gate) throws IOException {
        return ScanResult.check("demo", "npm", "awarely/test", report.getBytes(StandardCharsets.UTF_8), gate);
    }

    @Test
    void standaloneAdvisoriesKeepTheirIdAndUseTheSameGateAsCves() throws Exception {
        String valid = report("version", "HIGH", "complete", "[]");
        for (String id : new String[] {"EUVD-2026-1", "EUVD-2026-12345", "GHSA-2345-6789-cfgh"}) {
            String advisory = valid.replace("CVE-2026-12345", id);
            var result = parse(advisory, "HIGH");
            assertEquals(id, result.getFindings().get(0).getId());
            assertTrue(result.isGateExceeded());
            assertFalse(parse(advisory, "CRITICAL").isGateExceeded());
        }
        for (String id : new String[] {"EUVD-26-12345", "EUVD-2026-", "EUVD-2026-ABC"}) {
            assertThrows(IOException.class, () -> parse(valid.replace("CVE-2026-12345", id), "HIGH"));
        }
    }

    @Test
    void componentCountsUseAllMatchesAndPreserveIndependentCoverageGaps() throws Exception {
        String mixed = """
            {"schemaVersion":1,"status":"complete",
             "coverage":{"inventoryCoverage":"complete","componentsSubmitted":2,
               "from":"2025-01-01T00:00:00Z","to":"2026-01-01T00:00:00Z","unevaluated":[
                {"componentIndex":0,"reason":"ECOSYSTEM_NOT_EVALUATED"}]},
             "components":[{"ecosystem":"npm","name":"demo","version":"1.0.0"},
                           {"ecosystem":"npm","name":"other","version":"2.0.0"}],
             "matches":[
              {"cveId":"EUVD-2026-7","severity":"CRITICAL","components":[
                {"componentIndex":0,"precision":"product"},{"componentIndex":1,"precision":"product"}]},
              {"cveId":"GHSA-2345-6789-cfgh","severity":"HIGH","components":[{"componentIndex":0,"precision":"version"}]},
              {"cveId":"CVE-2026-12345","severity":"HIGH","components":[{"componentIndex":0,"precision":"version"}]}],
             "summary":{"matchedCves":3,"componentMatches":4}}
            """;
        var result = parse(mixed, "CRITICAL");
        assertEquals(3, result.getMatchedCves());
        assertEquals(2, result.getVersionMatches());
        assertEquals(1, result.getConfirmedComponents());
        assertEquals(1, result.getProductOnlyComponents());
        assertEquals(1, result.getUnevaluated());
        assertTrue(result.isIncomplete());
        assertFalse(result.isGateExceeded());
        assertTrue(parse(mixed, "HIGH").isGateExceeded());
        assertNull(BuildComparisonTest.result().getConfirmedComponents());
    }

    @Test
    void countsIncludeVersionMatchesBeyondPreview() throws Exception {
        String full = new String(BuildComparisonTest.report("1.0.0", 101), StandardCharsets.UTF_8);
        String hint = "\"precision\":\"product\"";
        String version = "\"precision\":\"version\"";
        int last = full.lastIndexOf(version);
        var result = parse(full.substring(0, last).replace(version, hint) + full.substring(last), "HIGH");
        assertEquals(100, result.getFindings().size());
        assertEquals(1, result.getVersionMatches());
        assertTrue(result.isGateExceeded());
        assertEquals(1, result.getConfirmedComponents());
        assertEquals(0, result.getProductOnlyComponents());
    }

    @Test
    void gateRequiresVersionPrecisionAndConfiguredSeverity() throws Exception {
        assertTrue(parse(report("version", "HIGH", "complete", "[]"), "HIGH").isGateExceeded());
        assertFalse(
                parse(report("product", "CRITICAL", "complete", "[]"), "LOW").isGateExceeded());
        assertFalse(parse(report("version", "MEDIUM", "complete", "[]"), "HIGH").isGateExceeded());
        assertFalse(parse(report("version", "CRITICAL", "complete", "[]"), "REPORT_ONLY")
                .isGateExceeded());
    }

    @Test
    void incompleteAssessmentRemainsDistinctFromFindings() throws Exception {
        var partial = parse(report("version", "LOW", "partial", "[]"), "HIGH");
        assertTrue(partial.isIncomplete());
        assertFalse(partial.isGateExceeded());
        var unsupported = parse(
                report("version", "LOW", "complete", "[{\"componentIndex\":0,\"reason\":\"ECOSYSTEM_NOT_EVALUATED\"}]"),
                "HIGH");
        assertEquals(1, unsupported.getUnevaluated());
        assertTrue(unsupported.isIncomplete());
    }

    @Test
    void rejectAmbiguousAndInconsistentReports() {
        String valid = report("version", "HIGH", "complete", "[]");
        for (String bad : new String[] {
            valid.replace("\"componentIndex\":0", "\"componentIndex\":1"),
            valid.replace("\"componentMatches\":1", "\"componentMatches\":0"),
            valid.replace("\"status\":\"complete\"", "\"status\":\"complete\",\"status\":\"failed\""),
            valid.replace("version\"}", "guessed\"}"),
            valid + "{}",
            valid.replace("CVE-2026-12345", "javascript:alert(1)")
        }) assertThrows(IOException.class, () -> parse(bad, "HIGH"));
    }

    @Test
    void nugetAndGoPoliciesRetainVersionPrecisionAndIncompleteCoverage() throws Exception {
        for (String ecosystem : new String[] {"nuget", "go"}) {
            String confirmed = report("version", "HIGH", "complete", "[]").replace("\"npm\"", "\"" + ecosystem + "\"");
            var result = ScanResult.check(
                    "demo", "other", "awarely/test", confirmed.getBytes(StandardCharsets.UTF_8), "HIGH");
            assertTrue(result.isGateExceeded());
            assertFalse(result.isIncomplete());
            for (String reason : new String[] {
                "ADVISORY_RANGE_NOT_EVALUATED", "VERSION_SYNTAX_NOT_EVALUATED", "PACKAGE_IDENTITY_NOT_EVALUATED"
            }) {
                String unknown = report(
                                "product", "HIGH", "complete", "[{\"componentIndex\":0,\"reason\":\"" + reason + "\"}]")
                        .replace("\"npm\"", "\"" + ecosystem + "\"");
                var gap = ScanResult.check(
                        "demo", "other", "awarely/test", unknown.getBytes(StandardCharsets.UTF_8), "HIGH");
                assertFalse(gap.isGateExceeded());
                assertTrue(gap.isIncomplete());
                assertEquals(1, gap.getUnevaluated());
            }
        }
    }

    @Test
    void parserBoundsAndMissingCoverageFailClosed() throws Exception {
        assertThrows(IOException.class, () -> BoundedJson.read(new byte[BoundedJson.LIMIT + 1]));
        assertThrows(
                IOException.class,
                () -> BoundedJson.read(
                        ("{\"n\":" + "[".repeat(40) + "0" + "]".repeat(40) + "}").getBytes(StandardCharsets.UTF_8)));
        byte[] sbom = "{\"bomFormat\":\"CycloneDX\",\"specVersion\":\"1.6\",\"components\":[]}"
                .getBytes(StandardCharsets.UTF_8);
        assertTrue(ScanResult.local("demo", "existing", "local", "awarely/test", sbom, false)
                .isIncomplete());
    }
}
