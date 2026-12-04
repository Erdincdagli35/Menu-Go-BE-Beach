package com.edsoft.ed.soft.order;

import java.util.EnumSet;
import java.util.Set;

public enum PreparationTaskStatus {
    NEW, PREPARING, READY, CANCELLED;

    public Set<PreparationTaskStatus> allowedNext() {
        return switch (this) {
            case NEW -> EnumSet.of(PREPARING, CANCELLED);
            case PREPARING -> EnumSet.of(READY, CANCELLED);
            case READY, CANCELLED -> EnumSet.noneOf(PreparationTaskStatus.class);
        };
    }
}