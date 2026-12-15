package com.exoticfresh.identity;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/addresses")
public class CustomerAddressController {

    private final AddressService addressService;
    private final SessionGuard sessionGuard;

    public CustomerAddressController(AddressService addressService, SessionGuard sessionGuard) {
        this.addressService = addressService;
        this.sessionGuard = sessionGuard;
    }

    @GetMapping
    public List<CustomerAddress> listMine(HttpServletRequest request) {
        AppUser user = sessionGuard.requireAuthenticated(request);
        return addressService.listMyAddresses(user.getId());
    }

    @PostMapping
    public CustomerAddress add(@RequestBody AddressService.AddressRequest req, HttpServletRequest request) {
        AppUser user = sessionGuard.requireAuthenticated(request);
        return addressService.addAddress(user.getId(), req);
    }

    @PutMapping("/{id}")
    public CustomerAddress update(@PathVariable Long id,
                                  @RequestBody AddressService.AddressRequest req,
                                  HttpServletRequest request) {
        AppUser user = sessionGuard.requireAuthenticated(request);
        return addressService.updateAddress(user.getId(), id, req);
    }

    @PostMapping("/{id}/default")
    public List<CustomerAddress> setDefault(@PathVariable Long id, HttpServletRequest request) {
        AppUser user = sessionGuard.requireAuthenticated(request);
        return addressService.setDefault(user.getId(), id);
    }

    @DeleteMapping("/{id}")
    public List<CustomerAddress> delete(@PathVariable Long id, HttpServletRequest request) {
        AppUser user = sessionGuard.requireAuthenticated(request);
        return addressService.deleteAddress(user.getId(), id);
    }
}
