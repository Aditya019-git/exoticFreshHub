package com.exoticfresh.cms;

import com.exoticfresh.identity.SessionGuard;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/cms/banners")
public class CmsController {

    private final CmsBannerRepository repo;
    private final SessionGuard sessionGuard;

    public CmsController(CmsBannerRepository repo, SessionGuard sessionGuard) {
        this.repo = repo;
        this.sessionGuard = sessionGuard;
    }

    @GetMapping
    public List<CmsBanner> activeBanners() {
        return repo.findByActiveTrueOrderByDisplayOrderAsc();
    }

    @GetMapping("/admin")
    public List<CmsBanner> allBanners(HttpServletRequest request) {
        sessionGuard.requireStaff(request);
        return repo.findAllByOrderByDisplayOrderAsc();
    }

    @PostMapping
    public CmsBanner saveBanner(@RequestBody CmsBanner banner, HttpServletRequest request) {
        sessionGuard.requireStaff(request);
        return repo.save(banner);
    }

    @DeleteMapping("/{id}")
    public void deleteBanner(@PathVariable Long id, HttpServletRequest request) {
        sessionGuard.requireStaff(request);
        repo.deleteById(id);
    }
}
