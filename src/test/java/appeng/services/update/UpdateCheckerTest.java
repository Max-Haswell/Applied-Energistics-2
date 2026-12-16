package appeng.services.update;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class UpdateCheckerTest {

    @Test
    public void detectsANewerPublishedRelease() {
        assertTrue(UpdateChecker.isNewerRelease("rv3-beta-v1108-GTNH-v23", "v1108-GTNH-v24"));
    }

    @Test
    public void doesNotReportTheSameOrAnOlderRelease() {
        assertFalse(UpdateChecker.isNewerRelease("rv3-beta-v1108-GTNH-v23", "v1108-GTNH-v23"));
        assertFalse(UpdateChecker.isNewerRelease("rv3-beta-v1108-GTNH-v24", "v1108-GTNH-v23"));
    }

    @Test
    public void ignoresUnrecognizedOrMalformedVersions() {
        assertFalse(UpdateChecker.isNewerRelease("rv3-beta-1108-GTNH", "v1108-GTNH-v24"));
        assertFalse(UpdateChecker.isNewerRelease("rv3-beta-v1108-GTNH-v23", "v1108-GTNH-v24-preview"));
        assertFalse(UpdateChecker.isNewerRelease("untrusted-v1108-GTNH-v23", "v1108-GTNH-v24"));
        assertFalse(UpdateChecker.isNewerRelease(null, "v1108-GTNH-v24"));
    }
}
