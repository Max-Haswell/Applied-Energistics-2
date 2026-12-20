package appeng.services.update;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class UpdateCheckerTest {

    @Test
    public void detectsANewerPatchAcrossUpstreamBaselines() {
        assertTrue(UpdateChecker.isNewerRelease("rv3-beta-v1108-GTNH-v34", "v1109-GTNH-v35"));
    }

    @Test
    public void detectsANewerPatchOnTheSameUpstreamBaseline() {
        assertTrue(UpdateChecker.isNewerRelease("rv3-beta-v1109-GTNH-v35", "v1109-GTNH-v36"));
    }

    @Test
    public void usesTheUpstreamBaselineToBreakPatchNumberTies() {
        assertTrue(UpdateChecker.isNewerRelease("rv3-beta-v1108-GTNH-v35", "v1109-GTNH-v35"));
    }

    @Test
    public void doesNotReportTheSameOrAnOlderRelease() {
        assertFalse(UpdateChecker.isNewerRelease("rv3-beta-v1108-GTNH-v34", "v1108-GTNH-v34"));
        assertFalse(UpdateChecker.isNewerRelease("rv3-beta-v1109-GTNH-v36", "v1109-GTNH-v35"));
        assertFalse(UpdateChecker.isNewerRelease("rv3-beta-v1109-GTNH-v35", "v1108-GTNH-v35"));
    }

    @Test
    public void ignoresUnrecognizedOrMalformedVersions() {
        assertFalse(UpdateChecker.isNewerRelease("rv3-beta-1109-GTNH", "v1109-GTNH-v35"));
        assertFalse(UpdateChecker.isNewerRelease("rv3-beta-v1108-GTNH-v34", "v1109-GTNH-v35-preview"));
        assertFalse(UpdateChecker.isNewerRelease("untrusted-v1108-GTNH-v34", "v1109-GTNH-v35"));
        assertFalse(UpdateChecker.isNewerRelease(null, "v1109-GTNH-v35"));
    }
}
