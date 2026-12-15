package com.exoticfresh.config;

import com.exoticfresh.catalogue.Product;
import com.exoticfresh.catalogue.ProductRepository;
import com.exoticfresh.cms.CmsBanner;
import com.exoticfresh.cms.CmsBannerRepository;
import com.exoticfresh.delivery.DeliveryProviderConfig;
import com.exoticfresh.delivery.DeliveryProviderConfigRepository;
import com.exoticfresh.identity.AppUser;
import com.exoticfresh.identity.AuthService;
import com.exoticfresh.identity.UserRepository;
import com.exoticfresh.identity.UserRole;
import com.exoticfresh.inventory.InventoryService;
import com.exoticfresh.pricing.WholesaleRule;
import com.exoticfresh.pricing.WholesaleRuleRepository;
import com.exoticfresh.settings.BusinessSettingsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

@Component
public class DataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    private static final String KG_PACKS = "0.25:250 g,0.5:500 g,1:1 kg,5:5 kg";
    private static final String PIECE_PACKS = "1:1 piece,2:2 pieces,5:5 pieces,10:10 pieces";
    private static final String BUNCH_PACKS = "1:1 bunch,2:2 bunches,5:5 bunches,10:10 bunches";

    private final BusinessSettingsService settingsService;
    private final UserRepository userRepo;
    private final ProductRepository productRepo;
    private final InventoryService inventoryService;
    private final WholesaleRuleRepository ruleRepo;
    private final DeliveryProviderConfigRepository providerRepo;
    private final CmsBannerRepository cmsRepo;

    @Value("${exoticfresh.super-admin.phone:+919822000001}")
    private String superAdminPhone;

    @Value("${exoticfresh.super-admin.full-name:ExoticFresh Owner}")
    private String superAdminName;

    public DataSeeder(BusinessSettingsService settingsService,
                      UserRepository userRepo,
                      ProductRepository productRepo,
                      InventoryService inventoryService,
                      WholesaleRuleRepository ruleRepo,
                      DeliveryProviderConfigRepository providerRepo,
                      CmsBannerRepository cmsRepo) {
        this.settingsService = settingsService;
        this.userRepo = userRepo;
        this.productRepo = productRepo;
        this.inventoryService = inventoryService;
        this.ruleRepo = ruleRepo;
        this.providerRepo = providerRepo;
        this.cmsRepo = cmsRepo;
    }

    @Override
    public void run(String... args) {
        settingsService.getSettings();

        // Only ONE initial Super Admin exists at setup. Super Admin creates staff & fleet drivers inside Team & Roles.
        String normalizedAdminPhone = AuthService.normalizeIndianPhone(superAdminPhone);
        if (userRepo.findByPhone(normalizedAdminPhone).isEmpty()) {
            AppUser admin = new AppUser();
            admin.setPhone(normalizedAdminPhone);
            admin.setFullName(superAdminName);
            admin.setRole(UserRole.SUPER_ADMIN);
            admin.setActive(true);
            admin.setProfileCompleted(true);
            userRepo.save(admin);
            log.info("Initialized Super Admin account for mobile {}", normalizedAdminPhone);
        }

        if (productRepo.count() == 0) {
            // Original real photographs from Wikimedia Commons (non-AI, admin-editable)
            seedProduct("Broccoli", "Fresh green polyhouse broccoli harvested every morning.",
                    "Exotic Vegetables", "KG", "1 kg", KG_PACKS, "1.000", "140.00", true, "🥦",
                    "https://commons.wikimedia.org/wiki/Special:FilePath/Broccoli_and_cross_section_edit.jpg?width=800",
                    "8", "45");
            seedProduct("Green Zucchini", "Crisp tender zucchini sorted grade-A for kitchens & homes.",
                    "Exotic Vegetables", "KG", "1 kg", KG_PACKS, "1.000", "110.00", true, "🥒",
                    "https://commons.wikimedia.org/wiki/Special:FilePath/Zucchini.jpg?width=800",
                    "8", "38");
            seedProduct("Red & Yellow Bell Pepper", "Sweet, firm coloured capsicum sourced directly from farms.",
                    "Exotic Vegetables", "KG", "1 kg", KG_PACKS, "1.000", "190.00", true, "🫑",
                    "https://commons.wikimedia.org/wiki/Special:FilePath/Bell_pepper.jpg?width=800",
                    "8", "32");
            seedProduct("Iceberg Lettuce", "Crunchy hydroponic iceberg heads, chilled & packed fresh.",
                    "Salad Greens", "PIECE", "1 piece", PIECE_PACKS, "0.500", "65.00", true, "🥬",
                    "https://commons.wikimedia.org/wiki/Special:FilePath/Lettuce_iceberg_variety.jpeg?width=800",
                    "6", "24");
            seedProduct("Cherry Tomatoes", "Sweet vine-ripened cherry tomatoes in ventilated punnets.",
                    "Exotic Vegetables", "KG", "1 kg", KG_PACKS, "1.000", "190.00", true, "🍅",
                    "https://commons.wikimedia.org/wiki/Special:FilePath/Cherry_tomatoes.jpg?width=800",
                    "6", "18");
            seedProduct("Peeled Baby Corn", "Tender sweet baby corn cleaned & ready for cooking.",
                    "Exotic Vegetables", "KG", "1 kg", KG_PACKS, "1.000", "170.00", true, "🌽",
                    "https://commons.wikimedia.org/wiki/Special:FilePath/Baby_corn.jpg?width=800",
                    "6", "26");
            seedProduct("Hass Avocado", "Creamy imported Hass avocados — pre-book for tomorrow's fresh batch.",
                    "Exotic Fruits", "PIECE", "1 piece", PIECE_PACKS, "0.250", "160.00", false, "🥑",
                    "https://commons.wikimedia.org/wiki/Special:FilePath/Avocado_Hass_-_single_and_halved.jpg?width=800",
                    "5", "0");
            seedProduct("Fresh Sweet Basil", "Aromatic Italian sweet basil harvested daily near Pune.",
                    "Herbs", "BUNCH", "1 bunch", BUNCH_PACKS, "0.200", "55.00", true, "🌿",
                    "https://commons.wikimedia.org/wiki/Special:FilePath/BASIL.jpg?width=800",
                    "5", "14");
        }

        if (ruleRepo.count() == 0) {
            seedRule("Wholesale 20+ kg", "WEIGHT_KG", "20.000", "49.999", "8.00");
            seedRule("Wholesale 50+ kg", "WEIGHT_KG", "50.000", null, "14.00");
            seedRule("Bulk 15+ Packs", "ITEM_QUANTITY", "15.000", "39.000", "7.50");
            seedRule("Bulk 40+ Packs", "ITEM_QUANTITY", "40.000", null, "12.00");
        }

        if (providerRepo.count() == 0) {
            seedProvider("BORZO", "Borzo", 1, "20.00", "2-Wheeler", "Same-day Pune 2-wheeler delivery");
            seedProvider("SHADOWFAX", "Shadowfax", 2, "18.00", "2-Wheeler", "Hyperlocal Pune express fleet");
            seedProvider("PORTER", "Porter", 3, "750.00", "2W, 3-Wheeler, Tata Ace", "Small parcels to bulk crates");
            seedProvider("SHIPROCKET_QUICK", "Shiprocket Quick", 4, "25.00", "2-Wheeler Network", "Multi-fleet hyperlocal delivery");
            seedProvider("INTERNAL_FLEET", "ExoticFresh Own Fleet", 5, "2000.00", "Assigned Fleet Drivers", "Direct delivery by ExoticFresh drivers (COD + UPI)");
        }

        if (cmsRepo.count() == 0) {
            seedBanner("Farm-Fresh Exotic Produce Across Pune",
                    "Morning-harvested Broccoli, Zucchini, Bell Peppers, Lettuce & Herbs delivered straight from our hub.",
                    "VIDEO_HERO", "Fresh Harvest", "linear-gradient(135deg,#0f4c2e,#1e7a48)", 1);
            seedBanner("Instant Same-Day or Next-Day Pre-Booking",
                    "Choose 250g, 500g, 1kg, or 5kg packs — unlock automatic wholesale savings on combined bulk orders.",
                    "PROMO_BANNER", "Flexible Ordering", "linear-gradient(135deg,#134e4a,#0f766e)", 2);
        }
    }

    private void seedProduct(String name, String desc, String cat, String pricingUnit, String packLbl,
                             String packOptionsCsv, String wtKg, String price, boolean wholesaleEligible,
                             String emoji, String imageUrl, String lowThreshold, String initStock) {
        Product p = new Product();
        p.setName(name);
        p.setDescription(desc);
        p.setCategory(cat);
        p.setPricingUnit(pricingUnit);
        p.setPackagingLabel(packLbl);
        p.setPackOptionsCsv(packOptionsCsv);
        p.setWeightPerUnitKg(new BigDecimal(wtKg));
        p.setBasePrice(new BigDecimal(price));
        p.setWholesaleEligible(wholesaleEligible);
        p.setEmoji(emoji);
        p.setImageUrl(imageUrl);
        p.setLowStockThreshold(new BigDecimal(lowThreshold));
        Product saved = productRepo.save(p);
        BigDecimal stock = new BigDecimal(initStock);
        if (stock.signum() > 0) {
            inventoryService.recordFarmerReceipt(saved.getId(), stock, "Opening stock");
        } else {
            inventoryService.getBalance(saved.getId());
        }
    }

    private void seedRule(String name, String type, String min, String max, String pct) {
        WholesaleRule r = new WholesaleRule();
        r.setName(name);
        r.setThresholdType(type);
        r.setMinThreshold(new BigDecimal(min));
        r.setMaxThreshold(max != null ? new BigDecimal(max) : null);
        r.setDiscountPercent(new BigDecimal(pct));
        r.setActive(true);
        ruleRepo.save(r);
    }

    private void seedProvider(String code, String name, int priority, String maxKg, String vehicles, String hint) {
        DeliveryProviderConfig c = new DeliveryProviderConfig();
        c.setProviderCode(code);
        c.setDisplayName(name);
        c.setEnabled(true);
        c.setSimulateFailure(false);
        c.setPriorityOrder(priority);
        c.setMaxWeightKg(new BigDecimal(maxKg));
        c.setSupportedVehicles(vehicles);
        c.setApiDocsHint(hint);
        providerRepo.save(c);
    }

    private void seedBanner(String title, String subtitle, String type, String badge, String grad, int order) {
        CmsBanner b = new CmsBanner();
        b.setTitle(title);
        b.setSubtitle(subtitle);
        b.setMediaType(type);
        b.setBadgeText(badge);
        b.setAccentGradient(grad);
        b.setActive(true);
        b.setDisplayOrder(order);
        cmsRepo.save(b);
    }
}
