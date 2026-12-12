package io.jenkins.plugins.awarely;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class FleetCapacityTest {
    private static byte[] inventory(int count) {
        String item =
                "{\"type\":\"library\",\"name\":\"example\",\"version\":\"1.2.3\",\"purl\":\"pkg:npm/example@1.2.3\",\"properties\":[{\"name\":\"awarely:evidence\",\"value\":\"imported-sbom\"}]}";
        String prefix = "{\"bomFormat\":\"CycloneDX\",\"specVersion\":\"1.6\",\"components\":[";
        return (prefix + (item + ",").repeat(count - 1) + item + "]}").getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void largeInventoryDoesNotEnlargeTheReceiptLimit() throws Exception {
        byte[] bytes = inventory(50_000);
        assertTrue(bytes.length > BoundedJson.LIMIT);
        assertThrows(IOException.class, () -> BoundedJson.read(bytes));
        var result = ScanResult.local("qa", "existing", "local", "", bytes, false);
        assertEquals(50_000, result.getComponents());
        assertTrue(result.isIncomplete());
        assertThrows(
                IOException.class, () -> ScanResult.local("qa", "existing", "local", "", inventory(50_001), false));
    }

    @Test
    void readsLargeDecodedEvidenceWithinTheControllerBudget() throws Exception {
        String item = "\"" + "x".repeat(8192) + "\"";
        byte[] report = ("{\"entries\":[" + (item + ",").repeat(3600) + item + "]}").getBytes(StandardCharsets.UTF_8);
        assertTrue(report.length > 24 * 1024 * 1024);
        assertEquals(3601, BoundedJson.readReport(report).path("entries").size());
    }

    @Test
    void malformedAndOversizedInputDoesNotBecomeAResult() {
        for (String invalid : new String[] {"{\"a\":1,\"a\":2}", "{}{}", "{\"components\":["}) {
            assertThrows(IOException.class, () -> BoundedJson.readInventory(invalid.getBytes(StandardCharsets.UTF_8)));
        }
        assertThrows(IOException.class, () -> BoundedJson.readReport(new byte[BoundedJson.CHECK_LIMIT + 1]));
        assertThrows(IOException.class, () -> BoundedJson.readInventory(new byte[BoundedJson.INVENTORY_LIMIT + 1]));
    }
}
