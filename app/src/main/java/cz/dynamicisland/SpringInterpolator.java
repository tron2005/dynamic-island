package cz.dynamicisland;

import android.animation.TimeInterpolator;

/**
 * Tlumená pružina (podkriticky tlumený oscilátor) normalizovaná na čas 0..1.
 * Menší dampingRatio = víc „hopsá“. Hodnoty mohou krátce přestřelit přes 1.
 */
final class SpringInterpolator implements TimeInterpolator {
    private final double zeta, omega, omegaD;

    SpringInterpolator(float dampingRatio) {
        zeta = Math.min(0.99, Math.max(0.05, dampingRatio));
        omega = 6.6 / zeta;                       // do konce animace doběhne na ~0,1 %
        omegaD = omega * Math.sqrt(1 - zeta * zeta);
    }

    @Override
    public float getInterpolation(float t) {
        if (t >= 1f) return 1f;
        double decay = Math.exp(-zeta * omega * t);
        return (float) (1 - decay * (Math.cos(omegaD * t) + (zeta * omega / omegaD) * Math.sin(omegaD * t)));
    }
}
