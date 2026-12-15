package com.exoticfresh.delivery;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "delivery_provider_configs")
public class DeliveryProviderConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 50)
    private String providerCode; // BORZO, PORTER, SHADOWFAX, SHIPROCKET_QUICK, INTERNAL_FLEET

    @Column(nullable = false, length = 100)
    private String displayName;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(nullable = false)
    private boolean simulateFailure = false; // Lets user test automatic retry/failover in prototype!

    @Column(nullable = false)
    private int priorityOrder = 1;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal maxWeightKg;

    @Column(nullable = false, length = 120)
    private String supportedVehicles;

    @Column(length = 250)
    private String apiDocsHint;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getProviderCode() { return providerCode; }
    public void setProviderCode(String providerCode) { this.providerCode = providerCode; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public boolean isSimulateFailure() { return simulateFailure; }
    public void setSimulateFailure(boolean simulateFailure) { this.simulateFailure = simulateFailure; }
    public int getPriorityOrder() { return priorityOrder; }
    public void setPriorityOrder(int priorityOrder) { this.priorityOrder = priorityOrder; }
    public BigDecimal getMaxWeightKg() { return maxWeightKg; }
    public void setMaxWeightKg(BigDecimal maxWeightKg) { this.maxWeightKg = maxWeightKg; }
    public String getSupportedVehicles() { return supportedVehicles; }
    public void setSupportedVehicles(String supportedVehicles) { this.supportedVehicles = supportedVehicles; }
    public String getApiDocsHint() { return apiDocsHint; }
    public void setApiDocsHint(String apiDocsHint) { this.apiDocsHint = apiDocsHint; }
}
