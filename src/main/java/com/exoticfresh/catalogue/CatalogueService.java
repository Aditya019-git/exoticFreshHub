package com.exoticfresh.catalogue;

import com.exoticfresh.inventory.InventoryBalance;
import com.exoticfresh.inventory.InventoryService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

@Service
public class CatalogueService {

    public record PackOptionView(
            BigDecimal multiplier,
            String label,
            BigDecimal weightKg,
            BigDecimal price
    ) {}

    public record ProductView(
            Long id,
            String name,
            String description,
            String category,
            String pricingUnit,
            String packagingLabel,
            String packOptionsCsv,
            List<PackOptionView> packOptions,
            BigDecimal weightPerUnitKg,
            BigDecimal basePrice,
            int minOrderUnits,
            boolean wholesaleEligible,
            boolean active,
            boolean hidden,
            String emoji,
            String imageUrl,
            BigDecimal lowStockThreshold,
            BigDecimal onHandUnits,
            BigDecimal reservedUnits,
            BigDecimal availableUnits,
            String stockBadge
    ) {}

    private final ProductRepository productRepo;
    private final InventoryService inventoryService;

    public CatalogueService(ProductRepository productRepo, InventoryService inventoryService) {
        this.productRepo = productRepo;
        this.inventoryService = inventoryService;
    }

    public List<ProductView> listCustomerProducts() {
        return productRepo.findByActiveTrueAndHiddenFalseOrderByIdAsc()
                .stream().map(this::toView).toList();
    }

    public List<ProductView> listAllAdminProducts() {
        return productRepo.findAllByOrderByIdAsc()
                .stream().map(this::toView).toList();
    }

    @Transactional
    public ProductView createProduct(Product product, BigDecimal initialStock) {
        if (product.getPackOptionsCsv() == null || product.getPackOptionsCsv().isBlank()) {
            product.setPackOptionsCsv(defaultPacksForUnit(product.getPricingUnit()));
        }
        Product saved = productRepo.save(product);
        if (initialStock != null && initialStock.compareTo(BigDecimal.ZERO) > 0) {
            inventoryService.recordFarmerReceipt(saved.getId(), initialStock, "Initial stock on product creation");
        } else {
            inventoryService.getBalance(saved.getId());
        }
        return toView(saved);
    }

    @Transactional
    public ProductView updateProduct(Long id, Product updated) {
        Product p = productRepo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Product not found: " + id));
        if (updated.getName() != null) p.setName(updated.getName().trim());
        if (updated.getDescription() != null) p.setDescription(updated.getDescription().trim());
        if (updated.getCategory() != null) p.setCategory(updated.getCategory().trim());
        if (updated.getPricingUnit() != null) p.setPricingUnit(updated.getPricingUnit().trim().toUpperCase());
        if (updated.getPackagingLabel() != null) p.setPackagingLabel(updated.getPackagingLabel().trim());
        if (updated.getPackOptionsCsv() != null && !updated.getPackOptionsCsv().isBlank()) {
            p.setPackOptionsCsv(updated.getPackOptionsCsv().trim());
        }
        if (updated.getWeightPerUnitKg() != null) p.setWeightPerUnitKg(updated.getWeightPerUnitKg());
        if (updated.getBasePrice() != null) p.setBasePrice(updated.getBasePrice());
        if (updated.getLowStockThreshold() != null) p.setLowStockThreshold(updated.getLowStockThreshold());
        if (updated.getEmoji() != null) p.setEmoji(updated.getEmoji());
        if (updated.getImageUrl() != null) p.setImageUrl(updated.getImageUrl().trim());
        p.setWholesaleEligible(updated.isWholesaleEligible());
        p.setActive(updated.isActive());
        p.setHidden(updated.isHidden());
        return toView(productRepo.save(p));
    }

    private ProductView toView(Product p) {
        InventoryBalance bal = inventoryService.getBalance(p.getId());
        BigDecimal avail = bal.getAvailableUnits();
        String badge;
        if (avail.compareTo(BigDecimal.ZERO) <= 0) {
            badge = "OUT_OF_STOCK";
        } else if (avail.compareTo(p.getLowStockThreshold()) <= 0) {
            badge = "LOW_STOCK";
        } else {
            badge = "AVAILABLE";
        }
        return new ProductView(
                p.getId(), p.getName(), p.getDescription(), p.getCategory(),
                p.getPricingUnit(), p.getPackagingLabel(), p.getPackOptionsCsv(),
                parsePackOptions(p), p.getWeightPerUnitKg(), p.getBasePrice(),
                p.getMinOrderUnits(), p.isWholesaleEligible(), p.isActive(), p.isHidden(),
                p.getEmoji(), p.getImageUrl(), p.getLowStockThreshold(),
                bal.getOnHandUnits(), bal.getReservedUnits(), avail, badge
        );
    }

    public static List<PackOptionView> parsePackOptions(Product p) {
        String csv = (p.getPackOptionsCsv() != null && !p.getPackOptionsCsv().isBlank())
                ? p.getPackOptionsCsv()
                : defaultPacksForUnit(p.getPricingUnit());
        List<PackOptionView> list = new ArrayList<>();
        for (String token : csv.split(",")) {
            String t = token.trim();
            if (t.isEmpty()) continue;
            String[] parts = t.split(":", 2);
            try {
                BigDecimal mult = new BigDecimal(parts[0].trim());
                String lbl = parts.length > 1 ? parts[1].trim() : parts[0].trim();
                BigDecimal wt = p.getWeightPerUnitKg().multiply(mult).setScale(3, RoundingMode.HALF_UP);
                BigDecimal price = p.getBasePrice().multiply(mult).setScale(0, RoundingMode.HALF_UP).setScale(2);
                list.add(new PackOptionView(mult, lbl, wt, price));
            } catch (Exception ignored) {
            }
        }
        if (list.isEmpty()) {
            list.add(new PackOptionView(BigDecimal.ONE, p.getPackagingLabel(), p.getWeightPerUnitKg(), p.getBasePrice()));
        }
        return list;
    }

    private static String defaultPacksForUnit(String unit) {
        if ("PIECE".equalsIgnoreCase(unit)) return "1:1 piece,2:2 pieces,5:5 pieces,10:10 pieces";
        if ("BUNCH".equalsIgnoreCase(unit)) return "1:1 bunch,2:2 bunches,5:5 bunches,10:10 bunches";
        return "0.25:250 g,0.5:500 g,1:1 kg,5:5 kg";
    }
}
