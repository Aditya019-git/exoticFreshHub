package com.exoticfresh.pricing;

import com.exoticfresh.catalogue.Product;
import com.exoticfresh.catalogue.ProductRepository;
import com.exoticfresh.settings.BusinessSettings;
import com.exoticfresh.settings.BusinessSettingsService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class PricingService {

    public record CartLineInput(
            Long productId,
            BigDecimal packMultiplier,
            String packLabel,
            int quantityUnits
    ) {
        public CartLineInput(Long productId, int quantityUnits) {
            this(productId, BigDecimal.ONE, null, quantityUnits);
        }

        public BigDecimal safeMultiplier() {
            return (packMultiplier != null && packMultiplier.compareTo(BigDecimal.ZERO) > 0)
                    ? packMultiplier
                    : BigDecimal.ONE;
        }
    }

    public record MergedProductLine(
            Product product,
            BigDecimal totalBaseUnits,
            String displayQuantityLabel,
            BigDecimal totalWeightKg,
            BigDecimal lineSubtotal
    ) {}

    public record CartPricingSummary(
            BigDecimal subtotal,
            BigDecimal totalWeightKg,
            int totalItemUnits,
            BigDecimal eligibleWeightKg,
            int eligibleItemUnits,
            String activeThresholdMode,
            BigDecimal wholesaleMinOrderThreshold,
            boolean qualifiesForWholesaleOrder,
            BigDecimal discountPercent,
            BigDecimal discountAmount,
            String appliedRuleName,
            BigDecimal netProductTotal
    ) {}

    private final ProductRepository productRepo;
    private final WholesaleRuleRepository ruleRepo;
    private final BusinessSettingsService settingsService;

    public PricingService(ProductRepository productRepo,
                          WholesaleRuleRepository ruleRepo,
                          BusinessSettingsService settingsService) {
        this.productRepo = productRepo;
        this.ruleRepo = ruleRepo;
        this.settingsService = settingsService;
    }

    /**
     * Consolidates any combinations of the same product (e.g. 500g + 2x250g = 1 kg) into ONE single line per product.
     */
    public List<MergedProductLine> mergeLinesByProduct(List<CartLineInput> lines) {
        if (lines == null || lines.isEmpty()) {
            throw new IllegalArgumentException("Your cart is empty.");
        }

        Map<Long, BigDecimal> totalsByProduct = new LinkedHashMap<>();
        for (CartLineInput line : lines) {
            if (line.quantityUnits() <= 0) {
                throw new IllegalArgumentException("Item quantity must be at least 1.");
            }
            BigDecimal addedBase = line.safeMultiplier()
                    .multiply(BigDecimal.valueOf(line.quantityUnits()))
                    .setScale(3, RoundingMode.HALF_UP);
            totalsByProduct.merge(line.productId(), addedBase, BigDecimal::add);
        }

        return totalsByProduct.entrySet().stream().map(entry -> {
            Product p = productRepo.findById(entry.getKey())
                    .orElseThrow(() -> new IllegalArgumentException("Product not found: " + entry.getKey()));
            BigDecimal totalBase = entry.getValue().setScale(3, RoundingMode.HALF_UP);
            BigDecimal lineWeight = p.getWeightPerUnitKg().multiply(totalBase).setScale(3, RoundingMode.HALF_UP);
            // Compute price from exact merged quantity, rounded cleanly to whole rupees (no duplicate-pack rounding inflation!)
            BigDecimal lineSubtotal = p.getBasePrice().multiply(totalBase).setScale(0, RoundingMode.HALF_UP).setScale(2);
            String label = formatMergedLabel(totalBase, p.getPricingUnit());
            return new MergedProductLine(p, totalBase, label, lineWeight, lineSubtotal);
        }).toList();
    }

    public CartPricingSummary evaluateCart(List<CartLineInput> lines) {
        List<MergedProductLine> merged = mergeLinesByProduct(lines);
        BusinessSettings settings = settingsService.getSettings();
        String mode = settings.getWholesaleThresholdMode(); // WEIGHT_KG or ITEM_QUANTITY

        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal eligibleSubtotal = BigDecimal.ZERO;
        BigDecimal totalWeightKg = BigDecimal.ZERO;
        BigDecimal eligibleWeightKg = BigDecimal.ZERO;
        int totalUnits = 0;
        int eligibleUnits = 0;

        for (MergedProductLine ml : merged) {
            subtotal = subtotal.add(ml.lineSubtotal());
            totalWeightKg = totalWeightKg.add(ml.totalWeightKg());
            int unitCount = Math.max(1, ml.totalBaseUnits().setScale(0, RoundingMode.CEILING).intValue());
            totalUnits += unitCount;

            if (ml.product().isWholesaleEligible()) {
                eligibleSubtotal = eligibleSubtotal.add(ml.lineSubtotal());
                eligibleWeightKg = eligibleWeightKg.add(ml.totalWeightKg());
                eligibleUnits += unitCount;
            }
        }

        BigDecimal evaluatedMetric = "ITEM_QUANTITY".equalsIgnoreCase(mode)
                ? BigDecimal.valueOf(eligibleUnits)
                : eligibleWeightKg;

        boolean qualifiesForWholesaleOrder = evaluatedMetric.compareTo(settings.getWholesaleMinOrderThreshold()) >= 0;

        BigDecimal discountPercent = BigDecimal.ZERO;
        String appliedRuleName = null;

        List<WholesaleRule> rules = ruleRepo.findByActiveTrueAndThresholdTypeOrderByMinThresholdAsc(mode);
        for (WholesaleRule rule : rules) {
            boolean meetsMin = evaluatedMetric.compareTo(rule.getMinThreshold()) >= 0;
            boolean withinMax = rule.getMaxThreshold() == null || evaluatedMetric.compareTo(rule.getMaxThreshold()) <= 0;
            if (meetsMin && withinMax && rule.getDiscountPercent().compareTo(discountPercent) >= 0) {
                discountPercent = rule.getDiscountPercent();
                appliedRuleName = rule.getName();
            }
        }

        BigDecimal discountAmount = eligibleSubtotal
                .multiply(discountPercent)
                .divide(new BigDecimal("100"), 0, RoundingMode.HALF_UP)
                .setScale(2, RoundingMode.HALF_UP);

        BigDecimal netProductTotal = subtotal.subtract(discountAmount).setScale(2, RoundingMode.HALF_UP);

        return new CartPricingSummary(
                subtotal.setScale(2, RoundingMode.HALF_UP),
                totalWeightKg.setScale(3, RoundingMode.HALF_UP),
                totalUnits,
                eligibleWeightKg.setScale(3, RoundingMode.HALF_UP),
                eligibleUnits,
                mode,
                settings.getWholesaleMinOrderThreshold(),
                qualifiesForWholesaleOrder,
                discountPercent,
                discountAmount,
                appliedRuleName,
                netProductTotal
        );
    }

    public static String formatMergedLabel(BigDecimal totalBase, String pricingUnit) {
        if ("KG".equalsIgnoreCase(pricingUnit)) {
            if (totalBase.compareTo(BigDecimal.ONE) < 0) {
                int grams = totalBase.multiply(new BigDecimal("1000")).setScale(0, RoundingMode.HALF_UP).intValue();
                return grams + " g";
            }
            return totalBase.stripTrailingZeros().toPlainString() + " kg";
        }
        String countStr = totalBase.stripTrailingZeros().toPlainString();
        boolean plural = totalBase.compareTo(BigDecimal.ONE) != 0;
        if ("PIECE".equalsIgnoreCase(pricingUnit)) {
            return countStr + (plural ? " pieces" : " piece");
        }
        if ("BUNCH".equalsIgnoreCase(pricingUnit)) {
            return countStr + (plural ? " bunches" : " bunch");
        }
        return countStr + " " + (pricingUnit != null ? pricingUnit.toLowerCase() : "units");
    }

    public List<WholesaleRule> listRules() {
        return ruleRepo.findAllByOrderByMinThresholdAsc();
    }

    public WholesaleRule saveRule(WholesaleRule rule) {
        return ruleRepo.save(rule);
    }

    public void deleteRule(Long id) {
        ruleRepo.deleteById(id);
    }
}
