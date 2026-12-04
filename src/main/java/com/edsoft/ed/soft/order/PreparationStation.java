package com.edsoft.ed.soft.order;

import com.edsoft.ed.soft.model.BeachCategory;

public enum PreparationStation {
    BAR, KITCHEN;

    public static PreparationStation defaultFor(BeachCategory category) {
        if (category == null) return KITCHEN;
        return switch (category) {
            case HotDrinks, ColdDrinks, Beer -> BAR;
            case Sandawichs, Snacks, Burgers -> KITCHEN;
        };
    }
}