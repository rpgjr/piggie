package com.rpgjr.piggie.enums;

/** Which cutoffs a repeating budget covers. */
public enum SeriesSlots {
    BOTH,
    FIRST,
    SECOND;

    public boolean covers(int slot) {
        return this == BOTH || (this == FIRST && slot == 1) || (this == SECOND && slot == 2);
    }
}
