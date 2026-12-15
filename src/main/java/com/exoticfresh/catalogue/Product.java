package com.exoticfresh.catalogue;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "products")
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(length = 400)
    private String description;

    @Column(nullable = false, length = 80)
    private String category;

    @Column(nullable = false, length = 20)
    private String pricingUnit = "KG"; // KG, PIECE, BUNCH

    @Column(nullable = false, length = 40)
    private String packagingLabel = "1 kg"; // Base label e.g. "1 kg", "1 piece", "1 bunch"

    /**
     * Admin-configurable pack brackets: "multiplier:label,..."
     * Example for KG produce: "0.25:250 g,0.5:500 g,1:1 kg,5:5 kg"
     * Example for pieces: "1:1 piece,2:2 pieces,5:5 pieces"
     */
    @Column(nullable = false, length = 300)
    private String packOptionsCsv = "0.25:250 g,0.5:500 g,1:1 kg,5:5 kg";

    @Column(nullable = false, precision = 10, scale = 3)
    private BigDecimal weightPerUnitKg = BigDecimal.ONE; // Weight of 1 pricingUnit in kg

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal basePrice; // Price per 1 pricingUnit (e.g. per 1 kg or per 1 piece)

    @Column(nullable = false)
    private int minOrderUnits = 1;

    @Column(nullable = false)
    private boolean wholesaleEligible = true;

    @Column(nullable = false)
    private boolean active = true;

    @Column(nullable = false)
    private boolean hidden = false;

    @Column(length = 40)
    private String emoji = "🥦";

    @Column(length = 600)
    private String imageUrl;

    @Column(nullable = false, precision = 10, scale = 3)
    private BigDecimal lowStockThreshold = new BigDecimal("5.000");

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

    public String getPricingUnit() { return pricingUnit; }
    public void setPricingUnit(String pricingUnit) { this.pricingUnit = pricingUnit; }

    public String getPackagingLabel() { return packagingLabel; }
    public void setPackagingLabel(String packagingLabel) { this.packagingLabel = packagingLabel; }

    public String getPackOptionsCsv() { return packOptionsCsv; }
    public void setPackOptionsCsv(String packOptionsCsv) { this.packOptionsCsv = packOptionsCsv; }

    public BigDecimal getWeightPerUnitKg() { return weightPerUnitKg; }
    public void setWeightPerUnitKg(BigDecimal weightPerUnitKg) { this.weightPerUnitKg = weightPerUnitKg; }

    public BigDecimal getBasePrice() { return basePrice; }
    public void setBasePrice(BigDecimal basePrice) { this.basePrice = basePrice; }

    public int getMinOrderUnits() { return minOrderUnits; }
    public void setMinOrderUnits(int minOrderUnits) { this.minOrderUnits = minOrderUnits; }

    public boolean isWholesaleEligible() { return wholesaleEligible; }
    public void setWholesaleEligible(boolean wholesaleEligible) { this.wholesaleEligible = wholesaleEligible; }

    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }

    public boolean isHidden() { return hidden; }
    public void setHidden(boolean hidden) { this.hidden = hidden; }

    public String getEmoji() { return emoji; }
    public void setEmoji(String emoji) { this.emoji = emoji; }

    public String getImageUrl() { return imageUrl; }
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }

    public BigDecimal getLowStockThreshold() { return lowStockThreshold; }
    public void setLowStockThreshold(BigDecimal lowStockThreshold) { this.lowStockThreshold = lowStockThreshold; }
}
