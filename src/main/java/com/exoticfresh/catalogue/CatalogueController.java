package com.exoticfresh.catalogue;

import com.exoticfresh.identity.SessionGuard;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/products")
public class CatalogueController {

    public record CreateProductRequest(Product product, BigDecimal initialStock) {}

    private final CatalogueService service;
    private final SessionGuard sessionGuard;

    public CatalogueController(CatalogueService service, SessionGuard sessionGuard) {
        this.service = service;
        this.sessionGuard = sessionGuard;
    }

    @GetMapping
    public List<CatalogueService.ProductView> listCustomerCatalogue() {
        return service.listCustomerProducts();
    }

    @GetMapping("/admin")
    public List<CatalogueService.ProductView> listAdminCatalogue(HttpServletRequest request) {
        sessionGuard.requireStaff(request);
        return service.listAllAdminProducts();
    }

    @PostMapping
    public CatalogueService.ProductView create(@RequestBody CreateProductRequest req, HttpServletRequest request) {
        sessionGuard.requireStaff(request);
        return service.createProduct(req.product(), req.initialStock());
    }

    @PutMapping("/{id}")
    public CatalogueService.ProductView update(@PathVariable Long id,
                                               @RequestBody Product updated,
                                               HttpServletRequest request) {
        sessionGuard.requireStaff(request);
        return service.updateProduct(id, updated);
    }

    @PostMapping(value = "/upload-image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, String> uploadProductPhoto(@RequestParam("file") MultipartFile file,
                                                  HttpServletRequest request) throws Exception {
        sessionGuard.requireStaff(request);
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Please select an image file to upload.");
        }
        String original = file.getOriginalFilename() != null ? file.getOriginalFilename() : "photo.jpg";
        String ext = original.contains(".") ? original.substring(original.lastIndexOf('.')).toLowerCase() : ".jpg";
        if (!List.of(".jpg", ".jpeg", ".png", ".webp").contains(ext)) {
            throw new IllegalArgumentException("Only JPG, PNG, or WebP images are supported.");
        }
        Path dir = Path.of("uploads", "products").toAbsolutePath().normalize();
        Files.createDirectories(dir);
        String filename = "prod-" + UUID.randomUUID().toString().substring(0, 10) + ext;
        Files.copy(file.getInputStream(), dir.resolve(filename), StandardCopyOption.REPLACE_EXISTING);
        return Map.of("imageUrl", "/uploads/products/" + filename);
    }
}
