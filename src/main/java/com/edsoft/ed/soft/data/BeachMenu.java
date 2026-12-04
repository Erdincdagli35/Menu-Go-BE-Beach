package com.edsoft.ed.soft.data;

import com.edsoft.ed.soft.model.BeachCategory;
import com.edsoft.ed.soft.order.PreparationStation;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class BeachMenu {

    private Long id;
    private String name;
    private String description;
    private BigDecimal price;
    private BeachCategory category;
    private String imageUrl;
    private PreparationStation preparationStation;
    private String unitLabel;

    public BeachMenu(Long id, String name, String description,
                     BigDecimal price, BeachCategory category) {
        this(id, name, description, price, category, null, PreparationStation.defaultFor(category), null);
    }

    public BeachMenu(Long id, String name, String description,
                     BigDecimal price, BeachCategory category, String imageUrl) {
        this(id, name, description, price, category, imageUrl, PreparationStation.defaultFor(category), null);
    }

    public BeachMenu(Long id, String name, String description,
                     BigDecimal price, BeachCategory category, String imageUrl, PreparationStation preparationStation) {
        this(id, name, description, price, category, imageUrl, preparationStation, null);
    }

    public BeachMenu(Long id, String name, String description, BigDecimal price, BeachCategory category,
                     String imageUrl, PreparationStation preparationStation, String unitLabel) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.price = price;
        this.category = category;
        this.imageUrl = imageUrl;
        this.preparationStation = preparationStation;
        this.unitLabel = unitLabel;
    }
}
