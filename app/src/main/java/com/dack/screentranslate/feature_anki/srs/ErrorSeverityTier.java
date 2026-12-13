package com.dack.screentranslate.feature_anki.srs;

public enum ErrorSeverityTier {
    PERFECT(0.0, 1.0, "0%"),
    SLIGHT(0.10, 0.85, "1%–10%"),
    MINOR(0.30, 0.65, "10%–30%"),
    MODERATE(0.50, 0.45, "30%–50%"),
    MAJOR(0.70, 0.25, "50%–70%"),
    SEVERE(0.90, 0.10, "70%–90%"),
    CRITICAL(1.0, 0.0, "90%–100%");

    private final double maxErrorRate;
    private final double intervalRetentionFactor;
    private final String rangeLabel;

    ErrorSeverityTier(double maxErrorRate, double intervalRetentionFactor, String rangeLabel) {
        this.maxErrorRate = maxErrorRate;
        this.intervalRetentionFactor = intervalRetentionFactor;
        this.rangeLabel = rangeLabel;
    }

    public double getMaxErrorRate() {
        return maxErrorRate;
    }

    public double getIntervalRetentionFactor() {
        return intervalRetentionFactor;
    }

    public String getRangeLabel() {
        return rangeLabel;
    }

    public static ErrorSeverityTier fromErrorRate(double errorRate) {
        if (errorRate <= 0.0) {
            return PERFECT;
        }
        if (errorRate <= SLIGHT.maxErrorRate) {
            return SLIGHT;
        }
        if (errorRate <= MINOR.maxErrorRate) {
            return MINOR;
        }
        if (errorRate <= MODERATE.maxErrorRate) {
            return MODERATE;
        }
        if (errorRate <= MAJOR.maxErrorRate) {
            return MAJOR;
        }
        if (errorRate <= SEVERE.maxErrorRate) {
            return SEVERE;
        }
        return CRITICAL;
    }
}
