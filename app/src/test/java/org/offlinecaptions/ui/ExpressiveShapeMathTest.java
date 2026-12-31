package org.offlinecaptions.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ExpressiveShapeMathTest {
    @Test
    public void circleAtZeroMorphHasConstantUnitRadius() {
        for (int i = 0; i < 64; i++) {
            double theta = (Math.PI * 2.0 * i) / 64.0;
            assertEquals(1.0f, ExpressiveShapeDrawable.cookieRadiusFactor(theta, 0f), 1e-5f);
        }
    }

    @Test
    public void eightSidedCookiePeaksAndTroughsStayWithinBounds() {
        float expectedTrough = (1f - 0.08f) / (1f + 0.08f);
        for (int k = 0; k < 8; k++) {
            double peakTheta = (Math.PI / 4.0) * k;
            double troughTheta = peakTheta + Math.PI / 8.0;
            assertEquals(1.0f, ExpressiveShapeDrawable.cookieRadiusFactor(peakTheta, 1f), 1e-5f);
            assertEquals(expectedTrough, ExpressiveShapeDrawable.cookieRadiusFactor(troughTheta, 1f), 1e-5f);
        }
        for (int i = 0; i < 360; i++) {
            double theta = Math.toRadians(i);
            float r = ExpressiveShapeDrawable.cookieRadiusFactor(theta, 1f);
            assertTrue("Radius exceeded unit bound at deg=" + i + ": " + r, r <= 1.0f + 1e-6f);
            assertTrue("Radius fell below trough at deg=" + i + ": " + r, r >= expectedTrough - 1e-6f);
        }
    }
}
