package com.apargo.services.storage.domain.media;

/** Malware-scan outcome. {@code SKIPPED} while no scanner is configured. */
public enum ScanStatus {
    SKIPPED,
    PENDING,
    CLEAN,
    INFECTED,
    FAILED
}
