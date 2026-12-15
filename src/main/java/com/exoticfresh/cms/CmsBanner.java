package com.exoticfresh.cms;

import jakarta.persistence.*;

@Entity
@Table(name = "cms_banners")
public class CmsBanner {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 140)
    private String title;

    @Column(nullable = false, length = 300)
    private String subtitle;

    @Column(nullable = false, length = 40)
    private String mediaType; // VIDEO_HERO, FARM_STORY, PROMO_BANNER

    @Column(length = 80)
    private String badgeText;

    @Column(length = 80)
    private String accentGradient;

    @Column(nullable = false)
    private boolean active = true;

    @Column(nullable = false)
    private int displayOrder = 1;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getSubtitle() { return subtitle; }
    public void setSubtitle(String subtitle) { this.subtitle = subtitle; }
    public String getMediaType() { return mediaType; }
    public void setMediaType(String mediaType) { this.mediaType = mediaType; }
    public String getBadgeText() { return badgeText; }
    public void setBadgeText(String badgeText) { this.badgeText = badgeText; }
    public String getAccentGradient() { return accentGradient; }
    public void setAccentGradient(String accentGradient) { this.accentGradient = accentGradient; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public int getDisplayOrder() { return displayOrder; }
    public void setDisplayOrder(int displayOrder) { this.displayOrder = displayOrder; }
}
