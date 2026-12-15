package com.exoticfresh.identity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "customer_addresses")
public class CustomerAddress {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long userId;

    @Column(nullable = false, length = 50)
    private String label = "Home"; // Home, Shop, Kitchen, Office, etc.

    @Column(nullable = false, length = 300)
    private String addressLine;

    @Column(length = 160)
    private String landmark;

    @Column(length = 80)
    private String area;

    @Column(nullable = false, length = 60)
    private String city = "Pune";

    @Column(nullable = false, length = 10)
    private String pincode;

    @Column(length = 500)
    private String googleMapsLink; // optional Google Maps share URL

    private Double latitude;  // optional exact coordinate (GPS / Maps link / Map pin)
    private Double longitude;

    @Column(nullable = false)
    private boolean defaultAddress = false;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    public String formattedFullAddress() {
        StringBuilder sb = new StringBuilder(addressLine);
        if (landmark != null && !landmark.isBlank()) {
            sb.append(", Near ").append(landmark.trim());
        }
        if (area != null && !area.isBlank()) {
            sb.append(", ").append(area.trim());
        }
        sb.append(", ").append(city).append(" - ").append(pincode);
        return sb.toString();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }

    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }

    public String getAddressLine() { return addressLine; }
    public void setAddressLine(String addressLine) { this.addressLine = addressLine; }

    public String getLandmark() { return landmark; }
    public void setLandmark(String landmark) { this.landmark = landmark; }

    public String getArea() { return area; }
    public void setArea(String area) { this.area = area; }

    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }

    public String getPincode() { return pincode; }
    public void setPincode(String pincode) { this.pincode = pincode; }

    public String getGoogleMapsLink() { return googleMapsLink; }
    public void setGoogleMapsLink(String googleMapsLink) { this.googleMapsLink = googleMapsLink; }

    public Double getLatitude() { return latitude; }
    public void setLatitude(Double latitude) { this.latitude = latitude; }

    public Double getLongitude() { return longitude; }
    public void setLongitude(Double longitude) { this.longitude = longitude; }

    public boolean isDefaultAddress() { return defaultAddress; }
    public void setDefaultAddress(boolean defaultAddress) { this.defaultAddress = defaultAddress; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
